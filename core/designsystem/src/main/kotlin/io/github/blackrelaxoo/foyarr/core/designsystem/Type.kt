package io.github.blackrelaxoo.foyarr.core.designsystem

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Albert Sans, bundled as static instances because variable fonts need API 26 and we support 25.
 * Licence: assets/licenses/AlbertSans-OFL.txt.
 */
val AlbertSans = FontFamily(
    Font(R.font.albert_sans_regular, FontWeight.Normal),
    Font(R.font.albert_sans_medium, FontWeight.Medium),
    Font(R.font.albert_sans_semibold, FontWeight.SemiBold),
    Font(R.font.albert_sans_bold, FontWeight.Bold),
)

/**
 * Text sizes from the spec, given there in pixels on a 1920x1080 canvas. A 1080p TV is
 * 960x540 dp, so every value is halved.
 */
object FoyarrType {
    val ProfileName = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.SemiBold, fontSize = 56.sp, lineHeight = 60.sp)
    val ScreenTitle = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.SemiBold, fontSize = 46.sp, lineHeight = 52.sp, letterSpacing = (-0.6).sp)
    val Step = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.Normal, fontSize = 17.sp, lineHeight = 24.sp)
    val RowTitle = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp)
    val Body = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 19.sp)
    val Button = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp)
    val Small = TextStyle(fontFamily = AlbertSans, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 16.sp)
}
