package app.todo.data

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.zip.Inflater

/**
 * Reads the text out of a PDF's content streams (ASCII85 and/or Flate encoded) without any PDF library.
 *
 * Every text block (BT..ET: a table cell or a paragraph) starts with a marker line "§ x y" holding its position,
 * followed by its text lines. That is enough to rebuild tables by column.
 */
internal object PdfTextReader {
    const val MARKER = "§"

    private val latin1 = Charsets.ISO_8859_1
    private val win1252: Charset = Charset.forName("windows-1252")
    private val streamRx = Regex("stream\r?\n(.*?)endstream", RegexOption.DOT_MATCHES_ALL)
    private val filterRx = Regex("/Filter\\s*(\\[[^\\]]*\\]|/\\w+)")
    private val nameRx = Regex("/(\\w+)")
    private val tokenRx = Regex("""(-?[\d.]+) -?[\d.]+ -?[\d.]+ -?[\d.]+ (-?[\d.]+) (-?[\d.]+) cm|\bBT\b|\(((?:\\.|[^\\)])*)\)""")

    /** A compressed stream that unpacks to more than this is skipped: page text is far smaller. */
    private const val MAX_STREAM = 8 * 1024 * 1024
    /** All the page text together; a small file can otherwise unpack to enough to run the phone out of memory. */
    private const val MAX_TEXT = 16 * 1024 * 1024

    /** One list of lines per content stream that contains text, in file order. */
    fun pages(bytes: ByteArray): List<List<String>> {
        val s = String(bytes, latin1)
        val pages = ArrayList<List<String>>()
        var textSize = 0L
        for (m in streamRx.findAll(s)) {
            val objStart = s.lastIndexOf("obj", m.range.first).coerceAtLeast(0)
            val dict = s.substring(objStart, m.range.first)
            val filters = filterRx.find(dict)?.groupValues?.get(1)
                ?.let { f -> nameRx.findAll(f).map { it.groupValues[1] }.toList() } ?: emptyList()
            var data = m.groupValues[1].toByteArray(latin1)
            var ok = true
            for (f in filters) {
                data = when (f) {
                    "ASCII85Decode", "A85" -> ascii85(data)
                    "FlateDecode", "Fl" -> inflate(data) ?: run { ok = false; data }
                    else -> { ok = false; data }
                }
                if (!ok) break
            }
            if (!ok) continue
            val text = String(data, latin1)
            if (!text.contains("BT")) continue
            textSize += text.length
            if (textSize > MAX_TEXT) throw PlanImportException("This PDF holds too much text to be a study plan.")
            pages += tokenize(text)
        }
        return pages
    }

    private fun tokenize(content: String): List<String> {
        val out = ArrayList<String>()
        var x = "0"
        var y = "0"
        for (t in tokenRx.findAll(content)) {
            when {
                t.value.endsWith(" cm") -> { x = t.groupValues[2]; y = t.groupValues[3] }
                t.value == "BT" -> out += "$MARKER $x $y"
                else -> {
                    val line = unescape(t.groupValues[4])
                    // Strings are raw bytes read as Latin-1; PDF's WinAnsi is Windows-1252.
                    out += String(line.toByteArray(latin1), win1252).trim()
                }
            }
        }
        return out.filter { it.isNotEmpty() }
    }

    private fun unescape(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                i++
                val e = s[i]
                if (e.isDigit()) {
                    var j = i
                    var v = 0
                    var n = 0
                    while (j < s.length && n < 3 && s[j].isDigit()) { v = v * 8 + (s[j] - '0'); j++; n++ }
                    sb.append(v.toChar())
                    i = j
                    continue
                }
                sb.append(e)
            } else sb.append(c)
            i++
        }
        return sb.toString()
    }

    private fun ascii85(input: ByteArray): ByteArray {
        val text = StringBuilder()
        for (b in input) { val ch = b.toInt().toChar(); if (!ch.isWhitespace()) text.append(ch) }
        var t = text.toString()
        if (t.startsWith("<~")) t = t.substring(2)
        if (t.endsWith("~>")) t = t.substring(0, t.length - 2)
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < t.length) {
            if (t[i] == 'z') { out.write(ByteArray(4)); i++; continue }
            val c = minOf(5, t.length - i)
            var v = 0L
            for (k in 0 until 5) {
                val d = if (k < c) t[i + k].code - 33 else 84
                v = v * 85 + d
            }
            val b = byteArrayOf((v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte())
            out.write(b, 0, c - 1)
            i += c
        }
        return out.toByteArray()
    }

    private fun inflate(input: ByteArray): ByteArray? {
        val inflater = Inflater()
        return try {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            while (!inflater.finished()) {
                val n = inflater.inflate(buf)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) break
                if (out.size() + n > MAX_STREAM) return null
                out.write(buf, 0, n)
            }
            out.toByteArray()
        } catch (e: Exception) {
            null
        } finally {
            inflater.end()
        }
    }
}
