package app.struk.seeker

import android.content.Intent

/** Release builds have no fixture mode: this does nothing. The debug source set holds the real one. */
object DebugHooks {
    fun handle(activity: MainActivity, intent: Intent, viewModel: MainViewModel) = Unit
}
