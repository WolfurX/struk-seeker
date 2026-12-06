@file:OptIn(ExperimentalMaterial3Api::class)

package app.struk.seeker.ui

import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.MutableState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import app.struk.seeker.StampFailure
import app.struk.seeker.data.MemoStamp
import app.struk.seeker.ui.theme.SurfaceShape
import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.EaseOutCubic
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import app.struk.seeker.MainActivity
import app.struk.seeker.MainViewModel
import app.struk.seeker.R
import app.struk.seeker.StampState
import app.struk.seeker.WalletUiState
import app.struk.seeker.data.Entry
import app.struk.seeker.data.FOLLOW_AFTER_S
import app.struk.seeker.data.Format
import app.struk.seeker.data.StrukApi
import app.struk.seeker.data.symbolShown
import app.struk.seeker.ui.theme.SlipType
import app.struk.seeker.ui.theme.SurfaceRadius
import app.struk.seeker.ui.theme.strukColors
import com.solanamobile.seekerconnect.compose.SeekerConnectButton
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.min

/**
 * The frame the print and receipt screens share: a top bar, and under it the printer slot the paper
 * hangs from. Content scrolls up into the slot. [chrome] lets the bar and slot stay above a shared
 * transition's overlay.
 */
@Composable
fun SlotFrame(
    title: String,
    onBack: () -> Unit,
    chrome: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable BoxScope.(bottomInset: Dp) -> Unit,
) {
    val c = strukColors
    Scaffold(
        containerColor = c.ground,
        contentWindowInsets = WindowInsets.safeDrawing,
        bottomBar = bottomBar,
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleMedium) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(StrukIcons.Back, stringResource(R.string.action_back), tint = c.ink) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = c.ground, scrolledContainerColor = c.ground, titleContentColor = c.ink),
                modifier = chrome,
            )
        },
    ) { inner ->
        val direction = LocalLayoutDirection.current
        val sides = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal).asPaddingValues()
        Box(
            Modifier
                .fillMaxSize()
                // Nothing sits under the action bar or the navigation bar: the paper stops at their top edge.
                .padding(top = inner.calculateTopPadding(), bottom = inner.calculateBottomPadding())
                .padding(start = sides.calculateLeftPadding(direction), end = sides.calculateRightPadding(direction))
                .consumeWindowInsets(inner)
                .clipToBounds(),
        ) {
            content(0.dp)
            Slot(chrome)
        }
    }
}

/** Shared by the strip and the slip: paper as wide as the slip, centred. */
private fun Modifier.paperWidth() = padding(horizontal = PaperMargin).widthIn(max = PaperMaxWidth).fillMaxWidth()

/** How much paper the printing strip has let out, handed to the receipt so it starts where the strip stopped. */
class StripLength {
    var px: Float = 0f
}

/**
 * The wait: paper feeding slowly out of the slot with faint lines where print will go, and one
 * honest status line. With animations removed the strip stands still.
 */
@Composable
fun BoxScope.PrintingWait(status: String, support: String?, bottomInset: Dp, strip: StripLength, onCancel: (() -> Unit)?) {
    val c = strukColors
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    val startPx = with(density) { 72.dp.toPx() }
    val stillPx = with(density) { 168.dp.toPx() }
    val speedPx = with(density) { 10.dp.toPx() }
    var length by remember { mutableFloatStateOf(if (reduce) stillPx else startPx) }
    LaunchedEffect(reduce) {
        if (reduce) {
            length = stillPx
            strip.px = length
            return@LaunchedEffect
        }
        val t0 = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                length = startPx + speedPx * (now - t0) / 1e9f
                strip.px = length
            }
        }
    }
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(Modifier.padding(top = SlotBand / 2).paperWidth().weight(1f).clipToBounds()) {
            val depth = ToothDepth.toPx()
            val path = paperPath(Size(size.width, length), ToothWidth.toPx(), depth)
            drawPath(path, c.paper)
            drawPath(path, c.line, style = Stroke(1.dp.toPx()))
            // Lines ride the paper: fixed from its leading edge, so each one comes out of the slot and travels down.
            val pitch = 18.dp.toPx()
            val bar = 6.dp.toPx()
            val margin = 16.dp.toPx()
            var k = 0
            while (true) {
                val y = length - depth - 18.dp.toPx() - k * pitch
                if (y < -bar) break
                val w = PlaceholderLines[k % PlaceholderLines.size]
                if (w > 0f) drawRoundRect(c.line, Offset(margin, y), Size((size.width - 2 * margin) * w, bar), CornerRadius(bar / 2))
                k++
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = bottomInset + 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(status, style = MaterialTheme.typography.titleMedium, color = c.ink, textAlign = TextAlign.Center, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
            if (support != null) Text(support, style = MaterialTheme.typography.bodyMedium, color = c.muted, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            if (onCancel != null) LinkButton(stringResource(R.string.checking_cancel), onCancel, Modifier.padding(top = 8.dp)) else Spacer(Modifier.height(8.dp))
        }
    }
}

/** Widths of the strip's placeholder lines, as fractions of the slip; 0 leaves a gap between blocks. */
private val PlaceholderLines = floatArrayOf(0.42f, 0.78f, 0.6f, 0f, 0.86f, 0.5f, 0.7f, 0f, 0.34f, 0.92f, 0.56f, 0f)

/** How a receipt arrives from a check. `fromPx` is the paper already out of the slot. */
class Arrival(val fromPx: Float, val pinned: Float? = null)

/**
 * The receipt on its paper, scrolling into the slot, with its actions at the foot where a slip is signed.
 *
 * With [arrival] the paper comes out of the slot (translate and reveal, 280 ms ease-out) and each
 * verdict stamp lands (1.12 to 1 with fade, 160 ms, staggered, one tick for the first). Without it,
 * and whenever animations are removed, everything is simply in place.
 */
@Composable
fun ReceiptView(
    entry: Entry,
    bottomInset: Dp,
    wallet: WalletUiState,
    stamp: StampState,
    notified: Boolean,
    /** He checked this post himself: only then are follow-up notices offered. */
    own: Boolean,
    /** The stamp sheet, opened by the action bar. Its button is the only thing that sends. */
    sheet: MutableState<Boolean>,
    onStamp: () -> Unit,
    onStampSettled: () -> Unit,
    onStampFailureSeen: () -> Unit,
    onConnect: () -> Unit,
    onFollowUps: () -> Unit,
    onCancelFollowUps: () -> Unit,
    arrival: Arrival? = null,
    paperModifier: Modifier = Modifier,
    proofOpenAtStart: Boolean = false,
    scrollAtStart: Dp = 0.dp,
) {
    val c = strukColors
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val reduce = LocalReduceMotion.current
    val density = LocalDensity.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Arrival and verdict stamps, once.
    var landed by rememberSaveable(entry.id) { mutableStateOf(arrival == null) }
    val rise = remember(entry.id) { Animatable(if (landed) 1f else 0f) }
    val stamps = remember(entry.id) { List(entry.receipt.findings.size) { Animatable(if (landed) 1f else 0f) } }
    var paperHeight by remember { mutableIntStateOf(0) }
    LaunchedEffect(entry.id, paperHeight > 0) {
        if (landed || paperHeight == 0 || arrival == null) return@LaunchedEffect
        when {
            reduce -> {
                rise.snapTo(1f)
                stamps.forEach { it.snapTo(1f) }
            }
            arrival.pinned != null -> {
                rise.snapTo(arrival.pinned)
                stamps.forEach { it.snapTo(arrival.pinned) }
                return@LaunchedEffect
            }
            else -> {
                launch { rise.animateTo(1f, tween(ARRIVAL_MS, easing = EaseOutCubic)) }
                val gap = if (stamps.size > 1) min(STAMP_GAP_MS, (STAMPS_WITHIN_MS - STAMP_MS) / (stamps.size - 1)) else 0
                stamps.forEachIndexed { i, a ->
                    launch {
                        delay(STAMPS_START_MS + i * gap.toLong())
                        if (i == 0) haptics.tick()
                        a.animateTo(1f, tween(STAMP_MS, easing = EaseOut))
                    }
                }
                delay(STAMPS_START_MS + STAMPS_WITHIN_MS.toLong())
            }
        }
        landed = true
    }

    // The user's own stamp.
    val stamped = stamp as? StampState.Stamped
    val press = remember(stamped != null) { Animatable(if (stamped?.fresh == true && !reduce) 0f else 1f) }
    val written = remember(stamped != null) { Animatable(if (stamped?.fresh == true && !reduce) 0f else 1f) }
    var sheet by sheet
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val pressSpec = remember { MotionScheme.expressive().defaultSpatialSpec<Float>() }
    LaunchedEffect(stamped?.fresh) {
        if (stamped?.fresh != true) return@LaunchedEffect
        if (sheet) {
            sheetState.hide()
            sheet = false
        }
        if (!reduce) {
            haptics.confirm()
            launch { press.animateTo(1f, pressSpec) }
            delay(160)
            written.animateTo(1f, tween(450, easing = LinearEasing))
        } else {
            haptics.confirm()
        }
        onStampSettled()
    }

    // Follow-up notices: the permission is asked here, when the user first asks for one.
    var denied by rememberSaveable { mutableStateOf(false) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) onFollowUps() else denied = true
    }
    val pending = own && entry.receipt.atPostFdv != null && FOLLOW_AFTER_S.any { after -> entry.followups.none { it.afterS == after } }
    val notify = when {
        !pending -> Notify.Hidden
        notified -> Notify.On
        denied -> Notify.Denied
        else -> Notify.Offer
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportPx = constraints.maxHeight - with(density) { (SlotBand / 2).toPx() }
        val line = c.line
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState(with(density) { scrollAtStart.roundToPx() })).padding(top = SlotBand / 2, bottom = bottomInset + 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ReceiptPaper(
                entry = entry,
                modifier = Modifier
                    .paperWidth()
                    .then(paperModifier)
                    .onSizeChanged { paperHeight = it.height }
                    .graphicsLayer {
                        // The paper starts with as much showing as the strip had let out, and feeds out to rest.
                        val rest = min(paperHeight.toFloat(), viewportPx + ToothDepth.toPx())
                        val from = min(arrival?.fromPx ?: 0f, rest)
                        translationY = -(rest - from) * (1f - rise.value)
                        alpha = if (!landed && paperHeight == 0) 0f else 1f
                    }
                    .drawWithContent {
                        val edge = viewportPx + ToothDepth.toPx()
                        if (rise.value < 1f && size.height > edge) {
                            // A slip longer than the screen leads with a perforated edge of its own while it feeds.
                            val path = paperPath(Size(size.width, edge), ToothWidth.toPx(), ToothDepth.toPx())
                            clipPath(path) { this@drawWithContent.drawContent() }
                            drawPath(path, line, style = Stroke(1.dp.toPx()))
                        } else {
                            drawContent()
                        }
                    },
                stampProgress = { i -> stamps.getOrNull(i)?.value ?: 1f },
                userStamp = stamped?.let { UserStamp(it.address, it.signature, press = { press.value }, written = { written.value }) },
                notify = notify,
                onNotify = {
                    val granted = Build.VERSION.SDK_INT < 33 ||
                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                    if (granted) onFollowUps() else permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                },
                onStopNotify = onCancelFollowUps,
                onNotifySettings = {
                    context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
                },
                onOpen = { openLink(context, it) },
                proofOpenAtStart = proofOpenAtStart,
            )
        }
    }

    if (sheet) {
        ModalBottomSheet(
            onDismissRequest = {
                sheet = false
                onStampFailureSeen()
            },
            sheetState = sheetState,
            shape = RoundedCornerShape(topStart = SurfaceRadius, topEnd = SurfaceRadius),
            containerColor = c.paper,
            contentColor = c.ink,
            tonalElevation = 0.dp,
            scrimColor = Color.Black.copy(alpha = 0.45f),
        ) {
            StampSheet(entry, wallet, stamp, onConnect, onStamp)
        }
    }
}

/** Says what stamping does and what it costs. Its button is the only place a stamp is sent from. */
@Composable
private fun StampSheet(entry: Entry, wallet: WalletUiState, stamp: StampState, onConnect: () -> Unit, onStamp: () -> Unit) {
    val c = strukColors
    Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp)) {
        Text(stringResource(R.string.sheet_title), style = MaterialTheme.typography.titleLarge, color = c.ink)
        Text(stringResource(R.string.sheet_body), style = MaterialTheme.typography.bodyMedium, color = c.ink, modifier = Modifier.padding(top = 8.dp, bottom = 16.dp))
        Hairline()
        Spacer(Modifier.height(10.dp))
        SlipRow(stringResource(R.string.sheet_memo), "struk:v1:" + Format.middle(entry.hash))
        SlipRow(stringResource(R.string.sheet_network), stringResource(R.string.cluster_mainnet))
        SlipRow(stringResource(R.string.sheet_fee), stringResource(R.string.sheet_fee_value, MemoStamp.FEE_SOL))
        if (wallet.address != null) SlipRow(stringResource(R.string.sheet_wallet), Format.middle(wallet.address))
        Spacer(Modifier.height(10.dp))
        Hairline()
        val failure = (stamp as? StampState.Failed)?.why
        val message = when {
            stamp == StampState.Confirming -> stringResource(R.string.stamp_looking)
            failure != null -> stringResource(
                when (failure) {
                    StampFailure.Declined -> R.string.stamp_failed_declined
                    StampFailure.NoWallet -> R.string.stamp_failed_no_wallet
                    StampFailure.Unreachable -> R.string.stamp_failed_unreachable
                    StampFailure.Rejected -> R.string.stamp_failed_rejected
                    StampFailure.Expired -> R.string.stamp_failed_expired
                },
            )
            else -> null
        }
        if (message != null) {
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = if (failure != null) c.bad else c.muted,
                modifier = Modifier.padding(top = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Spacer(Modifier.height(20.dp))
        if (wallet.address == null) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                SeekerConnectButton(onClick = onConnect, enabled = !wallet.isLoading)
            }
        } else {
            InkButton(
                stringResource(
                    when (stamp) {
                        StampState.Wallet -> R.string.action_stamp_waiting
                        StampState.Confirming -> R.string.action_stamp_confirming
                        is StampState.Failed -> R.string.action_retry
                        else -> R.string.action_stamp
                    },
                ),
                onStamp,
                Modifier.fillMaxWidth(),
                enabled = stamp == StampState.None || stamp is StampState.Failed,
                accent = true,
            )
        }
    }
}

private val BarButton = 52.dp

/**
 * The result's actions, pinned above the navigation bar: the stamp as the one primary, share and
 * open on web as icon buttons beside it. One row in every orientation, and the same height in
 * every state. The primary only opens the sheet; once stamped it opens the transaction instead.
 */
@Composable
fun ResultBar(entry: Entry, stamp: StampState, onStamp: () -> Unit, modifier: Modifier = Modifier) {
    val c = strukColors
    val context = LocalContext.current
    Column(
        modifier
            .fillMaxWidth()
            .background(c.ground)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Hairline()
        Row(Modifier.paperWidth().padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            val primary = Modifier.weight(1f).height(BarButton)
            if (stamp is StampState.Stamped) {
                QuietButton(
                    stringResource(R.string.action_stamp_view),
                    { stamp.signature?.let { openLink(context, explorerUrl(it)) } },
                    primary,
                    enabled = stamp.signature != null,
                )
            } else {
                InkButton(
                    stringResource(
                        when (stamp) {
                            StampState.Wallet -> R.string.action_stamp_waiting
                            StampState.Confirming -> R.string.action_stamp_confirming
                            else -> R.string.action_stamp
                        },
                    ),
                    onStamp,
                    primary,
                    accent = true,
                )
            }
            BarIcon(StrukIcons.Share, stringResource(R.string.action_share)) { shareReceipt(context, entry) }
            BarIcon(StrukIcons.External, stringResource(R.string.action_open_web)) { openInBrowser(context, StrukApi.receiptUrl(entry.id)) }
        }
    }
}

@Composable
private fun BarIcon(icon: ImageVector, description: String, onClick: () -> Unit) {
    val c = strukColors
    Box(
        Modifier
            .size(BarButton)
            .clip(SurfaceShape)
            .border(1.dp, c.outline, SurfaceShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = c.ink)
    }
}

fun explorerUrl(signature: String) = "https://explorer.solana.com/tx/$signature"

const val ARRIVAL_MS = 280
const val STAMP_MS = 160
const val STAMP_GAP_MS = 40
const val STAMPS_WITHIN_MS = 300

/** Stamps start as the paper settles, so they land on paper that has stopped moving. */
const val STAMPS_START_MS = 200L

// Leaving the app

fun openLink(context: Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: ActivityNotFoundException) {
    }
}

/**
 * Opens a struk page in the browser. The receipt link is this app's own App Link, so a plain view
 * intent would come straight back here: the browser is asked for by package, and if the phone has
 * no default browser the chooser is shown without this app in it.
 */
fun openInBrowser(context: Context, url: String) {
    val view = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE)
    val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
    val browser = context.packageManager.resolveActivity(probe, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    try {
        if (browser != null && browser != "android" && browser != context.packageName) {
            context.startActivity(view.setPackage(browser))
        } else {
            val chooser = Intent.createChooser(view, null)
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
            context.startActivity(chooser)
        }
    } catch (_: ActivityNotFoundException) {
    }
}

/** The Android share sheet, with the receipt link as the text and a title for the sheet's preview. */
fun shareReceipt(context: Context, entry: Entry) {
    val title = context.getString(R.string.share_title, entry.symbolShown())
    val send = Intent(Intent.ACTION_SEND)
        .setType("text/plain")
        .putExtra(Intent.EXTRA_TEXT, StrukApi.receiptUrl(entry.id))
        .putExtra(Intent.EXTRA_TITLE, title)
        .putExtra(Intent.EXTRA_SUBJECT, title)
    context.startActivity(Intent.createChooser(send, null))
}
