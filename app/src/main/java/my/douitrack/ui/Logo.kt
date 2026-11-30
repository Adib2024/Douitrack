package my.douitrack.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The Douitrack mark (three shrinking bars) drawn in-app; same geometry as the launcher icon. */
@Composable
fun LogoMark(top: Color, middle: Color, bottom: Color, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    Canvas(modifier.size(size)) {
        // Launcher art lives in x 30..78, y 34..74 of a 108 canvas; scale that box to fill this one.
        val u = this.size.width / 48f
        val h = 10f * u
        val r = CornerRadius(h / 2, h / 2)
        val y0 = (this.size.height - 40f * u) / 2
        drawRoundRect(top, Offset(0f, y0), Size(48f * u, h), r)
        drawRoundRect(middle, Offset(0f, y0 + 15f * u), Size(34f * u, h), r)
        drawRoundRect(bottom, Offset(0f, y0 + 30f * u), Size(20f * u, h), r)
    }
}
