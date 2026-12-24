package ai.antigem.ui.donate

import ai.antigem.i18n.L
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.net.Uri

/**
 * Where donations go (Settings → Donate), and when the one-time "Is AntiGem being good to you?" ask may show.
 *
 * The ask comes after an agent reply finishes, never at start-up: not before [WAIT_MS] after the app first got here
 * (a fresh install and an update alike) and not before replies finished on [MIN_DAYS_USED] different days. "Maybe
 * later" (or closing it) asks again after [AGAIN_AFTER_MS], at most [MAX_ASKS] times in all; any other answer ends it.
 * Nothing here runs at start-up; the few values are in a small prefs file of their own.
 */
object Donate {
    /**
     * Turn on once the donate page (buymemomo.com/antigem) is verified and public. While off, release builds show no
     * Donate row or page in Settings and never ask; debug builds always have it, to try it out.
     */
    private const val LINK_VERIFIED = true

    /** Whether the Donate page and the ask exist in this build. */
    val enabled: Boolean = LINK_VERIFIED || ai.antigem.BuildConfig.DEBUG

    class Link(val emoji: String, val name: () -> String, val note: String, val url: String)

    /** Every way to donate, in the order the Donate page shows them; the first is also the ask's button. */
    val links: List<Link> = listOf(
        Link("🥟", { L.donate.page.buyMeAMomo }, "buymemomo.com/antigem", "https://buymemomo.com/antigem"),
    )

    const val CONTRIBUTORS_URL = "https://github.com/antigem/antigem/graphs/contributors"
    const val ISSUES_URL = "https://github.com/antigem/antigem/issues/new"

    private const val FILE = "donate_ask"
    private const val K_START = "start"
    private const val K_DAY = "day"
    private const val K_DAYS = "days"
    private const val K_ASKED = "asked"
    private const val K_NEXT = "next"
    private const val K_DONE = "done"

    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val WAIT_MS = 3 * DAY_MS
    private const val MIN_DAYS_USED = 5
    private const val AGAIN_AFTER_MS = 30 * DAY_MS
    private const val MAX_ASKS = 2

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Whether the ask may still come some day (not answered, not asked [MAX_ASKS] times). Disk: off the main thread. */
    fun stillAsking(context: Context): Boolean {
        if (!enabled) return false
        val p = prefs(context)
        return !p.getBoolean(K_DONE, false) && p.getInt(K_ASKED, 0) < MAX_ASKS
    }

    /**
     * A reply just finished: counts today as a day of use (once a day), starts the clock the first time, and says
     * whether the ask is due now. Disk: off the main thread.
     */
    fun replyFinished(context: Context): Boolean {
        val p = prefs(context)
        val now = System.currentTimeMillis()
        val today = now / DAY_MS
        val edit = p.edit()
        var changed = false
        if (!p.contains(K_START)) {
            edit.putLong(K_START, now)
            changed = true
        }
        if (p.getLong(K_DAY, -1L) != today) {
            edit.putLong(K_DAY, today).putInt(K_DAYS, p.getInt(K_DAYS, 0) + 1)
            changed = true
        }
        if (changed) edit.apply()
        return stillAsking(context) &&
            now - p.getLong(K_START, now) >= WAIT_MS &&
            p.getInt(K_DAYS, 0) >= MIN_DAYS_USED &&
            now >= p.getLong(K_NEXT, 0L)
    }

    /** The ask is on screen: one of the [MAX_ASKS], and the next one no sooner than [AGAIN_AFTER_MS]. */
    fun asked(context: Context) {
        val p = prefs(context)
        p.edit().putInt(K_ASKED, p.getInt(K_ASKED, 0) + 1).putLong(K_NEXT, System.currentTimeMillis() + AGAIN_AFTER_MS).apply()
    }

    /** Answered (donated, "broke too", or not happy): never asked again. */
    fun answered(context: Context) {
        prefs(context).edit().putBoolean(K_DONE, true).apply()
    }

    fun open(context: Context, url: String) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    fun shareApp(context: Context) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, L.donate.page.shareText)
            context.startActivity(Intent.createChooser(send, null))
        }
    }
}
