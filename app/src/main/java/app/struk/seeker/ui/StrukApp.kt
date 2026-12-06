@file:OptIn(ExperimentalSharedTransitionApi::class)

package app.struk.seeker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.struk.seeker.CheckPhase
import app.struk.seeker.MainViewModel
import app.struk.seeker.R
import app.struk.seeker.ReceiptLoad
import app.struk.seeker.StampState
import app.struk.seeker.data.Entry
import app.struk.seeker.ui.theme.SurfaceShape
import app.struk.seeker.ui.theme.strukColors
import kotlinx.coroutines.delay

private const val CHECK = "check"
private const val PRINT = "print"
private const val WALLET = "wallet"
private const val RECEIPT = "receipt/{id}"

private fun NavBackStackEntry.isReceipt() = destination.route == RECEIPT
private fun NavBackStackEntry.isCheck() = destination.route == CHECK

/**
 * The app's four places. Only one pair moves: a row of "Your receipts" and its receipt share
 * bounds, with the rest of both screens fading on the motion scheme's default. Every other change
 * of place is a cut.
 */
@Composable
fun StrukApp(vm: MainViewModel, onConnect: () -> Unit, onStamp: (String) -> Unit) {
    val nav = rememberNavController()
    val form by vm.form.collectAsStateWithLifecycle()
    val phase by vm.phase.collectAsStateWithLifecycle()
    val refusal by vm.refusal.collectAsStateWithLifecycle()
    val receipts by vm.receipts.collectAsStateWithLifecycle()
    val wallet by vm.wallet.collectAsStateWithLifecycle()
    val stamps by vm.stamps.collectAsStateWithLifecycle()
    val notified by vm.notified.collectAsStateWithLifecycle()
    val route by vm.route.collectAsStateWithLifecycle()
    val debug by vm.debug.collectAsStateWithLifecycle()

    // Places the activity was asked for: an App Link, shared text, the shortcut.
    LaunchedEffect(route) {
        val to = route ?: return@LaunchedEffect
        if (to == CHECK) nav.popBackStack(CHECK, inclusive = false) else nav.navigate(to) {
            popUpTo(CHECK)
            launchSingleTop = true
        }
        vm.routeTaken()
    }
    // The printing strip shows only for a wait worth showing, and leaves when the check ends without a receipt.
    LaunchedEffect(phase) {
        val onPrint = nav.currentDestination?.route == PRINT
        when (phase) {
            CheckPhase.Running -> if (!onPrint) {
                delay(MainViewModel.SHOW_AFTER_MS)
                nav.navigate(PRINT) { launchSingleTop = true }
            }
            is CheckPhase.Arrived -> if (!onPrint) nav.navigate(PRINT) { launchSingleTop = true }
            CheckPhase.Idle -> if (onPrint) nav.popBackStack(CHECK, inclusive = false)
        }
    }

    // The one animated pair of screens cuts like the rest when motion is reduced.
    val reduce = LocalReduceMotion.current
    val effects: FiniteAnimationSpec<Float> = if (reduce) snap() else MaterialTheme.motionScheme.defaultEffectsSpec()
    val spatial: FiniteAnimationSpec<androidx.compose.ui.geometry.Rect> = if (reduce) snap() else MaterialTheme.motionScheme.defaultSpatialSpec()
    SharedTransitionLayout {
        NavHost(
            navController = nav,
            startDestination = CHECK,
            enterTransition = { EnterTransition.None },
            exitTransition = { ExitTransition.None },
            popEnterTransition = { EnterTransition.None },
            popExitTransition = { ExitTransition.None },
        ) {
            composable(
                CHECK,
                exitTransition = { if (targetState.isReceipt()) fadeOut(effects) else ExitTransition.None },
                popEnterTransition = { if (initialState.isReceipt()) fadeIn(effects) else EnterTransition.None },
            ) {
                CheckScreen(
                    form = form,
                    busy = phase != CheckPhase.Idle,
                    refusal = refusal,
                    receipts = receipts,
                    wallet = wallet,
                    onText = vm::setText,
                    onShared = vm::share,
                    onCheck = vm::check,
                    onOpen = { id -> nav.navigate("receipt/$id") { launchSingleTop = true } },
                    onWallet = { nav.navigate(WALLET) { launchSingleTop = true } },
                    rowModifier = { id ->
                        // No shared element at all when motion is reduced: even a snapped one
                        // draws its first frame at the row's place.
                        if (reduce) Modifier else Modifier.sharedBounds(
                            rememberSharedContentState("receipt-$id"),
                            animatedVisibilityScope = this@composable,
                            enter = fadeIn(effects),
                            exit = fadeOut(effects),
                            boundsTransform = { _, _ -> spatial },
                            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                            clipInOverlayDuringTransition = OverlayClip(SurfaceShape),
                        )
                    },
                )
            }

            composable(PRINT) {
                // The receipt stays on screen while the destination leaves, whatever the phase does meanwhile.
                var arrived by remember { mutableStateOf<Entry?>(null) }
                (phase as? CheckPhase.Arrived)?.let { arrived = it.entry }
                val strip = remember { StripLength() }
                val leave = {
                    if (phase == CheckPhase.Running) vm.cancelCheck() else vm.leaveArrival()
                    nav.popBackStack(CHECK, inclusive = false)
                    Unit
                }
                BackHandler(onBack = leave)
                val entry = arrived
                val sheet = rememberSaveable { mutableStateOf(debug.sheet) }
                SlotFrame(
                    stringResource(if (entry == null) R.string.checking_title else R.string.receipt_title),
                    leave,
                    bottomBar = { if (entry != null) ResultBar(entry, stamps[entry.id] ?: StampState.None, onStamp = { sheet.value = true }) },
                ) { bottomInset ->
                    if (entry == null) {
                        if (phase == CheckPhase.Running) {
                            PrintingWait(stringResource(R.string.checking_status), stringResource(R.string.checking_support), bottomInset, strip, onCancel = leave)
                        }
                    } else {
                        ReceiptView(
                            entry = entry,
                            bottomInset = bottomInset,
                            wallet = wallet,
                            stamp = stamps[entry.id] ?: StampState.None,
                            notified = entry.id in notified,
                            // A result that has just printed is his own check.
                            own = debug.own ?: true,
                            sheet = sheet,
                            onStamp = { onStamp(entry.id) },
                            onStampSettled = { vm.stampSettled(entry.id) },
                            onStampFailureSeen = { vm.stampFailureSeen(entry.id) },
                            onConnect = onConnect,
                            onFollowUps = { vm.scheduleFollowUps(entry.id) },
                            onCancelFollowUps = { vm.cancelFollowUps(entry.id) },
                            arrival = remember(entry.id) { Arrival(strip.px, debug.arrivalProgress) },
                            proofOpenAtStart = debug.proof,
                            scrollAtStart = debug.scrollDp.dp,
                        )
                    }
                }
            }

            composable(
                RECEIPT,
                enterTransition = { if (initialState.isCheck()) fadeIn(effects) else EnterTransition.None },
                popExitTransition = { if (targetState.isCheck()) fadeOut(effects) else ExitTransition.None },
            ) { backStack ->
                val id = backStack.arguments?.getString("id").orEmpty()
                var attempt by remember { mutableStateOf(0) }
                var load by remember(id) { mutableStateOf(vm.peek(id)?.let { ReceiptLoad.Ready(it) } ?: ReceiptLoad.Loading) }
                // A fetch worth showing gets the strip; a quick one never flashes it.
                var slow by remember(id) { mutableStateOf(false) }
                LaunchedEffect(id, attempt) {
                    if (load is ReceiptLoad.Failed) load = ReceiptLoad.Loading
                    vm.load(id) { load = it }
                }
                LaunchedEffect(id, attempt) {
                    slow = false
                    delay(MainViewModel.SHOW_AFTER_MS)
                    slow = true
                }
                val strip = remember { StripLength() }
                val chrome = Modifier
                    .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                    .animateEnterExit(fadeIn(effects), fadeOut(effects))
                val sheet = rememberSaveable { mutableStateOf(debug.sheet) }
                SlotFrame(
                    stringResource(R.string.receipt_title),
                    { nav.popBackStack() },
                    chrome,
                    // Every result keeps the bar, his own check or one opened from a link.
                    bottomBar = { (load as? ReceiptLoad.Ready)?.let { ResultBar(it.entry, stamps[id] ?: StampState.None, onStamp = { sheet.value = true }, modifier = chrome) } },
                ) { bottomInset ->
                    when (val state = load) {
                        ReceiptLoad.Loading -> if (slow) PrintingWait(stringResource(R.string.fetching_status), null, bottomInset, strip, onCancel = null)
                        is ReceiptLoad.Failed -> Column(
                            Modifier.fillMaxSize().padding(start = 24.dp, end = 24.dp, top = 48.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(refusalText(state.refusal), style = MaterialTheme.typography.bodyLarge, color = strukColors.ink, textAlign = TextAlign.Center)
                            LinkButton(stringResource(R.string.action_retry), { attempt++ }, Modifier.padding(top = 8.dp))
                        }
                        is ReceiptLoad.Ready -> ReceiptView(
                            entry = state.entry,
                            bottomInset = bottomInset,
                            wallet = wallet,
                            stamp = stamps[id] ?: StampState.None,
                            notified = id in notified,
                            own = debug.own ?: receipts.any { it.id == id },
                            sheet = sheet,
                            onStamp = { onStamp(id) },
                            onStampSettled = { vm.stampSettled(id) },
                            onStampFailureSeen = { vm.stampFailureSeen(id) },
                            onConnect = onConnect,
                            onFollowUps = { vm.scheduleFollowUps(id) },
                            onCancelFollowUps = { vm.cancelFollowUps(id) },
                            paperModifier = if (reduce) Modifier else Modifier.sharedBounds(
                                rememberSharedContentState("receipt-$id"),
                                animatedVisibilityScope = this@composable,
                                enter = fadeIn(effects),
                                exit = fadeOut(effects),
                                boundsTransform = { _, _ -> spatial },
                                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
                            ),
                            proofOpenAtStart = debug.proof,
                            scrollAtStart = debug.scrollDp.dp,
                        )
                    }
                }
            }

            composable(WALLET) {
                WalletScreen(
                    wallet = wallet,
                    onBack = { nav.popBackStack() },
                    onConnect = onConnect,
                    onDisconnect = { vm.disconnect() },
                    onRead = { force -> vm.readFacts(force) },
                )
            }
        }
    }
}
