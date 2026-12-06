package app.struk.seeker.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * struk's palette. Light is the site's own tokens; dark is derived from them so every text role
 * keeps at least 4.5:1 on both paper and ground.
 */
@Immutable
data class StrukColors(
    val ground: Color,
    val paper: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val outline: Color,
    val accent: Color,
    val onAccent: Color,
    val onInk: Color,
    val ok: Color,
    val warn: Color,
    val bad: Color,
    val slot: Color,
    val slotLip: Color,
)

val LightStruk = StrukColors(
    ground = Color(0xFFF1F3F5),
    paper = Color(0xFFFFFFFF),
    ink = Color(0xFF14171C),
    muted = Color(0xFF5A626E),
    line = Color(0xFFD9DDE3),
    outline = Color(0xFF7B8492),
    accent = Color(0xFF1D3FBB),
    onAccent = Color(0xFFFFFFFF),
    onInk = Color(0xFFFFFFFF),
    ok = Color(0xFF1A7F37),
    warn = Color(0xFF8A5A00),
    bad = Color(0xFFB42318),
    slot = Color(0xFF14171C),
    slotLip = Color(0xFF14171C),
)

val DarkStruk = StrukColors(
    ground = Color(0xFF121211),
    paper = Color(0xFF1D1C1A),
    ink = Color(0xFFECE9E3),
    muted = Color(0xFFA6A199),
    line = Color(0xFF383632),
    outline = Color(0xFF8C877F),
    accent = Color(0xFF9FB4FF),
    onAccent = Color(0xFF121211),
    onInk = Color(0xFF14171C),
    ok = Color(0xFF63C37E),
    warn = Color(0xFFDDA94A),
    bad = Color(0xFFF28B7B),
    slot = Color(0xFF000000),
    slotLip = Color(0xFF383632),
)

val LocalStrukColors = staticCompositionLocalOf { LightStruk }
