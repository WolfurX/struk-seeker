package app.struk.seeker

import android.app.Application
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import app.struk.seeker.data.Entry
import app.struk.seeker.data.ReceiptStore
import app.struk.seeker.data.Refusal
import app.struk.seeker.data.Refused
import app.struk.seeker.data.SeekerFacts
import app.struk.seeker.data.SeekerRpc
import app.struk.seeker.data.StrukApi
import app.struk.seeker.data.Summary
import app.struk.seeker.data.mayHaveGrown
import app.struk.seeker.data.summary
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The check form. Shared text and the shortcut write to it, so it lives here and not in the screen. */
data class CheckForm(val text: String = "", val focus: Int = 0)

/** The check in flight. `Arrived` carries the receipt the print screen lets out of the slot. */
sealed interface CheckPhase {
    data object Idle : CheckPhase
    data object Running : CheckPhase
    data class Arrived(val entry: Entry) : CheckPhase
}

sealed interface FactsState {
    data object Idle : FactsState
    data object Reading : FactsState
    data class Read(val facts: SeekerFacts) : FactsState
    data object Failed : FactsState
}

data class WalletUiState(
    val address: String? = null,
    val isLoading: Boolean = false,
    val facts: FactsState = FactsState.Idle,
)

/** What a debug build can pin for a screenshot; nothing in a release build sets these. */
data class DebugOptions(val reduceMotion: Boolean? = null, val arrivalProgress: Float? = null, val sheet: Boolean = false, val proof: Boolean = false, val scrollDp: Int = 0)

/** A receipt screen's content: from the phone, from the server, or neither. */
sealed interface ReceiptLoad {
    data object Loading : ReceiptLoad
    data class Ready(val entry: Entry) : ReceiptLoad
    data class Failed(val refusal: Refusal) : ReceiptLoad
}

/** The user's own stamp on a receipt. Round 1: nothing is signed or sent, see [MainViewModel.stamp]. */
sealed interface StampState {
    data object None : StampState
    data object Waiting : StampState
    data class Stamped(val address: String, val fresh: Boolean) : StampState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val dialogs = SeekerConnectDialogState()

    // The identity wallets show and verify against the site's Digital Asset Links file.
    private val seekerConnect = SeekerConnect(
        SeekerConnectConfig(
            identity = DappIdentity("struk", "https://struk-3ui.pages.dev", "icon-192.png"),
            chain = CHAIN,
        ),
        MwaSeekerLink(application),
        SharedPreferencesAuthorizationCache(application),
        dialogs,
    )

    private val store = ReceiptStore(application)
    private val prefs = application.getSharedPreferences("struk", 0)

    /** Receipts that never touch the store: debug fixtures. */
    private val memory = MutableStateFlow<Map<String, Entry>>(emptyMap())
    private val seeded = MutableStateFlow<List<Summary>?>(null)

    private val _wallet = MutableStateFlow(WalletUiState())
    val wallet: StateFlow<WalletUiState> = _wallet.asStateFlow()

    private val _form = MutableStateFlow(CheckForm())
    val form: StateFlow<CheckForm> = _form.asStateFlow()

    private val _phase = MutableStateFlow<CheckPhase>(CheckPhase.Idle)
    val phase: StateFlow<CheckPhase> = _phase.asStateFlow()

    private val _refusal = MutableStateFlow<Refusal?>(null)
    val refusal: StateFlow<Refusal?> = _refusal.asStateFlow()

    private val _receipts = MutableStateFlow<List<Summary>>(emptyList())
    val receipts: StateFlow<List<Summary>> = _receipts.asStateFlow()

    /** A place the activity was asked for (App Link, shared text, shortcut); the nav host takes it. */
    private val _route = MutableStateFlow<String?>(null)
    val route: StateFlow<String?> = _route.asStateFlow()

    /** Debug builds only: see DebugHooks. Always the defaults in a release build. */
    val debug = MutableStateFlow(DebugOptions())

    private val _stamps = MutableStateFlow<Map<String, StampState>>(emptyMap())
    val stamps: StateFlow<Map<String, StampState>> = _stamps.asStateFlow()

    private val _notified = MutableStateFlow(prefs.getStringSet(KEY_NOTIFIED, emptySet()).orEmpty().toSet())
    val notified: StateFlow<Set<String>> = _notified.asStateFlow()

    private var checkJob: Job? = null
    private var factsJob: Job? = null

    init {
        seekerConnect.authorization
            .onEach { authorization ->
                val address = authorization?.accounts?.first()?.address
                val changed = address != _wallet.value.address
                _wallet.update { it.copy(address = address, facts = if (changed) FactsState.Idle else it.facts) }
            }
            .launchIn(viewModelScope)
        viewModelScope.launch { seekerConnect.restore() }
        refreshReceipts()
    }

    // Wallet

    fun connect(host: ComponentActivity) = host.lifecycleScope.launch {
        perform { seekerConnect.connect(host) }
    }

    fun disconnect() = viewModelScope.launch {
        perform { seekerConnect.disconnect() }
    }

    /** Connect failures are shown by SeekerConnectDialogs at the root, and nowhere else. */
    private suspend fun perform(action: suspend () -> Unit) {
        _wallet.update { it.copy(isLoading = true) }
        try {
            action()
        } catch (_: SeekerConnectException) {
        } finally {
            _wallet.update { it.copy(isLoading = false) }
        }
    }

    /** Reads the Seeker facts for the connected address, once per address unless asked again. */
    fun readFacts(force: Boolean = false) {
        val address = _wallet.value.address ?: return
        val state = _wallet.value.facts
        if (!force && state != FactsState.Idle) return
        factsJob?.cancel()
        factsJob = viewModelScope.launch {
            _wallet.update { it.copy(facts = FactsState.Reading) }
            val read = runCatching { SeekerRpc.facts(address) }
            ensureActive()
            if (_wallet.value.address == address) {
                _wallet.update { it.copy(facts = read.fold({ f -> FactsState.Read(f) }, { FactsState.Failed })) }
            }
        }
    }

    // Check

    fun setText(text: String) = _form.update { it.copy(text = text) }

    /** Text shared or pasted into the app fills the box as it is; a Telegram link alone is read by the server. */
    fun share(text: String) {
        _refusal.value = null
        _form.update { CheckForm(text = text.trim(), focus = it.focus) }
    }

    /** The launcher shortcut: Check, with the box focused. */
    fun focusPitch() = _form.update { it.copy(focus = it.focus + 1) }

    fun dismissRefusal() {
        _refusal.value = null
    }

    fun check() {
        if (_phase.value == CheckPhase.Running) return
        val form = _form.value
        _refusal.value = null
        _phase.value = CheckPhase.Running
        checkJob = viewModelScope.launch {
            val started = SystemClock.elapsedRealtime()
            val result = runCatching {
                val id = StrukApi.check(form.text.trim())
                StrukApi.receipt(id).also { withContext(Dispatchers.IO) { store.markChecked(it, System.currentTimeMillis()) } }
            }
            ensureActive()
            // The printing strip shows from SHOW_AFTER_MS; once up it stays at least MIN_SHOWN_MS.
            val elapsed = SystemClock.elapsedRealtime() - started
            if (elapsed in SHOW_AFTER_MS until SHOW_AFTER_MS + MIN_SHOWN_MS) delay(SHOW_AFTER_MS + MIN_SHOWN_MS - elapsed)
            result.fold(
                onSuccess = { entry ->
                    _form.update { CheckForm(focus = it.focus) }
                    refreshReceipts()
                    _phase.value = CheckPhase.Arrived(entry)
                },
                onFailure = { e ->
                    _refusal.value = (e as? Refused)?.refusal ?: Refusal.Offline
                    _phase.value = CheckPhase.Idle
                },
            )
        }
    }

    fun cancelCheck() {
        checkJob?.cancel()
        if (_phase.value == CheckPhase.Running) _phase.value = CheckPhase.Idle
    }

    /** The print screen was left: the arrival is over. */
    fun leaveArrival() {
        if (_phase.value is CheckPhase.Arrived) _phase.value = CheckPhase.Idle
    }

    // Receipts

    private fun refreshReceipts() = viewModelScope.launch {
        val stored = withContext(Dispatchers.IO) { store.checked() }
        _receipts.value = seeded.value ?: stored
    }

    fun requestRoute(route: String) {
        _route.value = route
    }

    fun routeTaken() {
        _route.value = null
    }

    /** The phone's copy at once, so a row and its receipt can share bounds from the first frame. */
    fun peek(id: String): Entry? = memory.value[id] ?: store.load(id)

    /**
     * A receipt for its screen: the phone's copy first, then the server's when the phone has none or
     * the server may have added a fingerprint or a follow-up since.
     */
    suspend fun load(id: String, emit: (ReceiptLoad) -> Unit) {
        val local = memory.value[id] ?: withContext(Dispatchers.IO) { store.load(id) }
        if (local != null) emit(ReceiptLoad.Ready(local))
        if (id in memory.value) return
        if (local != null && !local.mayHaveGrown(System.currentTimeMillis() / 1000)) return
        try {
            val fresh = StrukApi.receipt(id)
            withContext(Dispatchers.IO) { store.save(fresh) }
            emit(ReceiptLoad.Ready(fresh))
        } catch (e: Refused) {
            if (local == null) emit(ReceiptLoad.Failed(e.refusal))
        }
    }

    // Stamp

    /**
     * ROUND 1 STUB. Round 2 builds an SPL Memo transaction (`struk:v1:<hash>`) and sends it with
     * `seekerConnect.signAndSendTransactions`. Here nothing is signed and nothing is sent: the call
     * waits as a wallet round trip would, then reports success so the stamp moment can be judged.
     * The slip prints "stub, nothing sent in round 1" where the signature will go.
     */
    fun stamp(id: String) {
        val address = _wallet.value.address ?: return
        if (_stamps.value[id] is StampState.Waiting) return
        viewModelScope.launch {
            _stamps.update { it + (id to StampState.Waiting) }
            delay(1_200)
            _stamps.update { it + (id to StampState.Stamped(address, fresh = true)) }
        }
    }

    /** The stamp has landed once; a recomposition or a return to the screen shows it in place. */
    fun stampSettled(id: String) {
        val s = _stamps.value[id] as? StampState.Stamped ?: return
        if (s.fresh) _stamps.update { it + (id to s.copy(fresh = false)) }
    }

    // Follow-ups

    /**
     * ROUND 1 STUB. Round 2 schedules the +1 h, +24 h and +7 d notifications with WorkManager. Here
     * the choice is only remembered; the caller has already asked for the notification permission.
     */
    fun scheduleFollowUps(id: String) {
        val next = _notified.value + id
        _notified.value = next
        prefs.edit().putStringSet(KEY_NOTIFIED, next).apply()
    }

    // Debug builds only (DebugHooks): states without the network, the wallet or a tap.

    fun debugSeed(entries: List<Entry>, list: Boolean) {
        memory.update { it + entries.associateBy { e -> e.id } }
        if (list) {
            val now = System.currentTimeMillis()
            val gaps = listOf(4L, 190L, 1_500L, 4_400L, 12_000L, 30_000L, 50_000L)
            seeded.value = entries.mapIndexed { i, e -> e.summary(now - gaps[i % gaps.size] * 60_000L) }
            _receipts.value = seeded.value.orEmpty()
        }
    }

    fun debugEmptyList() {
        seeded.value = emptyList()
        _receipts.value = emptyList()
    }

    fun debugPhase(phase: CheckPhase) {
        _phase.value = phase
    }

    fun debugRefusal(refusal: Refusal) {
        _refusal.value = refusal
    }

    fun debugWallet(address: String?, facts: FactsState?, loading: Boolean = false) {
        _wallet.value = WalletUiState(address, loading, facts ?: FactsState.Idle)
    }

    fun debugStamp(id: String, state: StampState) {
        _stamps.update { it + (id to state) }
    }

    companion object {
        /** The cluster a wallet stamp goes to. Round 1 proved connect and sign on devnet; see the report. */
        const val CHAIN = "solana:devnet"
        const val SHOW_AFTER_MS = 300L
        const val MIN_SHOWN_MS = 200L
        private const val KEY_NOTIFIED = "notified"
    }
}
