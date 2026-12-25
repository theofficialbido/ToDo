package app.todo.data

import java.time.LocalDate

class PlanImportException(message: String) : Exception(message)

data class PlanParseResult(val plan: StudyPlan, val warnings: List<String>)

/**
 * Turns a study-plan PDF into a [StudyPlan]. It understands the layout of the bundled plan: a "Week N" heading,
 * a "Sat 17 Oct - Fri 23 Oct 2026" range, then one row per day with activities such as "LAB 2h" followed by text.
 * Optional parts (phase pages, milestone table, references table) are used when present.
 * The same rules are implemented in tools/extract_plan.ps1, which produced the bundled JSON.
 */
object PlanPdfParser {
    private val kinds = "STUDY|LAB|PROJECT|PRACTICE|REVIEW|LIGHT|EXAM"
    private val weekdays = "Mon|Tue|Wed|Thu|Fri|Sat|Sun"
    private val months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
    private val dayNames = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    private val weekRx = Regex("^Week (\\d+)$")
    private val phaseMarkerRx = Regex("^Phase (P\\d+): ")
    private val rangeRx = Regex("^\\|? ?($weekdays) (\\d+) (\\w{3}) - ($weekdays) (\\d+) (\\w{3}) (\\d{4})$")
    private val titleRx = Regex("^(.*) \\| ([\\d.]+) h$")
    private val dayRx = Regex("^($weekdays) (\\d+) (\\w{3})$")
    private val kindRx = Regex("^($kinds)(?: ([\\d.]+) ?h)?$")
    private val hoursOnlyRx = Regex("^([\\d.]+) h$")
    private val refRx = Regex("\\bR\\d{2}\\b")
    private val phaseHeaderRx = Regex("^(P\\d+) (.+?)\\s*(?:\\|\\s*)?(\\w{3} \\d+ \\w{3} \\d{4}) - (\\w{3} \\d+ \\w{3} \\d{4})$")
    private val phaseNameRx = Regex("^(P\\d+) (.+?)(?: \\|)?$")
    private val dateRangeRx = Regex("^\\|? ?(\\w{3} \\d+ \\w{3} \\d{4}) - (\\w{3} \\d+ \\w{3} \\d{4})$")
    private val fullDateRx = Regex("^\\w{3} (\\d+) (\\w{3}) (\\d{4})$")
    private val pageFooterRx = Regex("^Page \\d+$")
    private val phaseKeys = setOf("Goal", "Hands-on", "Study material", "Split", "Cost", "Proof of work", "Fallback")
    private val sectionEnds = setOf(
        "Costs", "Assumptions and tripwires", "The daily plan", "Progress marker", "References and Material",
        "Milestones (Thursdays)", "Phase by phase",
    )

    private val MAX_BYTES = 30 * 1024 * 1024

    fun parse(bytes: ByteArray): PlanParseResult {
        if (bytes.size > MAX_BYTES) throw PlanImportException("This PDF is too large (limit 30 MB).")
        if (bytes.size < 8 || String(bytes, 0, 5, Charsets.ISO_8859_1) != "%PDF-") {
            throw PlanImportException("This file is not a PDF.")
        }
        val pages = try {
            PdfTextReader.pages(bytes)
        } catch (e: PlanImportException) {
            throw e
        } catch (e: Exception) {
            throw PlanImportException("Could not read the text in this PDF.")
        }
        if (pages.isEmpty()) {
            throw PlanImportException(
                "No readable text found. Scanned or image-only PDFs, and encrypted ones, are not supported."
            )
        }
        return parsePages(pages)
    }

    /** Layout rules, separated from PDF decoding so they can be tested with plain text. */
    internal fun parsePages(pages: List<List<String>>): PlanParseResult {
        val warnings = ArrayList<String>()
        var title: String? = null

        // All lines in order. Headers/footers are dropped; block markers are kept for the references table.
        val all = ArrayList<String>()
        for (page in pages) for (l in page) {
            if (l.startsWith(PdfTextReader.MARKER)) { all += l; continue }
            if (pageFooterRx.matches(l)) continue
            if (l.count { it == '|' } >= 2 && Regex("\\d{4}").containsMatchIn(l) && l.contains(" | ")) {
                if (title == null) title = l.substringBefore(" | ").trim()
                continue
            }
            all += l
        }
        val lines = all.filter { !it.startsWith(PdfTextReader.MARKER) }

        val items = parseWeeks(lines, warnings)
        if (items.isEmpty()) {
            throw PlanImportException(
                "This PDF does not look like a study plan. Expected 'Week N' headings followed by day rows such as " +
                    "'Sat 17 Oct' and activities like 'LAB 2h'."
            )
        }
        val phases = parsePhases(lines)
        val milestones = parseMilestones(lines)
        val references = parseReferences(all)

        for (it in items.flatMap { w -> w.items }) {
            for (r in it.refs) if (r !in references) warnings += "${it.id}: reference $r is not in the references table."
        }

        val flat = items.flatMap { it.items }
        val plan = StudyPlan(
            title = title ?: "Imported study plan",
            start = flat.minOf { it.date },
            end = flat.maxOf { it.date },
            phases = phases,
            milestones = milestones,
            items = flat,
            references = references,
        )
        return PlanParseResult(plan, warnings)
    }

    private class WeekAcc(val n: Int, val phaseId: String) {
        var start: LocalDate? = null
        var end: LocalDate? = null
        var title: String? = null
        var hours: Double = 0.0
        val items = ArrayList<PlanItem>()
    }

    private class ItemAcc(val id: String, val date: String, val kind: String, val minutes: Int, val weekNo: Int, val phaseId: String) {
        val text = StringBuilder()
    }

    private fun date(day: Int, mon: String, year: Int): LocalDate? {
        val m = months.indexOf(mon) + 1
        if (m == 0) return null
        return runCatching { LocalDate.of(year, m, day) }.getOrNull()
    }

    private fun parseWeeks(lines: List<String>, warnings: MutableList<String>): List<WeekAcc> {
        val weeks = ArrayList<WeekAcc>()
        var week: WeekAcc? = null
        var day: LocalDate? = null
        var item: ItemAcc? = null
        var phaseId = "P0"

        fun closeItem() {
            val it = item ?: return
            val w = week ?: return
            val text = it.text.toString().replace(Regex("\\s+"), " ").trim()
            val refs = refRx.findAll(text).map { m -> m.value }.distinct().toList()
            val clean = text.replace(Regex("\\bR\\d{2}\\b[,;]?"), "").replace(Regex("\\s+"), " ").trim()
            w.items += PlanItem(it.id, it.date, it.kind, it.minutes, clean, refs, it.weekNo, it.phaseId)
            item = null
        }

        var started = false
        for (l in lines) {
            if (started && (l == "Progress marker" || l == "References and Material")) break
            val phaseMatch = phaseMarkerRx.find(l)
            if (phaseMatch != null) {
                closeItem()
                phaseId = phaseMatch.groupValues[1]
                continue
            }
            val weekMatch = weekRx.find(l)
            if (weekMatch != null) {
                closeItem()
                started = true
                val created = WeekAcc(weekMatch.groupValues[1].toInt(), phaseId)
                weeks += created
                week = created
                day = null
                continue
            }
            val w = week ?: continue

            if (w.start == null) {
                val m = rangeRx.find(l)
                if (m != null) {
                    val g = m.groupValues
                    val end = date(g[5].toInt(), g[6], g[7].toInt())
                    var start: LocalDate? = null
                    if (end != null) {
                        for (y in listOf(end.year - 1, end.year)) {
                            val cand = date(g[2].toInt(), g[3], y)
                            if (cand != null && !cand.isAfter(end) && end.toEpochDay() - cand.toEpochDay() <= 7) start = cand
                        }
                    }
                    if (start == null || end == null) {
                        warnings += "Week ${w.n}: could not read the date range '$l'."
                    } else {
                        w.start = start
                        w.end = end
                    }
                    continue
                }
            }
            if (w.title == null) {
                val t = titleRx.find(l)
                if (t != null) {
                    w.title = t.groupValues[1].trim()
                    w.hours = t.groupValues[2].toDouble()
                    continue
                }
            }
            val dayMatch = dayRx.find(l)
            if (dayMatch != null) {
                closeItem()
                val s = w.start
                val e = w.end
                var found: LocalDate? = null
                if (s != null && e != null) {
                    var d: LocalDate = s
                    while (!d.isAfter(e)) {
                        if (d.dayOfMonth == dayMatch.groupValues[2].toInt() &&
                            months[d.monthValue - 1] == dayMatch.groupValues[3] &&
                            dayNames[d.dayOfWeek.value - 1] == dayMatch.groupValues[1]
                        ) found = d
                        d = d.plusDays(1)
                    }
                }
                if (found == null) warnings += "Week ${w.n}: day '$l' is outside the week's date range."
                day = found
                continue
            }
            val d = day ?: continue
            if (hoursOnlyRx.matches(l) || l == "-" || l == "OFF") continue
            val kindMatch = kindRx.find(l)
            if (kindMatch != null) {
                closeItem()
                val idx = w.items.count { it.date == d.toString() }
                val hoursText = kindMatch.groupValues[2]
                val minutes = if (hoursText.isEmpty()) 0 else Math.round(hoursText.toDouble() * 60).toInt()
                item = ItemAcc(
                    id = "w%02d-%s-%d".format(java.util.Locale.ROOT, w.n, d, idx),
                    date = d.toString(), kind = kindMatch.groupValues[1], minutes = minutes,
                    weekNo = w.n, phaseId = w.phaseId,
                )
                continue
            }
            item?.text?.append(' ')?.append(l)
        }
        closeItem()

        for (w in weeks) {
            val sum = w.items.sumOf { it.minutes } / 60.0
            if (w.start == null) warnings += "Week ${w.n}: no date range found."
            if (w.hours > 0 && kotlin.math.abs(sum - w.hours) > 0.01) {
                warnings += "Week ${w.n}: activities add up to ${fmt(sum)} h but the week says ${fmt(w.hours)} h."
            }
            if (w.items.any { it.text.isBlank() }) warnings += "Week ${w.n}: an activity has no description."
        }
        return weeks.filter { it.items.isNotEmpty() }
    }

    private fun fmt(h: Double) = if (h % 1.0 == 0.0) h.toInt().toString() else "%.1f".format(java.util.Locale.ROOT, h)

    private fun iso(full: String): String? {
        val m = fullDateRx.find(full) ?: return null
        return date(m.groupValues[1].toInt(), m.groupValues[2], m.groupValues[3].toInt())?.toString()
    }

    private fun parsePhases(lines: List<String>): List<PlanPhase> {
        val begin = lines.indexOf("Phase by phase").let { if (it < 0) 0 else it + 1 }
        var end = lines.size
        for (i in begin until lines.size) {
            if (lines[i] in sectionEnds && lines[i] != "Phase by phase") { end = i; break }
        }
        val phases = ArrayList<PlanPhase>()
        var cur: MutableMap<String, String>? = null
        var key: String? = null
        var i = begin
        while (i < end) {
            val l = lines[i]
            var matched: Triple<String, String, Boolean>? = null
            phaseHeaderRx.find(l)?.let { matched = Triple(it.groupValues[1], it.groupValues[2], true) }
            if (matched == null && i + 1 < end) {
                val nm = phaseNameRx.find(l)
                if (nm != null && dateRangeRx.matches(lines[i + 1])) {
                    matched = Triple(nm.groupValues[1], nm.groupValues[2], true)
                    i++
                }
            }
            val mm = matched
            if (mm != null) {
                cur = mutableMapOf("id" to mm.first, "name" to mm.second.trim().trimEnd('|').trim())
                phases += PlanPhase(mm.first, cur["name"]!!, 0, 0, "", "", "")
                key = null
                i++
                continue
            }
            if (cur != null) {
                if (l in phaseKeys) { key = l; i++; continue }
                if (key != null) cur[key] = ((cur[key] ?: "") + " " + l).trim()
                val idx = phases.lastIndex
                val id = cur["id"]!!
                var planned = 0
                var practice = 0
                Regex("^(\\d+) h: .*\\((\\d+)% practice\\)").find(cur["Split"] ?: "")?.let {
                    planned = it.groupValues[1].toInt()
                    practice = it.groupValues[2].toInt()
                }
                phases[idx] = PlanPhase(
                    id, cur["name"]!!, planned, practice,
                    goal = cur["Goal"] ?: "", proofOfWork = cur["Proof of work"] ?: "", fallback = cur["Fallback"] ?: "",
                    handsOn = cur["Hands-on"] ?: "",
                )
            }
            i++
        }
        return phases
    }

    private fun parseMilestones(lines: List<String>): List<PlanMilestone> {
        val start = lines.indexOfFirst { it.startsWith("Milestones") }
        if (start < 0) return emptyList()
        val out = ArrayList<PlanMilestone>()
        var id: String? = null
        var due: String? = null
        var week = 0
        var done = ""
        fun flush() {
            val i = id ?: return
            val d = due ?: return
            out += PlanMilestone(i, d, week, done.trim())
        }
        val idRx = Regex("^(M\\d+|GATE|EXAM)$")
        for (j in start + 1 until lines.size) {
            val l = lines[j]
            if (l == "Phase by phase" || l == "The daily plan" || l == "Costs") break
            if (idRx.matches(l)) { flush(); id = l; due = null; week = 0; done = ""; continue }
            if (id == null) continue
            if (due == null) {
                val d = iso(l)
                if (d != null) { due = d; continue }
            }
            if (week == 0 && l.matches(Regex("^\\d+$"))) { week = l.toInt(); continue }
            if (l in setOf("ID", "Due", "Week", "Done when")) continue
            done = "$done $l"
        }
        flush()
        return out
    }

    private fun parseReferences(all: List<String>): Map<String, PlanReference> {
        val head = all.indexOf("References and Material")
        if (head < 0) return emptyMap()
        val refs = LinkedHashMap<String, PlanReference>()
        var code: String? = null
        var topic = ""
        var material = ""
        var link = ""
        var hours = 0.0
        fun flush() {
            val c = code ?: return
            refs[c] = PlanReference(c, topic, material, link, hours)
        }
        var i = head + 1
        while (i < all.size) {
            val l = all[i]
            if (!l.startsWith(PdfTextReader.MARKER)) { i++; continue }
            val x = l.split(' ').getOrNull(1)?.toDoubleOrNull() ?: 0.0
            val body = ArrayList<String>()
            var j = i + 1
            while (j < all.size && !all[j].startsWith(PdfTextReader.MARKER)) { body += all[j]; j++ }
            val text = body.joinToString(" ").trim()
            i = j
            when {
                x < 20 && Regex("^R\\d{2}$").matches(text) -> {
                    flush()
                    code = text; topic = ""; material = ""; link = ""; hours = 0.0
                }
                code == null -> {}
                x < 80 -> topic = text
                x < 300 -> material = text
                x < 430 -> link = text
                else -> hoursOnlyRx.find(text)?.let { hours = it.groupValues[1].toDouble() }
            }
        }
        flush()
        return refs
    }
}
