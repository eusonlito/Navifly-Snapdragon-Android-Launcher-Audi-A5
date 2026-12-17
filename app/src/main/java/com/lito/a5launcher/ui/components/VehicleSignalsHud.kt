package com.lito.a5launcher.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.a5launcher.R
import com.lito.a5launcher.model.TurnSignalsState
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.ui.home.LocalHomeTokens
import kotlinx.coroutines.delay

private val TurnSignalGreen = Color(0xFF1CE872)
private const val CLIMATE_OVERLAY_VISIBLE_MS = 4_500L

/**
 * Non-intrusive Audi-style vehicle HUD overlays rendered only while active:
 * - Top turn-signal chevrons whenever left, right, or hazard blinkers are lit.
 * - Transient bottom climate bar for 4.5 s whenever valid CAN climate data updates.
 */
@Composable
internal fun BoxScope.VehicleSignalsHud(
    turnSignalsState: State<TurnSignalsState>,
    climateState: State<VehicleClimateState>,
    visible: Boolean,
) {
    if (!visible) return

    TurnSignalsBanner(
        turnSignalsState = turnSignalsState,
        modifier = Modifier
            .align(Alignment.TopCenter)
            .padding(top = 12.dp),
    )

    ClimateToastOverlay(
        climateState = climateState,
        modifier = Modifier
            .align(Alignment.BottomCenter)
            .padding(bottom = 18.dp),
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
            .padding(horizontal = 18.dp, vertical = 7.dp),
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

@Composable
private fun ClimateToastOverlay(
    climateState: State<VehicleClimateState>,
    modifier: Modifier = Modifier,
) {
    val climate = climateState.value
    var dismissedAtElapsedMs by remember { mutableLongStateOf(0L) }
    var visible by remember { mutableStateOf(false) }

    LaunchedEffect(climate.available, climate.updatedAtElapsedMs) {
        if (!climate.available || climate.updatedAtElapsedMs <= 0L ||
            climate.updatedAtElapsedMs == dismissedAtElapsedMs
        ) {
            visible = false
            return@LaunchedEffect
        }
        visible = true
        delay(CLIMATE_OVERLAY_VISIBLE_MS)
        visible = false
    }

    AnimatedVisibility(
        visible = visible && climate.available,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier,
    ) {
        val tokens = LocalHomeTokens.current
        val locale = LocalConfiguration.current.locales[0]
        val badges = buildList {
            if (!climate.powerOn) {
                add(stringResource(R.string.climate_badge_off))
            } else {
                if (climate.acOn) add(stringResource(R.string.climate_badge_ac))
                if (climate.sync) add(stringResource(R.string.climate_badge_sync))
                if (climate.eco) add(stringResource(R.string.climate_badge_eco))
                if (climate.frontDefrost) add(stringResource(R.string.climate_badge_front_defrost))
                if (climate.rearDefrost) add(stringResource(R.string.climate_badge_rear_defrost))
                if (climate.recircOn) add(stringResource(R.string.climate_badge_recirc))
            }
        }
        val shape = RoundedCornerShape(18.dp)
        Row(
            modifier = Modifier
                .clip(shape)
                .background(Color(0xE60B0F17))
                .border(1.dp, tokens.surfaceBorder.copy(alpha = .75f), shape)
                .clickable {
                    dismissedAtElapsedMs = climate.updatedAtElapsedMs
                    visible = false
                }
                .padding(horizontal = 22.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            ClimateZoneTemp(
                text = climate.leftTemp?.format(locale) ?: "—",
                accent = OemCockpitTokens.Cyan,
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (climate.powerOn && (climate.leftFanAuto || climate.leftFanSpeed != null)) {
                    ClimateFanIndicator(
                        auto = climate.leftFanAuto,
                        speed = climate.leftFanSpeed,
                    )
                }
                badges.forEach { badge ->
                    Text(
                        text = badge,
                        color = if (badge == stringResource(R.string.climate_badge_off)) {
                            Color.White.copy(alpha = .68f)
                        } else {
                            OemCockpitTokens.Cyan
                        },
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = .09f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            ClimateZoneTemp(
                text = climate.rightTemp?.format(locale) ?: "—",
                accent = OemCockpitTokens.Cyan,
            )
        }
    }
}

@Composable
private fun ClimateZoneTemp(text: String, accent: Color) {
    Text(
        text = text,
        color = if (text == "HI") Color(0xFFFF6B4A) else if (text == "LO") accent else Color.White,
        fontSize = 24.sp,
        fontWeight = FontWeight.SemiBold,
        maxLines = 1,
    )
}

@Composable
private fun ClimateFanIndicator(auto: Boolean, speed: Int?) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(Modifier.size(16.dp)) {
            val cx = size.width / 2f
            val cy = size.height / 2f
            val r = size.minDimension * .38f
            val stroke = Stroke(1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            drawCircle(Color.White.copy(alpha = .85f), radius = r * .28f, center = Offset(cx, cy))
            drawLine(Color.White.copy(alpha = .85f), Offset(cx, cy - r), Offset(cx, cy + r), stroke.width, StrokeCap.Round)
            drawLine(Color.White.copy(alpha = .85f), Offset(cx - r, cy), Offset(cx + r, cy), stroke.width, StrokeCap.Round)
        }
        val label = when {
            auto -> stringResource(R.string.climate_badge_auto)
            speed != null -> speed.toString()
            else -> ""
        }
        if (label.isNotEmpty()) {
            Text(
                text = label,
                color = Color.White.copy(alpha = .88f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
