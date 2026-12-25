package app.todo.sync

import org.json.JSONObject

/** The newest published release on GitHub, reduced to what the updater needs. */
data class GithubRelease(
    val version: String,
    val name: String,
    val notes: String,
    val htmlUrl: String,
    val apkUrl: String,
    val apkSize: Long,
)

/** Parsing of GitHub's "latest release" answer and version comparison. Pure, so it is unit tested. */
object ReleaseLogic {
    /** "v1.22" -> "1.22"; "1.5-debug" -> "1.5". */
    fun cleanVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+').trim()

    /** Compares dot-separated numbers part by part: 1.9 < 1.10, and 1.0.0 == 1.0. Non-numbers count as 0. */
    fun compareVersions(a: String, b: String): Int {
        val x = cleanVersion(a).split('.').map { it.toIntOrNull() ?: 0 }
        val y = cleanVersion(b).split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun isNewer(remote: String, installed: String): Boolean = compareVersions(remote, installed) > 0

    /** Android's optString turns a JSON null into the word "null". */
    private fun JSONObject.text(key: String): String = if (isNull(key)) "" else optString(key)

    /** Returns null for a draft, a prerelease, or a release without an .apk asset or tag. */
    fun parse(json: String): GithubRelease? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val version = cleanVersion(o.optString("tag_name"))
        if (version.isEmpty()) return null
        val assets = o.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk", ignoreCase = true)) {
                val url = a.optString("browser_download_url")
                if (url.isEmpty()) continue
                return GithubRelease(
                    version = version,
                    name = o.text("name").ifBlank { "ToDo $version" },
                    notes = o.text("body"),
                    htmlUrl = o.text("html_url"),
                    apkUrl = url,
                    apkSize = a.optLong("size", 0),
                )
            }
        }
        return null
    }
}
