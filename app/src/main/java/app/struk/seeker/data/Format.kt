package app.struk.seeker.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs

/** Figures as the site prints them (`site.rs`), so app and web show one receipt. */
object Format {
    /** `$28.7K`, `$1.40M`, `$16.62` */
    fun money(v: Double): String {
        val a = abs(v)
        return when {
            a >= 1e9 -> "$%.2fB".format(Locale.US, v / 1e9)
            a >= 1e6 -> "$%.2fM".format(Locale.US, v / 1e6)
            a >= 1e3 -> "$%.1fK".format(Locale.US, v / 1e3)
            a >= 1.0 || a == 0.0 -> "$%.0f".format(Locale.US, v)
            else -> "$%.2f".format(Locale.US, v)
        }
    }

    /** A whole number with thousands separators: 961,133,191. */
    fun grouped(v: Double): String = "%,.0f".format(Locale.US, v)

    fun grouped(v: Long): String = "%,d".format(Locale.US, v)

    /** A change in percent. One decimal where rounding would mislead: -99.7 is not -100, +0.2 is not 0. */
    fun pct(v: Double): String {
        val a = abs(v)
        return if (a < 1.0 || (a >= 99.5 && a < 100.0)) "%+.1f%%".format(Locale.US, v) else "%+.0f%%".format(Locale.US, v)
    }

    fun share(v: Double): String = "%.1f%%".format(Locale.US, v)

    fun swing(v: Double): String = "%.1f".format(Locale.US, v)

    /** First 4 and last 4, for addresses and hashes. */
    fun middle(s: String): String = if (s.length <= 9) s else s.take(4) + "…" + s.takeLast(4)

    private val stamp = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm O", Locale.US)
    private val due = DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale.US)

    /** The phone's own zone with its offset ("GMT+7"), so a screenshot of a slip still says when. */
    fun time(ts: Long, zone: ZoneId = ZoneId.systemDefault()): String = stamp.format(Instant.ofEpochSecond(ts).atZone(zone))

    fun dueTime(ts: Long, zone: ZoneId = ZoneId.systemDefault()): String = due.format(Instant.ofEpochSecond(ts).atZone(zone))
}
