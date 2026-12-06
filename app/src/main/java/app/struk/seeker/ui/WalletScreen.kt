@file:OptIn(ExperimentalMaterial3Api::class)

package app.struk.seeker.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.struk.seeker.FactsState
import app.struk.seeker.R
import app.struk.seeker.WalletUiState
import app.struk.seeker.data.Format
import app.struk.seeker.ui.theme.SlipType
import app.struk.seeker.ui.theme.SurfaceShape
import app.struk.seeker.ui.theme.strukColors
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import java.math.BigDecimal
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * The wallet: Solana Mobile's connect button while disconnected; once connected the address and two
 * Seeker facts read from mainnet. Connect failures are shown by SeekerConnectDialogs at the root.
 */
@Composable
fun WalletScreen(
    wallet: WalletUiState,
    onBack: () -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onRead: (force: Boolean) -> Unit,
) {
    val c = strukColors
    LaunchedEffect(wallet.address) { if (wallet.address != null) onRead(false) }
    Scaffold(
        containerColor = c.ground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wallet_title), style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(StrukIcons.Back, stringResource(R.string.action_back), tint = c.ink) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ground, scrolledContainerColor = c.ground, titleContentColor = c.ink),
            )
        },
    ) { inner ->
        Box(Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner).verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp)) {
                if (wallet.address == null) {
                    Text(stringResource(R.string.wallet_disconnected), style = MaterialTheme.typography.bodyLarge, color = c.ink)
                    Spacer(Modifier.height(20.dp))
                    SeekerConnectButton(onClick = onConnect, enabled = !wallet.isLoading)
                } else {
                    Connected(wallet, wallet.address, onDisconnect, onRead)
                }
            }
        }
    }
}

@Composable
private fun Connected(wallet: WalletUiState, address: String, onDisconnect: () -> Unit, onRead: (Boolean) -> Unit) {
    val c = strukColors
    val facts = wallet.facts
    Column(Modifier.fillMaxWidth().clip(SurfaceShape).background(c.paper).border(1.dp, c.line, SurfaceShape)) {
        FactRow(stringResource(R.string.wallet_address)) {
            CopyValue(address, stringResource(R.string.copy_label_wallet), style = SlipType.field)
        }
        Hairline(Modifier.padding(horizontal = 16.dp))
        FactRow(stringResource(R.string.wallet_sgt)) {
            when (facts) {
                is FactsState.Read -> Fact(stringResource(if (facts.facts.sgtHeld) R.string.wallet_sgt_held else R.string.wallet_sgt_none))
                FactsState.Reading -> Fact(stringResource(R.string.wallet_reading), muted = true)
                else -> Fact(stringResource(R.string.wallet_unread), muted = true)
            }
        }
        Hairline(Modifier.padding(horizontal = 16.dp))
        FactRow(stringResource(R.string.wallet_skr)) {
            when (facts) {
                is FactsState.Read -> Fact(stringResource(R.string.wallet_skr_amount, amount(facts.facts.skr)))
                FactsState.Reading -> Fact(stringResource(R.string.wallet_reading), muted = true)
                else -> Fact(stringResource(R.string.wallet_unread), muted = true)
            }
        }
    }
    when (facts) {
        is FactsState.Read -> Text(
            stringResource(R.string.wallet_read_at, Format.grouped(facts.facts.slot)),
            style = MaterialTheme.typography.bodySmall,
            color = c.muted,
            modifier = Modifier.padding(start = 16.dp, top = 8.dp),
        )
        FactsState.Failed -> {
            Text(stringResource(R.string.wallet_read_failed), style = MaterialTheme.typography.bodyMedium, color = c.bad, modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp))
            LinkButton(stringResource(R.string.wallet_read_again), { onRead(true) }, Modifier.padding(start = 4.dp))
        }
        else -> Unit
    }
    Spacer(Modifier.height(24.dp))
    QuietButton(stringResource(R.string.wallet_disconnect), onDisconnect, Modifier.fillMaxWidth(), enabled = !wallet.isLoading)
}

@Composable
private fun FactRow(label: String, value: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = strukColors.ink)
        Spacer(Modifier.width(16.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) { value() }
    }
}

@Composable
private fun Fact(text: String, muted: Boolean = false) {
    Text(text, style = SlipType.field, color = if (muted) strukColors.muted else strukColors.ink, textAlign = TextAlign.End)
}

/** A token balance in full: grouped, every decimal the chain holds, no trailing zeros. */
private fun amount(v: BigDecimal): String = DecimalFormat("#,##0.#########", DecimalFormatSymbols(Locale.US)).format(v)
