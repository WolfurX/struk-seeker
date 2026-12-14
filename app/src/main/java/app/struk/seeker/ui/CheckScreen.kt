@file:OptIn(ExperimentalMaterial3Api::class)

package app.struk.seeker.ui

import android.content.ClipboardManager
import android.text.format.DateUtils
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.struk.seeker.CheckForm
import app.struk.seeker.R
import app.struk.seeker.WalletUiState
import app.struk.seeker.data.Format
import app.struk.seeker.data.Refusal
import app.struk.seeker.data.StrukApi
import app.struk.seeker.data.Summary
import app.struk.seeker.ui.theme.SlipType
import app.struk.seeker.ui.theme.SurfaceShape
import app.struk.seeker.ui.theme.strukColors

private const val MAX_CHARS = 6_000
private const val COUNT_FROM = 5_000

@Composable
fun CheckScreen(
    form: CheckForm,
    busy: Boolean,
    refusal: Refusal?,
    receipts: List<Summary>,
    wallet: WalletUiState,
    onText: (String) -> Unit,
    onShared: (String) -> Unit,
    onCheck: () -> Unit,
    onOpen: (String) -> Unit,
    onWallet: () -> Unit,
    rowModifier: @Composable (String) -> Modifier = { Modifier },
) {
    val c = strukColors
    Scaffold(
        containerColor = c.ground,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name), style = SlipType.wordmark, modifier = Modifier.padding(start = 4.dp)) },
                actions = { WalletAction(wallet, onWallet) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ground, scrolledContainerColor = c.ground, titleContentColor = c.ink),
            )
        },
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner).consumeWindowInsets(inner),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            item("form") {
                CheckFormFields(form, busy, refusal, onText, onShared, onCheck, Modifier.widthIn(max = 560.dp))
            }
            item("title") {
                Text(
                    stringResource(R.string.receipts_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = c.ink,
                    modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 36.dp, bottom = 12.dp).semantics { heading() },
                )
            }
            if (receipts.isEmpty()) {
                item("empty") {
                    Text(
                        stringResource(R.string.receipts_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.muted,
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                    )
                }
                item("example") {
                    Row(Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 4.dp)) {
                        // Offset by the button's own padding so its label lines up with the text above.
                        LinkButton(stringResource(R.string.receipts_example), { onOpen(StrukApi.EXAMPLE_ID) }, Modifier.offset(x = (-12).dp))
                    }
                }
            }
            items(receipts, key = { it.id }) { receipt ->
                ReceiptRow(receipt, { onOpen(receipt.id) }, Modifier.widthIn(max = 560.dp).padding(bottom = 8.dp).then(rowModifier(receipt.id)))
            }
            if (receipts.isNotEmpty()) {
                item("attribution") {
                    Text(
                        stringResource(R.string.attribution),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.muted,
                        modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        }
    }
}

/** The wallet action: an icon while disconnected, the address itself once connected. */
@Composable
private fun WalletAction(wallet: WalletUiState, onWallet: () -> Unit) {
    val c = strukColors
    val label = stringResource(R.string.action_wallet)
    if (wallet.address == null) {
        IconButton(onClick = onWallet) { Icon(StrukIcons.Wallet, label, tint = c.ink) }
    } else {
        TextButton(onClick = onWallet, shape = SurfaceShape, modifier = Modifier.heightIn(min = 48.dp).padding(end = 4.dp).semantics { contentDescription = label }) {
            Icon(StrukIcons.Wallet, null, Modifier.size(18.dp), tint = c.ink)
            Text(Format.middle(wallet.address), style = SlipType.body, color = c.ink, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

@Composable
private fun CheckFormFields(
    form: CheckForm,
    busy: Boolean,
    refusal: Refusal?,
    onText: (String) -> Unit,
    onShared: (String) -> Unit,
    onCheck: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = strukColors
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val boxFocus = remember { FocusRequester() }

    // The box keeps its own editing state (cursor, composition); the view model keeps the text.
    var box by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue(form.text)) }
    LaunchedEffect(form.text) { if (form.text != box.text) box = TextFieldValue(form.text, TextRange(form.text.length)) }
    LaunchedEffect(form.focus) { if (form.focus > 0) boxFocus.requestFocus() }

    val chars = box.text.trim().let { it.codePointCount(0, it.length) }
    val tooLong = chars > MAX_CHARS
    val canCheck = !busy && !tooLong && box.text.isNotBlank()
    val submit = {
        if (canCheck) {
            focusManager.clearFocus()
            onCheck()
        }
    }

    Column(modifier.fillMaxWidth()) {
        Text(stringResource(R.string.check_headline), style = MaterialTheme.typography.headlineSmall, color = c.ink, modifier = Modifier.semantics { heading() })
        Text(stringResource(R.string.check_lede), style = MaterialTheme.typography.bodyLarge, color = c.muted, modifier = Modifier.padding(top = 8.dp, bottom = 20.dp))
        OutlinedTextField(
            value = box,
            onValueChange = {
                box = it
                onText(it.text)
            },
            modifier = Modifier.fillMaxWidth().focusRequester(boxFocus),
            label = { Text(stringResource(R.string.check_pitch_label)) },
            placeholder = { Text(stringResource(R.string.check_pitch_placeholder), style = SlipType.field) },
            trailingIcon = if (box.text.isEmpty()) null else {
                { ClearIcon(stringResource(R.string.check_clear_pitch)) { onText("") } }
            },
            supportingText = {
                Text(
                    when {
                        tooLong -> stringResource(R.string.check_too_long, Format.grouped(chars.toLong()))
                        chars > COUNT_FROM -> stringResource(R.string.check_count, Format.grouped(chars.toLong()))
                        else -> stringResource(R.string.check_link_support)
                    },
                )
            },
            isError = tooLong,
            textStyle = SlipType.field,
            minLines = 4,
            maxLines = 10,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
            shape = SurfaceShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = c.paper,
                unfocusedContainerColor = c.paper,
                errorContainerColor = c.paper,
                focusedBorderColor = c.accent,
                unfocusedBorderColor = c.outline,
                errorBorderColor = c.bad,
                focusedLabelColor = c.accent,
                unfocusedLabelColor = c.muted,
                errorLabelColor = c.bad,
                cursorColor = c.accent,
                focusedTextColor = c.ink,
                unfocusedTextColor = c.ink,
                focusedPlaceholderColor = c.muted,
                unfocusedPlaceholderColor = c.muted,
                focusedSupportingTextColor = c.muted,
                unfocusedSupportingTextColor = c.muted,
                errorSupportingTextColor = c.bad,
                focusedTrailingIconColor = c.muted,
                unfocusedTrailingIconColor = c.muted,
            ),
        )
        if (box.text.isEmpty() && clipboardHasText().value) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                LinkButton(
                    stringResource(R.string.check_paste),
                    onClick = {
                        // The platform paste: Android shows its own notice that struk read the clipboard.
                        val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                        clip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.takeIf { it.isNotBlank() }?.let(onShared)
                    },
                    icon = StrukIcons.Paste,
                )
            }
        }
        if (refusal != null) {
            Text(
                refusalText(refusal),
                style = MaterialTheme.typography.bodyMedium,
                color = c.bad,
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(16.dp))
        InkButton(stringResource(R.string.check_button), submit, Modifier.fillMaxWidth(), enabled = canCheck)
    }
}

@Composable
private fun ClearIcon(description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick) { Icon(StrukIcons.Clear, description, Modifier.size(20.dp)) }
}

/** Whether the clipboard holds text, from its description only: the content is read on "Paste text", never before. */
@Composable
private fun clipboardHasText(): State<Boolean> {
    val context = LocalContext.current
    val clipboard = remember { context.getSystemService(ClipboardManager::class.java) }
    val has = remember { mutableStateOf(false) }
    val read = { has.value = clipboard.hasPrimaryClip() && clipboard.primaryClipDescription?.hasMimeType("text/*") == true }
    // Android only tells a focused window about the clipboard, so ask again when focus comes back.
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (focused) read() }
    LifecycleResumeEffect(clipboard) {
        val listener = ClipboardManager.OnPrimaryClipChangedListener { read() }
        clipboard.addPrimaryClipChangedListener(listener)
        onPauseOrDispose { clipboard.removePrimaryClipChangedListener(listener) }
    }
    return has
}

@Composable
fun refusalText(refusal: Refusal): String = when (refusal) {
    is Refusal.RateCaller -> stringResource(R.string.err_rate_caller, refusal.minutes)
    Refusal.DailyCap -> stringResource(R.string.err_daily)
    Refusal.NoToken -> stringResource(R.string.err_no_token)
    Refusal.TooLong -> stringResource(R.string.err_too_long)
    Refusal.NoText -> stringResource(R.string.err_no_text)
    Refusal.OnlyTelegram -> stringResource(R.string.err_only_telegram)
    Refusal.TelegramMissing -> stringResource(R.string.err_telegram_missing)
    Refusal.TelegramEdited -> stringResource(R.string.err_telegram_edited)
    is Refusal.Server -> stringResource(R.string.err_server, refusal.status)
    Refusal.Offline -> stringResource(R.string.err_offline)
    Refusal.Timeout -> stringResource(R.string.err_timeout)
    Refusal.ReceiptMissing -> stringResource(R.string.err_receipt_missing)
    Refusal.ReceiptOffline -> stringResource(R.string.err_receipt_offline)
    is Refusal.Other -> stringResource(R.string.err_other, refusal.reason)
}

/** One past check: a small slip with the token, the worst verdict still standing, and how long ago. */
@Composable
private fun ReceiptRow(receipt: Summary, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = strukColors
    val ago = DateUtils.getRelativeTimeSpanString(receipt.checkedAtMs, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE).toString()
    val verdict = receipt.worst?.let { verdictText(it) } ?: stringResource(R.string.receipts_no_figure)
    val description = stringResource(R.string.receipts_row_description, receipt.symbol, verdict, ago)
    Row(
        modifier
            .fillMaxWidth()
            .clip(SurfaceShape)
            .background(c.paper)
            .border(1.dp, c.line, SurfaceShape)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(receipt.symbol, style = SlipType.strong.copy(fontSize = SlipType.field.fontSize), color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (receipt.name.isNotEmpty() && !receipt.name.equals(receipt.symbol.removePrefix("$"), ignoreCase = true)) Text(receipt.name, style = MaterialTheme.typography.bodySmall, color = c.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (receipt.worst != null) {
            Stamp(verdict, verdictColor(receipt.worst, c))
        } else {
            Text(verdict, style = SlipType.note, color = c.muted)
        }
        Box(Modifier.widthIn(min = 72.dp), contentAlignment = Alignment.CenterEnd) {
            Text(ago, style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"), color = c.muted, maxLines = 1)
        }
    }
}
