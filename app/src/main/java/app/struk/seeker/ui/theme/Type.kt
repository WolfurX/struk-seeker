package app.struk.seeker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import app.struk.seeker.R

/** JetBrains Mono NL (no ligatures, OFL 1.1; licence in licenses/): figures, addresses, hashes, the slip. */
val Mono = FontFamily(
    Font(R.font.jetbrains_mono_nl_regular, FontWeight.Normal),
    Font(R.font.jetbrains_mono_nl_medium, FontWeight.Medium),
    Font(R.font.jetbrains_mono_nl_semibold, FontWeight.SemiBold),
)

/** Text is the system sans, on Material's own scale. */
val Typography = Typography()

/** The slip's type: one size for the body, one for notes, one for the verdict sentence. */
object SlipType {
    val body = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 20.sp)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val lead = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 24.sp)
    val note = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 18.sp)
    val wordmark = TextStyle(fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 24.sp)
    val stamp = TextStyle(fontFamily = Mono, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp)
    val field = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp)
}
