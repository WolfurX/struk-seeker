package app.struk.seeker

import android.content.Intent
import android.content.pm.ActivityInfo
import app.struk.seeker.data.Entry
import app.struk.seeker.data.Refusal
import app.struk.seeker.data.SeekerFacts
import app.struk.seeker.data.parseEntry
import java.math.BigDecimal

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
 *   stamp waiting|stamped|fresh, sheet true, proof true (the fold open)
 *   scroll <dp>        start a result scrolled this far (screens cannot be scrolled over adb here)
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
                "waiting" -> vm.debugStamp(entry.id, StampState.Waiting)
                "stamped" -> vm.debugStamp(entry.id, StampState.Stamped(DEMO_WALLET, fresh = false))
                "fresh" -> vm.debugStamp(entry.id, StampState.Stamped(DEMO_WALLET, fresh = true))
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
