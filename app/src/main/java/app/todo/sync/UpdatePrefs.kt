package app.todo.sync

import android.content.Context

/** Where updates come from. GitHub is the default; the laptop (BaseCamp) is optional. */
enum class UpdateSource { GITHUB, LAPTOP }

/** Update settings and the last answer, kept in SharedPreferences. */
object UpdatePrefs {
    private const val FILE = "update_prefs"
    const val CHECK_INTERVAL_MS = 24 * 60 * 60 * 1000L

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun auto(c: Context) = prefs(c).getBoolean("auto", true)
    fun setAuto(c: Context, on: Boolean) = prefs(c).edit().putBoolean("auto", on).apply()

    fun source(c: Context): UpdateSource =
        if (prefs(c).getString("source", null) == "laptop") UpdateSource.LAPTOP else UpdateSource.GITHUB
    fun setSource(c: Context, s: UpdateSource) =
        prefs(c).edit().putString("source", if (s == UpdateSource.LAPTOP) "laptop" else "github").apply()

    fun lastChecked(c: Context) = prefs(c).getLong("last_checked", 0)
    fun markChecked(c: Context) = prefs(c).edit().putLong("last_checked", System.currentTimeMillis()).apply()
    fun due(c: Context, now: Long = System.currentTimeMillis()) = now - lastChecked(c) >= CHECK_INTERVAL_MS

    fun skipped(c: Context) = prefs(c).getString("skipped", null)
    fun skip(c: Context, version: String) = prefs(c).edit().putString("skipped", version).apply()

    /** The newer release the last check found, as GitHub's JSON reduced to our fields; null when up to date. */
    fun found(c: Context): GithubRelease? = prefs(c).getString("found", null)?.let {
        runCatching {
            val o = org.json.JSONObject(it)
            GithubRelease(o.getString("version"), o.getString("name"), o.getString("notes"), o.getString("url"), o.getString("apk"), o.getLong("size"))
        }.getOrNull()
    }
    fun setFound(c: Context, r: GithubRelease?) {
        val e = prefs(c).edit()
        if (r == null) e.remove("found") else e.putString(
            "found",
            org.json.JSONObject().put("version", r.version).put("name", r.name).put("notes", r.notes)
                .put("url", r.htmlUrl).put("apk", r.apkUrl).put("size", r.apkSize).toString(),
        )
        e.apply()
    }

    /** The version a notification was last shown for, so a daily check does not nag about the same build. */
    fun notified(c: Context) = prefs(c).getString("notified", null)
    fun setNotified(c: Context, v: String) = prefs(c).edit().putString("notified", v).apply()
}
