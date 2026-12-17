package com.lito.a5launcher.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.a5launcher.R
import com.lito.a5launcher.model.ClimateAirflow
import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.ui.home.LocalHomeTokens
import com.lito.a5launcher.ui.home.TightTextStyle
import java.util.Locale
import kotlinx.coroutines.delay

internal const val CLIMATE_PANEL_AUTO_HIDE_MS = 5_000L
private const val MAX_FAN_SEGMENTS = 12
private val ClimateHotColor = Color(0xFFFF6B4A)
private val ClimateCoolColor = OemCockpitTokens.Cyan

/**
 * Leaf host reading [climateState] inside the map overlay slot so climate
 * adjustments never recompose the surrounding dashboard or gauges.
 */
@Composable
internal fun ClimateMapOverlayHost(
    climateState: State<VehicleClimateState>,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val climate = climateState.value
    var visible by remember { mutableStateOf(false) }
    var dismissedSequence by remember { mutableLongStateOf(0L) }

    LaunchedEffect(climate.interactionSequence) {
        if (climate.interactionSequence <= 0L || climate.interactionSequence == dismissedSequence) {
            visible = false
            return@LaunchedEffect
        }
        visible = true
        delay(CLIMATE_PANEL_AUTO_HIDE_MS)
        visible = false
    }

    AnimatedVisibility(
        visible = visible && climate.available,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(220)),
        modifier = modifier,
    ) {
        ClimateMapPanel(
            climate = climate,
            onClose = {
                dismissedSequence = climate.interactionSequence
                visible = false
            },
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

/**
 * Full map-slot Audi-style climate control panel. Shown transiently over the
 * map area inside [com.lito.a5launcher.ui.home.HomeSlots.mapOverlay] whenever
 * the user adjusts any climate control button or dial.
 */
@Composable
internal fun ClimateMapPanel(
    climate: VehicleClimateState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    BackHandler(onBack = onClose)
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClose,
            )
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        val compact = maxWidth < 560.dp || maxHeight < 290.dp
        val tempFontSize = if (compact) 38.sp else 52.sp
        val figureSize = if (compact) 84.dp else 112.dp
        val cardShape = RoundedCornerShape(18.dp)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(tokens.surface)
                .border(1.dp, tokens.surfaceBorder, cardShape)
                .padding(horizontal = if (compact) 16.dp else 24.dp, vertical = if (compact) 12.dp else 16.dp),
        ) {
            ClimateHeaderRow(climate = climate, compact = compact, onClose = onClose)

            Spacer(Modifier.height(if (compact) 8.dp else 14.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 18.dp),
            ) {
                ClimateZoneColumn(
                    zoneLabel = stringResource(R.string.climate_zone_driver),
                    temperature = climate.leftTemp,
                    airflow = climate.leftAirflow,
                    powerOn = climate.powerOn,
                    locale = locale,
                    tempFontSize = tempFontSize,
                    figureSize = figureSize,
                    mirrorOccupant = false,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )

                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight(.72f)
                        .background(tokens.surfaceBorder.copy(alpha = .7f)),
                )

                ClimateFanColumn(
                    climate = climate,
                    compact = compact,
                    modifier = Modifier.weight(.82f).fillMaxHeight(),
                )

                Box(
                    Modifier
                        .width(1.dp)
                        .fillMaxHeight(.72f)
                        .background(tokens.surfaceBorder.copy(alpha = .7f)),
                )

                ClimateZoneColumn(
                    zoneLabel = stringResource(R.string.climate_zone_passenger),
                    temperature = climate.rightTemp,
                    airflow = climate.rightAirflow,
                    powerOn = climate.powerOn,
                    locale = locale,
                    tempFontSize = tempFontSize,
                    figureSize = figureSize,
                    mirrorOccupant = true,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun ClimateHeaderRow(
    climate: VehicleClimateState,
    compact: Boolean,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]
    val offBadge = stringResource(R.string.climate_badge_off)
    val badges = buildList {
        if (!climate.powerOn) {
            add(offBadge to false)
        } else {
            if (climate.acOn) add(stringResource(R.string.climate_badge_ac) to true)
            if (climate.sync) add(stringResource(R.string.climate_badge_sync) to true)
            if (climate.eco) add(stringResource(R.string.climate_badge_eco) to true)
            if (climate.frontDefrost) add(stringResource(R.string.climate_badge_front_defrost) to true)
            if (climate.rearDefrost) add(stringResource(R.string.climate_badge_rear_defrost) to true)
            if (climate.recircOn) add(stringResource(R.string.climate_badge_recirc) to true)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.climate_panel_title).uppercase(locale),
            color = tokens.label,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 1.1.sp,
            maxLines = 1,
        )
        Spacer(Modifier.width(12.dp))
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            badges.forEach { (label, active) ->
                val badgeColor = if (active) ClimateCoolColor else tokens.label
                Text(
                    text = label,
                    color = badgeColor,
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = tokens.labelFamily,
                    maxLines = 1,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(badgeColor.copy(alpha = if (active) .14f else .10f))
                        .border(
                            1.dp,
                            badgeColor.copy(alpha = if (active) .38f else .22f),
                            RoundedCornerShape(6.dp),
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.climate_close_description),
                tint = tokens.label,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ClimateZoneColumn(
    zoneLabel: String,
    temperature: ClimateTemperature?,
    airflow: ClimateAirflow,
    powerOn: Boolean,
    locale: Locale,
    tempFontSize: androidx.compose.ui.unit.TextUnit,
    figureSize: Dp,
    mirrorOccupant: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val tempColor = when {
        !powerOn -> tokens.label.copy(alpha = .55f)
        temperature is ClimateTemperature.Lo -> ClimateCoolColor
        temperature is ClimateTemperature.Hi -> ClimateHotColor
        else -> tokens.content
    }
    val directionText = formatAirflowDescription(airflow = airflow, powerOn = powerOn)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Text(
            text = zoneLabel.uppercase(locale),
            color = tokens.label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )

        Text(
            text = temperature?.format(locale) ?: "—",
            color = tempColor,
            fontSize = tempFontSize,
            lineHeight = tempFontSize,
            fontWeight = tokens.numberWeight,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
            maxLines = 1,
        )

        ClimateAirflowDiagram(
            airflow = airflow,
            powerOn = powerOn,
            mirror = mirrorOccupant,
            modifier = Modifier.size(width = figureSize * 1.18f, height = figureSize * .84f),
        )

        Text(
            text = directionText,
            color = if (powerOn && airflow.anyDirection) ClimateCoolColor else tokens.label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ClimateFanColumn(
    climate: VehicleClimateState,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]
    val leftSpeed = (climate.leftFanSpeed ?: 0).coerceIn(0, MAX_FAN_SEGMENTS)
    val rightSpeed = (climate.rightFanSpeed ?: leftSpeed).coerceIn(0, MAX_FAN_SEGMENTS)
    val splitFans = climate.rightFanSpeed != null && rightSpeed != leftSpeed
    val isAuto = climate.powerOn && climate.leftFanAuto
    val fanTitle = stringResource(R.string.climate_fan_label).uppercase(locale)
    val speedLabel = when {
        !climate.powerOn -> stringResource(R.string.climate_badge_off)
        isAuto && leftSpeed == 0 -> stringResource(R.string.climate_badge_auto)
        splitFans -> "$leftSpeed / $rightSpeed"
        else -> leftSpeed.toString()
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceEvenly,
    ) {
        Text(
            text = fanTitle,
            color = tokens.label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 0.8.sp,
            maxLines = 1,
        )

        ClimateFanGlyph(
            color = if (climate.powerOn) ClimateCoolColor else tokens.label.copy(alpha = .45f),
            modifier = Modifier.size(if (compact) 30.dp else 38.dp),
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = speedLabel,
                color = if (climate.powerOn) tokens.content else tokens.label.copy(alpha = .55f),
                fontSize = if (compact) 24.sp else 30.sp,
                lineHeight = if (compact) 24.sp else 30.sp,
                fontWeight = tokens.numberWeight,
                fontFamily = tokens.numberFamily,
                style = TightTextStyle,
                maxLines = 1,
            )
            if (isAuto && leftSpeed > 0) {
                Text(
                    text = stringResource(R.string.climate_badge_auto),
                    color = ClimateCoolColor,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = tokens.labelFamily,
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(ClimateCoolColor.copy(alpha = .16f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        FanSpeedBar(
            level = if (climate.powerOn) leftSpeed else 0,
            activeColor = ClimateCoolColor,
            inactiveColor = tokens.content.copy(alpha = .14f),
            modifier = Modifier
                .fillMaxWidth(.92f)
                .height(if (compact) 22.dp else 28.dp),
        )
    }
}

@Composable
private fun FanSpeedBar(
    level: Int,
    activeColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (MAX_FAN_SEGMENTS - 1)) / MAX_FAN_SEGMENTS)
            .coerceAtLeast(2.dp.toPx())
        for (index in 0 until MAX_FAN_SEGMENTS) {
            val fraction = .36f + (index.toFloat() / (MAX_FAN_SEGMENTS - 1)) * .64f
            val barHeight = size.height * fraction
            val left = index * (barWidth + gap)
            val top = size.height - barHeight
            drawRoundRect(
                color = if (index < level) activeColor else inactiveColor,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth * .35f),
            )
        }
    }
}

@Composable
private fun ClimateFanGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * .42f
        val stroke = Stroke(size.minDimension * .085f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(color = color.copy(alpha = .28f), radius = r, center = Offset(cx, cy), style = stroke)
        drawCircle(color = color, radius = r * .22f, center = Offset(cx, cy))
        val bladeOffset = r * .72f
        val blades = arrayOf(
            Offset(cx, cy - bladeOffset) to Offset(cx + r * .26f, cy - r * .30f),
            Offset(cx + bladeOffset, cy) to Offset(cx + r * .30f, cy + r * .26f),
            Offset(cx, cy + bladeOffset) to Offset(cx - r * .26f, cy + r * .30f),
            Offset(cx - bladeOffset, cy) to Offset(cx - r * .30f, cy - r * .26f),
        )
        blades.forEach { (tip, ctrl) ->
            val path = Path().apply {
                moveTo(cx, cy)
                quadraticTo(ctrl.x, ctrl.y, tip.x, tip.y)
            }
            drawPath(path, color = color, style = stroke)
        }
    }
}

/**
 * Draws a minimalist Audi-style seated occupant silhouette with three airflow
 * vectors (windshield/up, face/front, feet/down). When [mirror] is true, the
 * figure faces left so airflow enters from the passenger side symmetrically.
 */
@Composable
private fun ClimateAirflowDiagram(
    airflow: ClimateAirflow,
    powerOn: Boolean,
    mirror: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val silhouetteColor = tokens.content.copy(alpha = if (powerOn) .72f else .30f)
    val inactiveArrow = tokens.content.copy(alpha = .15f)
    val upColor = if (powerOn && airflow.up) ClimateCoolColor else inactiveArrow
    val frontColor = if (powerOn && airflow.front) ClimateCoolColor else inactiveArrow
    val downColor = if (powerOn && airflow.down) ClimateCoolColor else inactiveArrow

    Canvas(modifier) {
        val w = size.width
        val h = size.height
        fun x(frac: Float): Float = if (mirror) w * (1f - frac) else w * frac
        fun pt(fx: Float, fy: Float): Offset = Offset(x(fx), h * fy)

        val bodyStroke = Stroke(
            width = (h * .055f).coerceAtLeast(1.8.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )
        val arrowStroke = Stroke(
            width = (h * .058f).coerceAtLeast(2.dp.toPx()),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
        )

        // Seated occupant silhouette on the right (or mirrored left) side.
        drawCircle(
            color = silhouetteColor,
            radius = h * .115f,
            center = pt(.68f, .22f),
            style = bodyStroke,
        )
        val torsoAndLegs = Path().apply {
            moveTo(x(.72f), h * .38f)
            lineTo(x(.62f), h * .64f)
            lineTo(x(.44f), h * .68f)
            lineTo(x(.38f), h * .90f)
        }
        drawPath(torsoAndLegs, color = silhouetteColor, style = bodyStroke)
        val seatBack = Path().apply {
            moveTo(x(.80f), h * .38f)
            lineTo(x(.71f), h * .76f)
            lineTo(x(.48f), h * .78f)
        }
        drawPath(seatBack, color = silhouetteColor.copy(alpha = silhouetteColor.alpha * .55f), style = bodyStroke)

        fun drawArrow(start: Offset, end: Offset, color: Color) {
            drawLine(color = color, start = start, end = end, strokeWidth = arrowStroke.width, cap = StrokeCap.Round)
            val dx = end.x - start.x
            val dy = end.y - start.y
            val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
            val ux = dx / len
            val uy = dy / len
            val headLen = h * .11f
            val wing = h * .065f
            val leftWing = Offset(end.x - ux * headLen - uy * wing, end.y - uy * headLen + ux * wing)
            val rightWing = Offset(end.x - ux * headLen + uy * wing, end.y - uy * headLen - ux * wing)
            val head = Path().apply {
                moveTo(leftWing.x, leftWing.y)
                lineTo(end.x, end.y)
                lineTo(rightWing.x, rightWing.y)
            }
            drawPath(head, color = color, style = arrowStroke)
        }

        // Up / Windshield arrow
        drawArrow(pt(.14f, .34f), pt(.40f, .14f), upColor)
        // Front / Torso arrow
        drawArrow(pt(.12f, .50f), pt(.44f, .48f), frontColor)
        // Down / Feet arrow
        drawArrow(pt(.14f, .66f), pt(.32f, .86f), downColor)
    }
}

@Composable
internal fun formatAirflowDescription(
    airflow: ClimateAirflow,
    powerOn: Boolean,
): String {
    if (!powerOn) return stringResource(R.string.climate_badge_off)
    val parts = buildList {
        if (airflow.up) add(stringResource(R.string.climate_airflow_up))
        if (airflow.front) add(stringResource(R.string.climate_airflow_front))
        if (airflow.down) add(stringResource(R.string.climate_airflow_down))
    }
    return when {
        airflow.auto && parts.isEmpty() -> stringResource(R.string.climate_badge_auto)
        parts.size == 3 -> stringResource(R.string.climate_airflow_all)
        parts.isNotEmpty() -> parts.joinToString(" · ")
        else -> stringResource(R.string.climate_badge_auto)
    }
}
