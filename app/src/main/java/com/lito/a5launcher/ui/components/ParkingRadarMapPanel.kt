package com.lito.a5launcher.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.a5launcher.R
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.ui.home.LocalHomeTokens
import com.lito.a5launcher.ui.home.TightTextStyle
import com.lito.a5launcher.ui.theme.SLineRed
import kotlin.math.abs
import kotlin.math.roundToInt

private val PdcFarColor = OemCockpitTokens.Cyan
private val PdcMidColor = Color(0xFFFFB020)
private val PdcCloseColor = SLineRed

internal fun pdcRingColor(proximityLevel: Int): Color = when {
    proximityLevel >= 5 -> PdcCloseColor
    proximityLevel >= 3 -> PdcMidColor
    else -> PdcFarColor
}

/**
 * Leaf host reading [parkingRadarState] inside `HomeSlots.mapOverlay` so PDC
 * updates only recompose this panel while active.
 */
@Composable
internal fun ParkingRadarMapOverlayHost(
    parkingRadarState: State<ParkingRadarState>,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val radar = parkingRadarState.value
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(radar.shouldDisplay) {
        if (!radar.shouldDisplay) dismissed = false
    }

    AnimatedVisibility(
        visible = radar.shouldDisplay && !dismissed,
        enter = fadeIn(tween(150)),
        exit = fadeOut(tween(200)),
        modifier = modifier,
    ) {
        ParkingRadarMapPanel(
            radar = radar,
            onClose = { dismissed = true },
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

@Composable
internal fun ParkingRadarMapPanel(
    radar: ParkingRadarState,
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
            .padding(contentPadding)
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        val compact = maxWidth < 560.dp || maxHeight < 290.dp
        val cardShape = RoundedCornerShape(18.dp)
        val frontLevels = remember(
            radar.frontLeft,
            radar.frontCenterLeft,
            radar.frontCenterRight,
            radar.frontRight,
        ) {
            radar.frontSensors.map(ParkingRadarState::proximityLevel)
        }
        val rearLevels = remember(
            radar.rearLeft,
            radar.rearCenterLeft,
            radar.rearCenterRight,
            radar.rearRight,
        ) {
            radar.rearSensors.map(ParkingRadarState::proximityLevel)
        }
        val maxFrontLevel = frontLevels.maxOrNull() ?: 0
        val maxRearLevel = rearLevels.maxOrNull() ?: 0
        val minFrontCm = radar.frontSensors.filter(ParkingRadarState::isObstacle).minOrNull()
        val minRearCm = radar.rearSensors.filter(ParkingRadarState::isObstacle).minOrNull()

        Column(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(tokens.surface)
                .border(1.dp, tokens.surfaceBorder, cardShape)
                .padding(horizontal = if (compact) 14.dp else 22.dp, vertical = if (compact) 10.dp else 14.dp),
        ) {
            ParkingRadarHeader(
                radar = radar,
                compact = compact,
                locale = locale,
                onClose = onClose,
            )

            Spacer(Modifier.height(if (compact) 6.dp else 10.dp))

            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 8.dp else 16.dp),
            ) {
                if (!compact) {
                    RadarSummaryColumn(
                        title = stringResource(R.string.pdc_front_label),
                        closestCm = minFrontCm,
                        maxLevel = maxFrontLevel,
                        sensorLevels = frontLevels,
                        locale = locale,
                        modifier = Modifier.weight(.78f).fillMaxHeight(),
                    )
                }

                ParkingRadarGraphic(
                    radar = radar,
                    frontLevels = frontLevels,
                    rearLevels = rearLevels,
                    modifier = Modifier
                        .weight(1.45f)
                        .fillMaxHeight(),
                )

                if (!compact) {
                    RadarSummaryColumn(
                        title = stringResource(R.string.pdc_rear_label),
                        closestCm = minRearCm,
                        maxLevel = maxRearLevel,
                        sensorLevels = rearLevels,
                        locale = locale,
                        modifier = Modifier.weight(.78f).fillMaxHeight(),
                    )
                }
            }
        }
    }
}

@Composable
private fun ParkingRadarHeader(
    radar: ParkingRadarState,
    compact: Boolean,
    locale: java.util.Locale,
    onClose: () -> Unit,
) {
    val tokens = LocalHomeTokens.current
    val modeLabel = if (radar.reverseActive) {
        stringResource(R.string.pdc_mode_reverse)
    } else {
        stringResource(R.string.pdc_mode_active)
    }
    val modeColor = if (radar.reverseActive) PdcCloseColor else PdcFarColor
    val steeringDegrees = ((radar.steeringAngleSteps.toFloat() / ParkingRadarState.MAX_STEERING_STEPS) * 540f)
        .roundToInt()

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.pdc_panel_title).uppercase(locale),
            color = tokens.label,
            fontSize = if (compact) 11.sp else 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 1.1.sp,
            maxLines = 1,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = modeLabel,
            color = modeColor,
            fontSize = if (compact) 10.sp else 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.labelFamily,
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .background(modeColor.copy(alpha = .16f))
                .border(1.dp, modeColor.copy(alpha = .42f), RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 3.dp),
        )
        if (steeringDegrees != 0) {
            Spacer(Modifier.width(8.dp))
            val arrow = if (steeringDegrees < 0) "◄" else "►"
            Text(
                text = "$arrow ${abs(steeringDegrees)}°",
                color = tokens.content.copy(alpha = .85f),
                fontSize = if (compact) 10.sp else 11.sp,
                fontWeight = FontWeight.SemiBold,
                fontFamily = tokens.numberFamily,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(tokens.content.copy(alpha = .08f))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Spacer(Modifier.weight(1f))
        IconButton(
            onClick = onClose,
            modifier = Modifier.size(32.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.pdc_close_description),
                tint = tokens.label,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun RadarSummaryColumn(
    title: String,
    closestCm: Int?,
    maxLevel: Int,
    sensorLevels: List<Int>,
    locale: java.util.Locale,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val accent = if (maxLevel > 0) pdcRingColor(maxLevel) else tokens.label
    val statusText = when {
        closestCm != null -> stringResource(R.string.pdc_distance_cm, closestCm)
        else -> stringResource(R.string.pdc_clear)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title.uppercase(locale),
            color = tokens.label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 0.8.sp,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = statusText,
            color = if (maxLevel > 0) accent else tokens.content.copy(alpha = .68f),
            fontSize = 26.sp,
            lineHeight = 26.sp,
            fontWeight = tokens.numberWeight,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
            maxLines = 1,
        )
        Spacer(Modifier.height(14.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            sensorLevels.forEach { level ->
                val barColor = if (level > 0) pdcRingColor(level) else tokens.content.copy(alpha = .14f)
                val heightDp = (10 + level * 5).dp
                Box(
                    Modifier
                        .width(12.dp)
                        .height(heightDp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(barColor),
                )
            }
        }
    }
}

@Composable
private fun ParkingRadarGraphic(
    radar: ParkingRadarState,
    frontLevels: List<Int>,
    rearLevels: List<Int>,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val bodyStroke = tokens.content.copy(alpha = .85f)
    val bodyFill = tokens.content.copy(alpha = .08f)
    val glassFill = tokens.content.copy(alpha = .18f)
    val inactiveArc = tokens.content.copy(alpha = .10f)
    val guideLineColor = PdcFarColor.copy(alpha = .48f)

    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val carHeight = (size.height * .42f).coerceAtMost(size.width * .48f)
        val carWidth = carHeight * .48f
        val carTop = cy - carHeight / 2f
        val carBottom = cy + carHeight / 2f
        val carLeft = cx - carWidth / 2f
        val carRight = cx + carWidth / 2f

        // 4 front radar sectors (radiating upward around front bumper).
        val frontCenter = Offset(cx, carTop + carHeight * .16f)
        drawRadarFan(
            center = frontCenter,
            levels = frontLevels,
            startAngleDeg = -146f,
            totalSweepDeg = 112f,
            innerRadius = carHeight * .26f,
            ringStep = carHeight * .085f,
            inactiveColor = inactiveArc,
        )

        // 4 rear radar sectors (radiating downward around rear bumper).
        val rearCenter = Offset(cx, carBottom - carHeight * .16f)
        drawRadarFan(
            center = rearCenter,
            levels = rearLevels,
            startAngleDeg = 146f,
            totalSweepDeg = -112f,
            innerRadius = carHeight * .26f,
            ringStep = carHeight * .085f,
            inactiveColor = inactiveArc,
        )

        // Subtle dynamic steering trajectory curve when wheel is turned.
        if (radar.steeringAngleSteps != 0) {
            val steerRatio = (radar.steeringAngleSteps.toFloat() / ParkingRadarState.MAX_STEERING_STEPS)
                .coerceIn(-1f, 1f)
            val baseY = if (radar.reverseActive) carBottom + carHeight * .04f else carTop - carHeight * .04f
            val dirY = if (radar.reverseActive) 1f else -1f
            val length = carHeight * .54f
            val bendX = steerRatio * carWidth * 1.15f
            val trackHalf = carWidth * .38f
            val trackStroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
            listOf(-trackHalf, trackHalf).forEach { offsetX ->
                val path = Path().apply {
                    moveTo(cx + offsetX, baseY)
                    quadraticTo(
                        cx + offsetX + bendX * .35f,
                        baseY + dirY * length * .55f,
                        cx + offsetX + bendX,
                        baseY + dirY * length,
                    )
                }
                drawPath(path, color = guideLineColor, style = trackStroke)
            }
        }

        // Top-down Audi A5 silhouette.
        val bodyRect = Size(carWidth, carHeight)
        val corner = CornerRadius(carWidth * .28f, carWidth * .28f)
        drawRoundRect(
            color = bodyFill,
            topLeft = Offset(carLeft, carTop),
            size = bodyRect,
            cornerRadius = corner,
        )
        drawRoundRect(
            color = bodyStroke,
            topLeft = Offset(carLeft, carTop),
            size = bodyRect,
            cornerRadius = corner,
            style = Stroke(2.dp.toPx()),
        )

        // Windshield & rear glass
        val windshield = Path().apply {
            moveTo(carLeft + carWidth * .18f, carTop + carHeight * .24f)
            lineTo(carRight - carWidth * .18f, carTop + carHeight * .24f)
            lineTo(carRight - carWidth * .24f, carTop + carHeight * .40f)
            lineTo(carLeft + carWidth * .24f, carTop + carHeight * .40f)
            close()
        }
        drawPath(windshield, color = glassFill)

        val rearGlass = Path().apply {
            moveTo(carLeft + carWidth * .24f, carBottom - carHeight * .32f)
            lineTo(carRight - carWidth * .24f, carBottom - carHeight * .32f)
            lineTo(carRight - carWidth * .19f, carBottom - carHeight * .16f)
            lineTo(carLeft + carWidth * .19f, carBottom - carHeight * .16f)
            close()
        }
        drawPath(rearGlass, color = glassFill)

        // Side mirrors
        val mirrorY = carTop + carHeight * .30f
        val mirrorStroke = Stroke(2.dp.toPx(), cap = StrokeCap.Round)
        drawLine(bodyStroke, Offset(carLeft, mirrorY), Offset(carLeft - carWidth * .12f, mirrorY + carHeight * .03f), mirrorStroke.width, StrokeCap.Round)
        drawLine(bodyStroke, Offset(carRight, mirrorY), Offset(carRight + carWidth * .12f, mirrorY + carHeight * .03f), mirrorStroke.width, StrokeCap.Round)

        // Headlights (front) & taillights (rear, brighter red in reverse)
        val headlightColor = Color.White.copy(alpha = .75f)
        val taillightColor = if (radar.reverseActive) SLineRed else SLineRed.copy(alpha = .55f)
        val lampStroke = Stroke(2.6.dp.toPx(), cap = StrokeCap.Round)
        drawLine(headlightColor, Offset(carLeft + carWidth * .16f, carTop + carHeight * .04f), Offset(carLeft + carWidth * .36f, carTop + carHeight * .025f), lampStroke.width, StrokeCap.Round)
        drawLine(headlightColor, Offset(carRight - carWidth * .36f, carTop + carHeight * .025f), Offset(carRight - carWidth * .16f, carTop + carHeight * .04f), lampStroke.width, StrokeCap.Round)
        drawLine(taillightColor, Offset(carLeft + carWidth * .16f, carBottom - carHeight * .04f), Offset(carLeft + carWidth * .38f, carBottom - carHeight * .025f), lampStroke.width, StrokeCap.Round)
        drawLine(taillightColor, Offset(carRight - carWidth * .38f, carBottom - carHeight * .025f), Offset(carRight - carWidth * .16f, carBottom - carHeight * .04f), lampStroke.width, StrokeCap.Round)
    }
}

private fun DrawScope.drawRadarFan(
    center: Offset,
    levels: List<Int>,
    startAngleDeg: Float,
    totalSweepDeg: Float,
    innerRadius: Float,
    ringStep: Float,
    inactiveColor: Color,
) {
    val sectorCount = levels.size.coerceAtLeast(1)
    val sectorStep = totalSweepDeg / sectorCount
    val gapDeg = if (totalSweepDeg >= 0f) 4.5f else -4.5f
    val arcSweep = sectorStep - gapDeg
    val strokeWidth = (ringStep * .58f).coerceIn(3.dp.toPx(), 7.dp.toPx())
    val arcStroke = Stroke(width = strokeWidth, cap = StrokeCap.Butt, join = StrokeJoin.Round)

    levels.forEachIndexed { sectorIndex, proximityLevel ->
        val sectorStart = startAngleDeg + sectorIndex * sectorStep + gapDeg / 2f
        // Ring index 0 is closest to the bumper (level 6), ring index 5 is farthest (level 1).
        for (ringIndex in 0 until ParkingRadarState.MAX_PROXIMITY_LEVEL) {
            val ringThresholdLevel = ParkingRadarState.MAX_PROXIMITY_LEVEL - ringIndex
            val lit = proximityLevel >= ringThresholdLevel
            val color = if (lit) pdcRingColor(ringThresholdLevel) else inactiveColor
            val radius = innerRadius + ringIndex * ringStep
            drawArc(
                color = color,
                startAngle = sectorStart,
                sweepAngle = arcSweep,
                useCenter = false,
                topLeft = Offset(center.x - radius, center.y - radius),
                size = Size(radius * 2f, radius * 2f),
                style = arcStroke,
            )
        }
    }
}
