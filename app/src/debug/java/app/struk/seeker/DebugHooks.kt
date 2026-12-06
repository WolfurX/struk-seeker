package app.struk.seeker

import android.content.Intent
import android.util.Log
import android.content.pm.ActivityInfo
import app.struk.seeker.data.Entry
import app.struk.seeker.data.Refusal
import app.struk.seeker.data.SeekerFacts
import app.struk.seeker.data.parseEntry
import java.math.BigDecimal
import androidx.work.ExistingWorkPolicy
import androidx.work.WorkManager
import app.struk.seeker.data.FOLLOW_AFTER_S
import app.struk.seeker.notify.FollowUps
import app.struk.seeker.data.MemoStamp
import org.json.JSONObject

/**
 * Fixture mode, debug builds only: every state without the network, the wallet or a tap.
 * Fixtures stay in memory and never reach the receipt store.
 *
 *   adb shell am start -n app.struk.seeker/.MainActivity --es fixture f841
 *
 * Extras (all strings):
 *   fixture <name>     open assets/fixtures/receipt-<name>.json as a receipt
 *   arrive true        with fixture: as a check that just finished (arrival and stamps)
 *   progress 0.5       with arrive: hold the arrival at this point
 *   list seed|empty    "Your receipts" from the fixtures, or none
 *   open <id>          navigate to a seeded receipt from Check (the shared-bounds move)
 *   screen checking|wallet
 *   refusal rate|daily|notoken|toolong|notext|onlytg|tgmissing|tgedited|server|offline|timeout|other
 *   text <post or link>, submit true
 *   wallet <address>|none, facts real|held|none|failed|reading, loading true
 *   stamp waiting|confirming|failed|stamped|fresh (screen states only, never a wallet), sheet true, proof true (the fold open)
 *   scroll <dp>        start a result scrolled this far (screens cannot be scrolled over adb here)
 *   pending expired    with fixture: leave an expired stamp marker for the next cold start to resolve
 *   own true|false     with fixture: as a result he checked himself, or one opened from a link
 *   notify <seconds>|clear   with fixture: run one follow-up worker now for that follow-up (3600, 86400, 604800), or clear its notices
 *   motion off|on, landscape true
 */
object DebugHooks {
    private val names = listOf("2b7c", "f841", "fff0", "00ab", "695f", "fresh", "worst")

    fun handle(activity: MainActivity, intent: Intent, vm: MainViewModel) {
        val extras = intent.extras ?: return
        fun s(key: String) = extras.getString(key)
        fun fixture(name: String): Entry = parseEntry(activity.assets.open("fixtures/receipt-$name.json").bufferedReader().use { it.readText() })

        if (s("landscape") == "true") activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        vm.debug.value = DebugOptions(
            reduceMotion = when (s("motion")) { "off" -> true; "on" -> false; else -> null },
            arrivalProgress = s("progress")?.toFloatOrNull(),
            sheet = s("sheet") == "true",
            proof = s("proof") == "true",
            scrollDp = s("scroll")?.toIntOrNull() ?: 0,
            own = s("own")?.let { it == "true" },
        )
        when (s("list")) {
            "seed" -> vm.debugSeed(names.map(::fixture), list = true)
            "empty" -> vm.debugEmptyList()
        }
        s("text")?.let(vm::setText)
        s("refusal")?.let {
            vm.debugRefusal(
                when (it) {
                    "rate" -> Refusal.RateCaller(7)
                    "daily" -> Refusal.DailyCap
                    "notoken" -> Refusal.NoToken
                    "toolong" -> Refusal.TooLong
                    "notext" -> Refusal.NoText
                    "onlytg" -> Refusal.OnlyTelegram
                    "tgmissing" -> Refusal.TelegramMissing
                    "tgedited" -> Refusal.TelegramEdited
                    "server" -> Refusal.Server(502)
                    "timeout" -> Refusal.Timeout
                    "other" -> Refusal.Other("CoinGecko lists no pool for that token")
                    else -> Refusal.Offline
                },
            )
        }
        s("wallet")?.let { address ->
            val facts = when (s("facts")) {
                "held" -> FactsState.Read(SeekerFacts(true, BigDecimal("12480.5"), 477_991_656))
                "none" -> FactsState.Read(SeekerFacts(false, BigDecimal.ZERO, 477_991_656))
                "failed" -> FactsState.Failed
                "reading" -> FactsState.Reading
                else -> null
            }
            vm.debugWallet(address.takeIf { it != "none" }, facts, loading = s("loading") == "true")
        }
        s("fixture")?.let { name ->
            val entry = fixture(name)
            vm.debugSeed(listOf(entry), list = false)
            when (s("stamp")) {
                // None of these reaches a wallet or the network: they only set what the screen shows.
                "waiting" -> vm.debugStamp(entry.id, StampState.Wallet)
                "confirming" -> vm.debugStamp(entry.id, StampState.Confirming)
                "failed" -> vm.debugStamp(entry.id, StampState.Failed(StampFailure.Expired))
                // Shown with struk's own anchor signature for this fixture, so the link row is real to look at.
                "stamped" -> vm.debugStamp(entry.id, StampState.Stamped(DEMO_WALLET, entry.anchor?.signature, 0, 0, fresh = false))
                "fresh" -> vm.debugStamp(entry.id, StampState.Stamped(DEMO_WALLET, entry.anchor?.signature, 0, 0, fresh = true))
            }
            // A marker as a killed process would leave it, already too old to land: the next cold
            // start must resolve it to "not stamped" and remove it. Reads mainnet, sends nothing.
            if (s("pending") == "expired") {
                val marker = JSONObject().put("memo", MemoStamp.memo(entry.hash)).put("address", DEMO_WALLET).put("lastValid", 1L).put("signature", JSONObject.NULL)
                activity.getSharedPreferences("struk", 0).edit().putString("pending." + entry.id, marker.toString()).commit()
            }
            when (val notify = s("notify")) {
                null -> Unit
                "clear" -> FOLLOW_AFTER_S.forEach { FollowUps.clear(activity, entry.id, it) }
                else -> {
                    // One real worker run, now, reading this fixture in place of the server.
                    val after = notify.toLong()
                    FollowUps.source = { _, _ -> entry }
                    // The phone may have notifications off for struk: the wording is in the log either way.
                    entry.followups.firstOrNull { it.afterS == after }?.let { Log.i("struk-debug", "notice: " + FollowUps.text(activity, entry, it)) }
                    WorkManager.getInstance(activity).enqueueUniqueWork(
                        "debug-followup",
                        ExistingWorkPolicy.REPLACE,
                        FollowUps.request(entry.id, after, System.currentTimeMillis(), 0),
                    )
                }
            }
            if (s("arrive") == "true") vm.debugPhase(CheckPhase.Arrived(entry)) else vm.requestRoute("receipt/${entry.id}")
        }
        s("open")?.let { vm.requestRoute("receipt/$it") }
        when (s("screen")) {
            "checking" -> vm.debugPhase(CheckPhase.Running)
            "wallet" -> vm.requestRoute("wallet")
        }
        if (s("submit") == "true") vm.check()
    }

    /** The holder used as the example in Solana Mobile's SGT package README. */
    private const val DEMO_WALLET = "D2ehKLUQApN8ZxcANjwuTJC7bk7BMJn2voofXy17tCrs"
}
