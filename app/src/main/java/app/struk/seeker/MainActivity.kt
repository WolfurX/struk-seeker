package app.struk.seeker

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.struk.seeker.data.StrukApi
import app.struk.seeker.ui.LocalReduceMotion
import app.struk.seeker.ui.StrukApp
import app.struk.seeker.ui.theme.StrukTheme
import com.solanamobile.seekerconnect.compose.SeekerConnectDialogs

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private var animationsRemoved by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // With three-button navigation the system lays a scrim behind the buttons; the ground is
        // already plain there and nothing scrolls under it, so the scrim only shows as a band.
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        createFollowUpChannel()
        if (savedInstanceState == null) handle(intent)

        setContent {
            StrukTheme {
                val debug by viewModel.debug.collectAsStateWithLifecycle()
                CompositionLocalProvider(LocalReduceMotion provides (debug.reduceMotion ?: animationsRemoved)) {
                    StrukApp(viewModel, onConnect = { viewModel.connect(this) }, onStamp = { id -> viewModel.stamp(this, id) })
                }
                // Once, at the root: the only place a connect failure is shown.
                SeekerConnectDialogs(viewModel.dialogs)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // "Remove animations" sets the animator duration scale to 0.
        animationsRemoved = Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    /** Text shared in, a receipt link, the "Check a pitch" shortcut; debug builds add fixture extras. */
    private fun handle(intent: Intent) {
        when (intent.action) {
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }?.let {
                viewModel.share(it)
                viewModel.requestRoute("check")
            }
            Intent.ACTION_VIEW -> StrukApi.receiptId(intent.data?.path)?.let { viewModel.requestRoute("receipt/$it") }
            ACTION_CHECK -> {
                viewModel.focusPitch()
                viewModel.requestRoute("check")
            }
        }
        DebugHooks.handle(this, intent, viewModel)
    }

    /** The channel follow-up notices will use (round 2 posts them). Creating it asks for nothing. */
    private fun createFollowUpChannel() {
        val channel = NotificationChannel(CHANNEL_FOLLOW_UPS, getString(R.string.channel_followups), NotificationManager.IMPORTANCE_DEFAULT)
        channel.description = getString(R.string.channel_followups_description)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    companion object {
        const val ACTION_CHECK = "app.struk.seeker.action.CHECK"
        const val CHANNEL_FOLLOW_UPS = "followups"
    }
}
