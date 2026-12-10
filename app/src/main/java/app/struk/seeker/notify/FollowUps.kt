package app.struk.seeker.notify

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import app.struk.seeker.MainActivity
import app.struk.seeker.R
import app.struk.seeker.data.Entry
import app.struk.seeker.data.FOLLOW_AFTER_S
import app.struk.seeker.data.Followup
import app.struk.seeker.data.Format
import app.struk.seeker.data.ReceiptStore
import app.struk.seeker.data.StrukApi
import app.struk.seeker.data.symbolShown
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * Follow-up notices: one unit of work per follow-up struk has not made yet, run fifteen minutes
 * after it is due. The worker reads the result again; when the row is there it says so once.
 */
object FollowUps {
    private const val LATE_MS = 15 * 60_000L
    private const val GIVE_UP_MS = 6 * 3_600_000L
    const val KEY_ID = "id"
    const val KEY_AFTER = "after"
    const val KEY_DUE = "due"

    /** Where the worker reads a result from. Debug builds point it at a fixture; nothing else changes it. */
    @Volatile
    var source: suspend (Context, String) -> Entry = { context, id ->
        StrukApi.receipt(id).also { withContext(Dispatchers.IO) { ReceiptStore(context).save(it) } }
    }

    private fun tag(id: String) = "followup-$id"

    fun schedule(context: Context, entry: Entry, nowMs: Long = System.currentTimeMillis()) {
        val work = WorkManager.getInstance(context)
        for (after in FOLLOW_AFTER_S) {
            if (entry.followups.any { it.afterS == after }) continue
            val due = (entry.receipt.post.postedTs + after) * 1000 + LATE_MS
            if (nowMs > due + GIVE_UP_MS) continue
            work.enqueueUniqueWork("${tag(entry.id)}-$after", ExistingWorkPolicy.REPLACE, request(entry.id, after, due, (due - nowMs).coerceAtLeast(0)))
        }
    }

    fun request(id: String, after: Long, dueMs: Long, delayMs: Long) = OneTimeWorkRequestBuilder<FollowUpWorker>()
        .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        // 10, 20, 40, 80, 160 minutes: the last retry falls inside the six hours the worker allows.
        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 10, TimeUnit.MINUTES)
        .setInputData(workDataOf(KEY_ID to id, KEY_AFTER to after, KEY_DUE to dueMs))
        .addTag(tag(id))
        .build()

    fun cancel(context: Context, id: String) {
        WorkManager.getInstance(context).cancelAllWorkByTag(tag(id))
    }

    fun gaveUp(dueMs: Long, nowMs: Long = System.currentTimeMillis()) = nowMs > dueMs + GIVE_UP_MS

    private fun noticeId(id: String, after: Long) = "$id-$after".hashCode()

    /** "$HOPE, 1 hour later: market cap $49.9K, up 71%". */
    fun text(context: Context, entry: Entry, row: Followup): String {
        val res = context.resources
        val after = row.afterS
        val later = when {
            after < 3_600 -> res.getQuantityString(R.plurals.since_later_minutes, (after / 60).toInt(), (after / 60).toInt())
            after < 172_800 -> res.getQuantityString(R.plurals.since_later_hours, (after / 3_600).toInt(), (after / 3_600).toInt())
            else -> res.getQuantityString(R.plurals.since_later_days, (after / 86_400).toInt(), (after / 86_400).toInt())
        }
        val fdv = row.fdvUsd
        val change = row.changePct
        if (fdv == null || change == null) return context.getString(R.string.notice_no_price, entry.symbolShown(), later)
        val moved = Format.pct(abs(change)).removePrefix("+")
        val words = context.getString(if (change > 0) R.string.notice_up else if (change < 0) R.string.notice_lost else R.string.notice_flat, moved)
        return context.getString(R.string.notice_followup, entry.symbolShown(), later, Format.money(fdv), words)
    }

    /** Posts the notice; a tap opens the result. Says nothing when notifications are off. */
    fun post(context: Context, entry: Entry, row: Followup) {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return
        val open = Intent(Intent.ACTION_VIEW, Uri.parse(StrukApi.receiptUrl(entry.id)), context, MainActivity::class.java)
        val text = text(context, entry, row)
        val notice = Notification.Builder(context, MainActivity.CHANNEL_FOLLOW_UPS)
            .setSmallIcon(R.drawable.ic_stat_struk)
            .setContentTitle(context.getString(R.string.app_name))
            .setContentText(text)
            .setSubText(context.getString(R.string.attribution))
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(PendingIntent.getActivity(context, noticeId(entry.id, row.afterS), open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            .setAutoCancel(true)
            .build()
        manager.notify(noticeId(entry.id, row.afterS), notice)
    }

    fun clear(context: Context, id: String, after: Long) {
        context.getSystemService(NotificationManager::class.java).cancel(noticeId(id, after))
    }
}

class FollowUpWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getString(FollowUps.KEY_ID) ?: return Result.failure()
        val after = inputData.getLong(FollowUps.KEY_AFTER, 0)
        val due = inputData.getLong(FollowUps.KEY_DUE, 0)
        // struk has not made the follow-up yet, or could not be reached: later, until six hours past due.
        val wait = if (FollowUps.gaveUp(due)) Result.failure() else Result.retry()
        val entry = try {
            FollowUps.source(applicationContext, id)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // Refused by struk, offline, or an answer that does not parse: all worth another try.
            return wait
        }
        val row = entry.followups.firstOrNull { it.afterS == after } ?: return wait
        FollowUps.post(applicationContext, entry, row)
        return Result.success()
    }
}
