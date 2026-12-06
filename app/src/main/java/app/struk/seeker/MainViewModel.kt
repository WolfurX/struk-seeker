package app.struk.seeker

import android.app.Application
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewModelScope
import app.struk.seeker.data.Base58
import app.struk.seeker.data.Entry
import app.struk.seeker.data.Landed
import app.struk.seeker.data.MemoStamp
import app.struk.seeker.data.ReceiptStore
import app.struk.seeker.data.Refusal
import app.struk.seeker.data.Refused
import app.struk.seeker.data.SeekerFacts
import app.struk.seeker.data.SeekerRpc
import app.struk.seeker.data.StampRpc
import app.struk.seeker.data.StrukApi
import app.struk.seeker.data.Summary
import app.struk.seeker.data.mayHaveGrown
import app.struk.seeker.data.summary
import app.struk.seeker.notify.FollowUps
import com.solanamobile.seekerconnect.DappIdentity
import com.solanamobile.seekerconnect.SeekerConnect
import com.solanamobile.seekerconnect.SeekerConnectConfig
import com.solanamobile.seekerconnect.SeekerConnectException
import com.solanamobile.seekerconnect.SeekerSignAndSendOptions
import com.solanamobile.seekerconnect.android.MwaSeekerLink
import com.solanamobile.seekerconnect.android.SharedPreferencesAuthorizationCache
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogState
import kotlinx.coroutines.CancellationException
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
import org.json.JSONObject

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
data class DebugOptions(val reduceMotion: Boolean? = null, val arrivalProgress: Float? = null, val sheet: Boolean = false, val proof: Boolean = false, val scrollDp: Int = 0, val own: Boolean? = null)

/** A receipt screen's content: from the phone, from the server, or neither. */
sealed interface ReceiptLoad {
    data object Loading : ReceiptLoad
    data class Ready(val entry: Entry) : ReceiptLoad
    data class Failed(val refusal: Refusal) : ReceiptLoad
}

/** Why a stamp did not happen. Each is certain: nothing landed on Solana. */
enum class StampFailure { Declined, NoWallet, Unreachable, Rejected, Expired }

/** The user's own stamp on a result: a memo transaction from their wallet, see [MainViewModel.stamp]. */
sealed interface StampState {
    data object None : StampState

    /** The wallet is in front, or about to be. */
    data object Wallet : StampState

    /** Handed to the wallet; looking for it on Solana until it is there or can no longer land. */
    data object Confirming : StampState
    data class Failed(val why: StampFailure) : StampState

    /** [signature] is null only for the debug fixture state, which never comes from a wallet. */
    data class Stamped(val address: String, val signature: String?, val slot: Long, val atMs: Long, val fresh: Boolean) : StampState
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

    /** Result ids whose stamp is being looked for. Declared before `init`, which may resume a search. */
    private val settling = mutableSetOf<String>()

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
        viewModelScope.launch {
            // An authorization from the devnet rounds cannot sign for mainnet: drop it, the user connects again.
            val restored = seekerConnect.restore()
            if (restored != null && restored.chain != CHAIN) seekerConnect.disconnect()
        }
        restoreStamps()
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
        settle(id)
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

    /** What is on disk while a stamp is with the wallet or unconfirmed, so a killed process can still resolve it. */
    private data class Pending(val memo: String, val address: String, val lastValidBlockHeight: Long, val signature: String?)

    private sealed interface Look {
        data class There(val landed: Landed) : Look
        data object Rejected : Look
        data object Expired : Look
        data object NotYet : Look
    }

    private fun savePending(id: String, p: Pending) {
        val json = JSONObject().put("memo", p.memo).put("address", p.address).put("lastValid", p.lastValidBlockHeight).put("signature", p.signature ?: JSONObject.NULL)
        prefs.edit().putString(KEY_PENDING + id, json.toString()).commit()
    }

    private fun readPending(id: String): Pending? = prefs.getString(KEY_PENDING + id, null)?.let {
        val json = JSONObject(it)
        Pending(json.getString("memo"), json.getString("address"), json.getLong("lastValid"), json.optString("signature").takeIf { s -> s.isNotEmpty() && !json.isNull("signature") })
    }

    private fun clearPending(id: String) = prefs.edit().remove(KEY_PENDING + id).apply()

    private fun restoreStamps() {
        val stamped = HashMap<String, StampState>()
        for ((key, value) in prefs.all) {
            if (key.startsWith(KEY_STAMP) && value is String) {
                val json = JSONObject(value)
                stamped[key.removePrefix(KEY_STAMP)] = StampState.Stamped(json.getString("address"), json.getString("signature"), json.optLong("slot"), json.optLong("ts"), fresh = false)
            }
        }
        _stamps.update { it + stamped }
        prefs.all.keys.filter { it.startsWith(KEY_PENDING) }.forEach { settle(it.removePrefix(KEY_PENDING)) }
    }

    /**
     * Sends the user's stamp: the memo `struk:v1:<hash>` from their wallet, on mainnet. Only the
     * sheet's button calls this. The wallet signs and sends; struk then looks for the transaction
     * itself and shows the stamp only once Solana has confirmed it.
     */
    fun stamp(host: ComponentActivity, id: String) {
        val entry = peek(id) ?: return
        val account = seekerConnect.authorization.value?.accounts?.firstOrNull() ?: return
        val now = _stamps.value[id]
        if (now is StampState.Wallet || now is StampState.Confirming || now is StampState.Stamped) return
        val memo = MemoStamp.memo(entry.hash)
        _stamps.update { it + (id to StampState.Wallet) }
        host.lifecycleScope.launch {
            // Before anything is built: a stamp that landed late, or from an earlier install, is not paid for twice.
            val (earlier, blockhash) = try {
                withContext(Dispatchers.IO) { StampRpc.findMemo(account.address, memo) to StampRpc.latestBlockhash() }
            } catch (e: CancellationException) {
                _stamps.update { it - id }
                throw e
            } catch (_: Exception) {
                _stamps.update { it + (id to StampState.Failed(StampFailure.Unreachable)) }
                return@launch
            }
            if (earlier != null) {
                landed(id, account.address, earlier)
                return@launch
            }
            val transaction = MemoStamp.unsigned(MemoStamp.message(account.publicKey, Base58.decode(blockhash.hash), memo))
            val pending = Pending(memo, account.address, blockhash.lastValidBlockHeight, null)
            savePending(id, pending)
            try {
                val options = SeekerSignAndSendOptions(blockhash.slot.toInt(), "confirmed", null, null, null)
                val signatures = seekerConnect.signAndSendTransactions(host, listOf(transaction), options)
                signatures.firstOrNull()?.takeIf { it.size == 64 }?.let { savePending(id, pending.copy(signature = Base58.encode(it))) }
            } catch (e: SeekerConnectException) {
                val why = when (e.code) {
                    SeekerConnectException.Code.REQUEST_DECLINED, SeekerConnectException.Code.AUTHORIZATION_DECLINED -> StampFailure.Declined
                    SeekerConnectException.Code.NO_WALLET_FOUND, SeekerConnectException.Code.ASSOCIATION_FAILED -> StampFailure.NoWallet
                    // A closed session, a cancel or a wallet error can come after the wallet has sent: look before saying so.
                    else -> null
                }
                if (why != null) {
                    clearPending(id)
                    _stamps.update { it + (id to StampState.Failed(why)) }
                    return@launch
                }
            } catch (e: CancellationException) {
                // The activity went away with the wallet in front; the marker on disk carries on.
                settle(id)
                throw e
            } catch (_: Exception) {
            }
            settle(id)
        }
    }

    /** Looks for a handed-over stamp until it is confirmed, has failed, or its blockhash can no longer land. */
    private fun settle(id: String) {
        val pending = readPending(id) ?: return
        if (!settling.add(id)) return
        _stamps.update { it + (id to StampState.Confirming) }
        viewModelScope.launch {
            try {
                val giveUpAt = System.currentTimeMillis() + SETTLE_FOR_MS
                while (true) {
                    // An RPC that does not answer says nothing either way.
                    val look = withContext(Dispatchers.IO) { runCatching { look(readPending(id) ?: pending) }.getOrNull() }
                    when (look) {
                        is Look.There -> return@launch landed(id, pending.address, look.landed)
                        Look.Rejected, Look.Expired -> {
                            clearPending(id)
                            _stamps.update { it + (id to StampState.Failed(if (look == Look.Rejected) StampFailure.Rejected else StampFailure.Expired)) }
                            return@launch
                        }
                        else -> Unit
                    }
                    // Still unknown: it stays "confirming", and the marker resumes the search on the next open.
                    if (System.currentTimeMillis() > giveUpAt) return@launch
                    delay(2_500)
                }
            } finally {
                settling.remove(id)
            }
        }
    }

    private fun look(p: Pending): Look {
        fun there(): Look? {
            p.signature?.let { signature -> StampRpc.status(signature)?.let { return if (it.failed) Look.Rejected else Look.There(it) } }
            return StampRpc.findMemo(p.address, p.memo)?.let { Look.There(it) }
        }
        there()?.let { return it }
        // The RPC is a pool of nodes and its signature index can trail its block height, so "too
        // late to land" waits a margin past the last valid block before it is believed.
        if (StampRpc.blockHeight() <= p.lastValidBlockHeight + EXPIRY_MARGIN_BLOCKS) return Look.NotYet
        // Past the last block it could land in: one more look, then it is certain.
        return there() ?: Look.Expired
    }

    private fun landed(id: String, address: String, landed: Landed) {
        val at = System.currentTimeMillis()
        val json = JSONObject().put("signature", landed.signature).put("slot", landed.slot).put("address", address).put("ts", at)
        prefs.edit().putString(KEY_STAMP + id, json.toString()).remove(KEY_PENDING + id).apply()
        _stamps.update { it + (id to StampState.Stamped(address, landed.signature, landed.slot, at, fresh = true)) }
    }

    /** Clears a failure once it has been read, so the sheet offers the stamp again. */
    fun stampFailureSeen(id: String) {
        if (_stamps.value[id] is StampState.Failed) _stamps.update { it - id }
    }

    /** The stamp has landed once; a recomposition or a return to the screen shows it in place. */
    fun stampSettled(id: String) {
        val s = _stamps.value[id] as? StampState.Stamped ?: return
        if (s.fresh) _stamps.update { it + (id to s.copy(fresh = false)) }
    }

    // Follow-ups

    /** One unit of work per follow-up struk has not made yet; the caller has the notification permission. */
    fun scheduleFollowUps(id: String) {
        val entry = peek(id) ?: return
        FollowUps.schedule(getApplication(), entry)
        setNotified(_notified.value + id)
    }

    fun cancelFollowUps(id: String) {
        FollowUps.cancel(getApplication(), id)
        setNotified(_notified.value - id)
    }

    private fun setNotified(next: Set<String>) {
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
        /** The cluster a wallet stamp goes to: mainnet, where struk's own fingerprints are. */
        const val CHAIN = "solana:mainnet"
        private const val KEY_STAMP = "stamp."
        private const val KEY_PENDING = "pending."

        /** How long one search runs. A blockhash lives about a minute, so this covers it with room. */
        private const val SETTLE_FOR_MS = 180_000L
        private const val EXPIRY_MARGIN_BLOCKS = 30L
        const val SHOW_AFTER_MS = 300L
        const val MIN_SHOWN_MS = 200L
        private const val KEY_NOTIFIED = "notified"
    }
}
