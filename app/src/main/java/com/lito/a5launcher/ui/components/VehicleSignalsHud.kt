package com.lito.a5launcher.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import com.lito.a5launcher.model.TurnSignalsState

private val TurnSignalGreen = Color(0xFF1CE872)
internal val TurnSignalTop = 12.dp
internal val TurnSignalHeight = 32.dp

/**
 * Non-intrusive Audi-style turn-signal chevrons rendered at the top center
 * only while left, right, or hazard blinkers are active.
 */
@Composable
internal fun BoxScope.VehicleSignalsHud(
    turnSignalsState: State<TurnSignalsState>,
    visible: Boolean,
) {
    if (!visible) return

    TurnSignalsBanner(
        turnSignalsState = turnSignalsState,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = TurnSignalTop)
            .height(TurnSignalHeight),
    )
}

@Composable
private fun TurnSignalsBanner(
    turnSignalsState: State<TurnSignalsState>,
    modifier: Modifier = Modifier,
) {
    val signals = turnSignalsState.value
    if (!signals.anyActive) return

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.Black.copy(alpha = .58f))
            .border(1.dp, TurnSignalGreen.copy(alpha = .45f), RoundedCornerShape(999.dp))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        TurnSignalArrow(
            pointsLeft = true,
            active = signals.left,
            modifier = Modifier.size(width = 24.dp, height = 18.dp),
        )
        TurnSignalArrow(
            pointsLeft = false,
            active = signals.right,
            modifier = Modifier.size(width = 24.dp, height = 18.dp),
        )
    }
}

@Composable
private fun TurnSignalArrow(
    pointsLeft: Boolean,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val tint = if (active) TurnSignalGreen else Color.White.copy(alpha = .16f)
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val arrow = Path().apply {
            if (pointsLeft) {
                moveTo(0f, h * .5f)
                lineTo(w * .48f, 0f)
                lineTo(w * .48f, h * .28f)
                lineTo(w, h * .28f)
                lineTo(w, h * .72f)
                lineTo(w * .48f, h * .72f)
                lineTo(w * .48f, h)
                close()
            } else {
                moveTo(w, h * .5f)
                lineTo(w * .52f, 0f)
                lineTo(w * .52f, h * .28f)
                lineTo(0f, h * .28f)
                lineTo(0f, h * .72f)
                lineTo(w * .52f, h * .72f)
                lineTo(w * .52f, h)
                close()
            }
        }
        drawPath(arrow, color = tint)
    }
}
