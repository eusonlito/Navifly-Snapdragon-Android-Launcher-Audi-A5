package com.lito.a5launcher.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lito.a5launcher.R
import com.lito.a5launcher.model.ParkingRadarState
import com.lito.a5launcher.ui.home.LocalHomeTokens
import com.lito.a5launcher.ui.home.TightTextStyle
import com.lito.a5launcher.ui.theme.SLineRed

private val PdcStageDeepBg = Color(0xFF06080D)
private val PdcStageCenterBg = Color(0xFF0E131D)
private val PdcStageBorder = Color(0x2BFFFFFF)
private val PdcFarColor = Color(0xFF38E1FF)
private val PdcMidColor = Color(0xFFFFB020)
private val PdcCloseColor = SLineRed
private const val TOP_DOWN_CAR_RATIO = 299f / 640f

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

/**
 * Full-bleed Audi MMI Parking System Plus stage replacing the map area.
 */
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val compact = maxWidth < 520.dp || maxHeight < 290.dp
        val cardShape = RoundedCornerShape(20.dp)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(PdcStageCenterBg, PdcStageDeepBg),
                    ),
                )
                .border(1.dp, PdcStageBorder, cardShape),
        ) {
            // Centerpiece: luminous radar arcs + curved steering guide + top-down Audi A5 render
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = if (compact) 12.dp else 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                val carHeightDp = (maxHeight * .50f).coerceAtMost(maxWidth * .44f)
                val carWidthDp = carHeightDp * TOP_DOWN_CAR_RATIO

                // Radar waves, subtle sonar grid, chassis shadow & steering path
                Canvas(Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val carH = carHeightDp.toPx()
                    val carW = carWidthDp.toPx()
                    val carTop = cy - carH / 2f
                    val carBottom = cy + carH / 2f

                    // Subtle studio sonar floor rings
                    val maxSonarR = (size.minDimension * .48f)
                    for (i in 1..3) {
                        drawCircle(
                            color = Color.White.copy(alpha = .035f),
                            radius = maxSonarR * (i / 3f),
                            center = Offset(cx, cy),
                            style = Stroke(1.dp.toPx()),
                        )
                    }

                    // Soft dark shadow grounding the top-down car
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Black.copy(alpha = .72f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = carH * .58f,
                        ),
                        topLeft = Offset(cx - carW * .66f, cy - carH * .54f),
                        size = Size(carW * 1.32f, carH * 1.08f),
                    )

                    // 4 front luminous radar sectors
                    drawLuminousRadarFan(
                        center = Offset(cx, carTop + carH * .18f),
                        levels = frontLevels,
                        startAngleDeg = -145f,
                        totalSweepDeg = 110f,
                        innerRadius = carH * .24f,
                        ringStep = carH * .068f,
                    )

                    // 4 rear luminous radar sectors
                    drawLuminousRadarFan(
                        center = Offset(cx, carBottom - carH * .18f),
                        levels = rearLevels,
                        startAngleDeg = 145f,
                        totalSweepDeg = -110f,
                        innerRadius = carH * .24f,
                        ringStep = carH * .068f,
                    )

                    // Dynamic curved steering trajectory preview
                    if (radar.steeringAngleSteps != 0) {
                        val steerRatio = (radar.steeringAngleSteps.toFloat() /
                            ParkingRadarState.MAX_STEERING_STEPS).coerceIn(-1f, 1f)
                        val baseY = if (radar.reverseActive) carBottom + carH * .02f else carTop - carH * .02f
                        val dirY = if (radar.reverseActive) 1f else -1f
                        val length = carH * .44f
                        val bendX = steerRatio * carW * 1.10f
                        val trackHalf = carW * .35f
                        listOf(-trackHalf, trackHalf).forEach { offsetX ->
                            val start = Offset(cx + offsetX, baseY)
                            val end = Offset(cx + offsetX + bendX, baseY + dirY * length)
                            val path = Path().apply {
                                moveTo(start.x, start.y)
                                quadraticTo(
                                    cx + offsetX + bendX * .32f,
                                    baseY + dirY * length * .55f,
                                    end.x,
                                    end.y,
                                )
                            }
                            drawPath(
                                path = path,
                                brush = Brush.linearGradient(
                                    colors = listOf(PdcFarColor.copy(alpha = .58f), PdcFarColor.copy(alpha = .08f)),
                                    start = start,
                                    end = end,
                                ),
                                style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round),
                            )
                        }
                    }
                }

                // Studio top-down Audi A5 Coupé render
                Image(
                    painter = painterResource(R.drawable.audi_a5_top_down),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.size(width = carWidthDp, height = carHeightDp),
                )
            }

            // Quiet floating status badge top-left (no heavy header bar)
            val modeColor = if (radar.reverseActive) PdcCloseColor else PdcFarColor
            val modeLabel = if (radar.reverseActive) {
                stringResource(R.string.pdc_mode_reverse)
            } else {
                stringResource(R.string.pdc_mode_active)
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(16.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(modeColor.copy(alpha = .14f))
                    .border(1.dp, modeColor.copy(alpha = .40f), RoundedCornerShape(999.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(modeColor),
                )
                Text(
                    text = modeLabel,
                    color = Color.White.copy(alpha = .92f),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = tokens.labelFamily,
                    letterSpacing = 0.8.sp,
                )
            }

            // Quiet circular dismiss button top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = .07f))
                    .border(1.dp, Color.White.copy(alpha = .14f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.pdc_close_description),
                    tint = Color.White.copy(alpha = .72f),
                    modifier = Modifier.size(16.dp),
                )
            }

            // Clean minimal distance callouts (no redundant bar graphs)
            if (!compact) {
                DistanceCallout(
                    label = stringResource(R.string.pdc_front_label).uppercase(locale),
                    closestCm = minFrontCm,
                    maxLevel = maxFrontLevel,
                    alignEnd = false,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 26.dp, bottom = 76.dp),
                )

                DistanceCallout(
                    label = stringResource(R.string.pdc_rear_label).uppercase(locale),
                    closestCm = minRearCm,
                    maxLevel = maxRearLevel,
                    alignEnd = true,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = 26.dp, top = 76.dp),
                )
            }
        }
    }
}

@Composable
private fun DistanceCallout(
    label: String,
    closestCm: Int?,
    maxLevel: Int,
    alignEnd: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val accent = if (maxLevel > 0) pdcRingColor(maxLevel) else Color.White.copy(alpha = .45f)
    val valueText = closestCm?.let { stringResource(R.string.pdc_distance_cm, it) }
        ?: stringResource(R.string.pdc_clear)

    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = .48f),
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 1.0.sp,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = valueText,
            color = if (maxLevel > 0) accent else Color.White.copy(alpha = .58f),
            fontSize = if (closestCm != null) 30.sp else 18.sp,
            lineHeight = if (closestCm != null) 30.sp else 18.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
        )
    }
}

private fun DrawScope.drawLuminousRadarFan(
    center: Offset,
    levels: List<Int>,
    startAngleDeg: Float,
    totalSweepDeg: Float,
    innerRadius: Float,
    ringStep: Float,
) {
    val sectorCount = levels.size.coerceAtLeast(1)
    val sectorStep = totalSweepDeg / sectorCount
    val gapDeg = if (totalSweepDeg >= 0f) 4.2f else -4.2f
    val arcSweep = sectorStep - gapDeg
    val coreWidth = (ringStep * .52f).coerceIn(3.dp.toPx(), 6.5.dp.toPx())
    val coreStroke = Stroke(width = coreWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val glowStroke = Stroke(width = coreWidth * 2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val inactiveColor = Color.White.copy(alpha = .075f)

    levels.forEachIndexed { sectorIndex, proximityLevel ->
        val sectorStart = startAngleDeg + sectorIndex * sectorStep + gapDeg / 2f
        for (ringIndex in 0 until ParkingRadarState.MAX_PROXIMITY_LEVEL) {
            val ringThresholdLevel = ParkingRadarState.MAX_PROXIMITY_LEVEL - ringIndex
            val lit = proximityLevel >= ringThresholdLevel
            val radius = innerRadius + ringIndex * ringStep
            val topLeft = Offset(center.x - radius, center.y - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            if (lit) {
                val color = pdcRingColor(ringThresholdLevel)
                // Soft luminous bloom behind active radar segment
                drawArc(
                    color = color.copy(alpha = .24f),
                    startAngle = sectorStart,
                    sweepAngle = arcSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = glowStroke,
                )
                // Crisp bright segment
                drawArc(
                    color = color,
                    startAngle = sectorStart,
                    sweepAngle = arcSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = coreStroke,
                )
            } else {
                drawArc(
                    color = inactiveColor,
                    startAngle = sectorStart,
                    sweepAngle = arcSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = coreStroke,
                )
            }
        }
    }
}
