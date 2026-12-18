package com.kinetic.launcher.island

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The little bar chart in an expanded live activity: rain over the next two hours,
 * or download speed over the last 30 seconds. Empty bars stay as faint stubs so
 * you can see where the dry (or quiet) gaps are.
 */
@Composable
internal fun LiveBars(bars: List<Float>, labels: List<String>, color: Color, modifier: Modifier) {
    Column(modifier) {
        Canvas(Modifier.fillMaxWidth().weight(1f)) {
            val n = bars.size
            if (n == 0) return@Canvas
            val gap = (size.width / n) * 0.25f
            val w = (size.width - gap * (n - 1)) / n
            val stub = 2.dp.toPx()
            val r = minOf(w / 2, 3.dp.toPx())
            bars.forEachIndexed { i, raw ->
                val v = raw.coerceIn(0f, 1f)
                val h = (v * size.height).coerceAtLeast(stub)
                drawRoundRect(
                    color.copy(alpha = if (v <= 0.01f) 0.25f else 1f),
                    topLeft = Offset(i * (w + gap), size.height - h),
                    size = Size(w, h),
                    cornerRadius = CornerRadius(r, r),
                )
            }
        }
        if (labels.isNotEmpty()) {
            Row(Modifier.fillMaxWidth()) {
                labels.forEachIndexed { i, l ->
                    Text(
                        l, color = Color(0xFF8E8E93), fontSize = 10.sp, maxLines = 1,
                        textAlign = when (i) {
                            0 -> TextAlign.Start
                            labels.lastIndex -> TextAlign.End
                            else -> TextAlign.Center
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
