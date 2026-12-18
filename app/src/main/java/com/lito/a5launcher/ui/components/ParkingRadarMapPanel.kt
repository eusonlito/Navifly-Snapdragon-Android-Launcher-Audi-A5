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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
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

private val PdcStageDeepBg = Color(0xFF04070D)
private val PdcStageCenterBg = Color(0xFF09131F)
private val PdcFarColor = Color(0xFF2EE8FF)
private val PdcMidColor = Color(0xFFFFB514)
private val PdcCloseColor = Color(0xFFFF2C35)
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
    onVisibleChanged: (Boolean) -> Unit = {},
) {
    val radar = parkingRadarState.value
    var dismissed by remember { mutableStateOf(false) }

    LaunchedEffect(radar.shouldDisplay) {
        if (!radar.shouldDisplay) dismissed = false
    }

    val effectiveVisible = radar.shouldDisplay && !dismissed
    LaunchedEffect(effectiveVisible) {
        onVisibleChanged(effectiveVisible)
    }

    AnimatedVisibility(
        visible = effectiveVisible,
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
        val panelHeight = maxHeight
        val compact = maxWidth < 520.dp || panelHeight < 290.dp
        val calloutHorizontalPadding = 22.dp
        val calloutWidth = 136.dp
        val calloutLineEdgeMargin = 6.dp
        val frontCalloutBaseY = panelHeight * .245f
        val rearCalloutBaseY = panelHeight * .815f
        var frontCalloutWidthPx by remember { mutableIntStateOf(0) }
        var rearCalloutWidthPx by remember { mutableIntStateOf(0) }
        val cardShape = RoundedCornerShape(22.dp)
        val borderBrush = Brush.linearGradient(
            colors = listOf(
                PdcFarColor.copy(alpha = .52f),
                PdcFarColor.copy(alpha = .18f),
                PdcFarColor.copy(alpha = .46f),
            ),
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(PdcStageCenterBg, PdcStageDeepBg),
                    ),
                )
                .border(1.2.dp, borderBrush, cardShape),
        ) {
            BoxWithConstraints(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                val carHeightDp = (maxHeight * .44f).coerceAtMost(maxWidth * .38f)
                val carWidthDp = carHeightDp * TOP_DOWN_CAR_RATIO

                Canvas(Modifier.fillMaxSize()) {
                    val cx = size.width / 2f
                    val cy = size.height / 2f
                    val carH = carHeightDp.toPx()
                    val carW = carWidthDp.toPx()
                    val carTop = cy - carH / 2f
                    val carBottom = cy + carH / 2f

                    // Sonar halo enclosure matching the Audi MMI circular radar field
                    val innerRadarR = carH * .58f
                    val ringStep = carH * .078f
                    val outerRadarR = innerRadarR + ringStep * (ParkingRadarState.MAX_PROXIMITY_LEVEL - 1)
                    val sonarRingR = outerRadarR + 10.dp.toPx()

                    // Soft dark-cyan ambient pool inside the sonar ring
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(PdcFarColor.copy(alpha = .10f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = sonarRingR * 1.05f,
                        ),
                        radius = sonarRingR * 1.05f,
                        center = Offset(cx, cy),
                    )

                    // Outer crisp glowing sonar ring + fine inner dotted ring
                    drawCircle(
                        color = PdcFarColor.copy(alpha = .18f),
                        radius = sonarRingR,
                        center = Offset(cx, cy),
                        style = Stroke(4.dp.toPx()),
                    )
                    drawCircle(
                        color = PdcFarColor.copy(alpha = .58f),
                        radius = sonarRingR,
                        center = Offset(cx, cy),
                        style = Stroke(1.3.dp.toPx()),
                    )
                    drawCircle(
                        color = PdcFarColor.copy(alpha = .32f),
                        radius = sonarRingR - 6.dp.toPx(),
                        center = Offset(cx, cy),
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 5.dp.toPx())),
                        ),
                    )
                    // Cardinal micro-dots on left and right of sonar ring
                    drawCircle(PdcFarColor.copy(alpha = .65f), 2.dp.toPx(), Offset(cx - sonarRingR * .74f, cy))
                    drawCircle(PdcFarColor.copy(alpha = .65f), 2.dp.toPx(), Offset(cx + sonarRingR * .74f, cy))

                    // Subtle side-perimeter twin cyan arcs flanking the doors
                    val sideR1 = carW * .88f
                    val sideR2 = carW * 1.04f
                    val sideArcStroke = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round)
                    listOf(sideR1 to .42f, sideR2 to .24f).forEach { (r, alpha) ->
                        val topLeft = Offset(cx - r, cy - r)
                        val sz = Size(r * 2f, r * 2f)
                        drawArc(PdcFarColor.copy(alpha = alpha), 152f, 56f, false, topLeft, sz, style = sideArcStroke)
                        drawArc(PdcFarColor.copy(alpha = alpha), -28f, 56f, false, topLeft, sz, style = sideArcStroke)
                    }

                    // Soft drop shadow grounding the car
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Black.copy(alpha = .78f), Color.Transparent),
                            center = Offset(cx, cy),
                            radius = carH * .56f,
                        ),
                        topLeft = Offset(cx - carW * .66f, cy - carH * .54f),
                        size = Size(carW * 1.32f, carH * 1.08f),
                    )

                    // Front 4-sector × 6-ring concentric PDC dome centered around the car
                    drawWedgeRadarDome(
                        center = Offset(cx, cy),
                        levels = frontLevels,
                        startAngleDeg = -134f,
                        totalSweepDeg = 88f,
                        innerRadius = innerRadarR,
                        ringStep = ringStep,
                    )

                    // Rear 4-sector × 6-ring concentric PDC dome centered around the car
                    drawWedgeRadarDome(
                        center = Offset(cx, cy),
                        levels = rearLevels,
                        startAngleDeg = 134f,
                        totalSweepDeg = -88f,
                        innerRadius = innerRadarR,
                        ringStep = ringStep,
                    )

                    // Subtle curved steering trajectory preview
                    if (radar.steeringAngleSteps != 0) {
                        val steerRatio = (radar.steeringAngleSteps.toFloat() /
                            ParkingRadarState.MAX_STEERING_STEPS).coerceIn(-1f, 1f)
                        val baseY = if (radar.reverseActive) carBottom + 4.dp.toPx() else carTop - 4.dp.toPx()
                        val dirY = if (radar.reverseActive) 1f else -1f
                        val length = outerRadarR - carH * .50f
                        val bendX = steerRatio * carW * 1.05f
                        val trackHalf = carW * .34f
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
                                    colors = listOf(PdcFarColor.copy(alpha = .55f), PdcFarColor.copy(alpha = .08f)),
                                    start = start,
                                    end = end,
                                ),
                                style = Stroke(2.dp.toPx(), cap = StrokeCap.Round),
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

                // Precision Audi leader lines drawn above the car so the target rings sit crisply
                // on the exact center of the front and rear bumpers.
                if (!compact) {
                    Canvas(Modifier.fillMaxSize()) {
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val carH = carHeightDp.toPx()
                        val carW = carWidthDp.toPx()
                        val carTop = cy - carH / 2f
                        val carBottom = cy + carH / 2f

                        val frontLineColor = if (maxFrontLevel > 0) {
                            pdcRingColor(maxFrontLevel)
                        } else {
                            PdcFarColor.copy(alpha = .45f)
                        }
                        val edgeMarginPx = calloutLineEdgeMargin.toPx()
                        val slotWidthPx = calloutWidth.toPx()
                        val slotPaddingPx = calloutHorizontalPadding.toPx()
                        val frontBaseY = frontCalloutBaseY.toPx()
                        val frontCenterX = slotPaddingPx + slotWidthPx / 2f
                        val frontHalfW = if (frontCalloutWidthPx > 0) {
                            frontCalloutWidthPx / 2f
                        } else {
                            slotWidthPx * .38f
                        }
                        val frontStartX = (frontCenterX - frontHalfW - edgeMarginPx).coerceAtLeast(8.dp.toPx())
                        val frontElbowX = (cx - carW * .95f)
                            .coerceAtLeast(frontCenterX + frontHalfW + 10.dp.toPx())
                        val frontTarget = Offset(cx, carTop + 2.dp.toPx())
                        drawCalloutLeader(
                            start = Offset(frontStartX, frontBaseY),
                            elbow = Offset(frontElbowX, frontBaseY),
                            target = frontTarget,
                            color = frontLineColor,
                        )

                        val rearLineColor = if (maxRearLevel > 0) {
                            pdcRingColor(maxRearLevel)
                        } else {
                            PdcFarColor.copy(alpha = .45f)
                        }
                        val rearBaseY = rearCalloutBaseY.toPx()
                        val rearCenterX = size.width - slotPaddingPx - slotWidthPx / 2f
                        val rearHalfW = if (rearCalloutWidthPx > 0) {
                            rearCalloutWidthPx / 2f
                        } else {
                            slotWidthPx * .38f
                        }
                        val rearStartX = (rearCenterX + rearHalfW + edgeMarginPx)
                            .coerceAtMost(size.width - 8.dp.toPx())
                        val rearElbowX = (cx + carW * .95f)
                            .coerceAtMost(rearCenterX - rearHalfW - 10.dp.toPx())
                        val rearTarget = Offset(cx, carBottom - 2.dp.toPx())
                        drawCalloutLeader(
                            start = Offset(rearStartX, rearBaseY),
                            elbow = Offset(rearElbowX, rearBaseY),
                            target = rearTarget,
                            color = rearLineColor,
                        )
                    }
                }
            }

            // Quiet circular dismiss button top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(14.dp)
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = .06f))
                    .border(1.dp, PdcFarColor.copy(alpha = .34f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.pdc_close_description),
                    tint = Color.White.copy(alpha = .85f),
                    modifier = Modifier.size(16.dp),
                )
            }

            // Centered front & rear distance callouts resting directly on top of their leader lines
            if (!compact) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .height(frontCalloutBaseY)
                        .padding(start = calloutHorizontalPadding, bottom = 7.dp)
                        .width(calloutWidth),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    DistanceCallout(
                        label = stringResource(R.string.pdc_front_label).uppercase(locale),
                        closestCm = minFrontCm,
                        maxLevel = maxFrontLevel,
                        modifier = Modifier.onSizeChanged { frontCalloutWidthPx = it.width },
                    )
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .height(rearCalloutBaseY)
                        .padding(end = calloutHorizontalPadding, bottom = 7.dp)
                        .width(calloutWidth),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    DistanceCallout(
                        label = stringResource(R.string.pdc_rear_label).uppercase(locale),
                        closestCm = minRearCm,
                        maxLevel = maxRearLevel,
                        modifier = Modifier.onSizeChanged { rearCalloutWidthPx = it.width },
                    )
                }
            }
        }
    }
}

@Composable
private fun DistanceCallout(
    label: String,
    closestCm: Int?,
    maxLevel: Int,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    val accent = if (maxLevel > 0) pdcRingColor(maxLevel) else Color.White.copy(alpha = .52f)
    val valueText = closestCm?.let { stringResource(R.string.pdc_distance_cm, it) }
        ?: stringResource(R.string.pdc_clear, ParkingRadarState.MAX_RANGE_CM)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = .76f),
            fontSize = 11.sp,
            lineHeight = 12.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 1.1.sp,
            style = TightTextStyle,
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = valueText,
            color = if (maxLevel > 0) accent else Color.White.copy(alpha = .62f),
            fontSize = if (closestCm != null) 34.sp else 28.sp,
            lineHeight = if (closestCm != null) 34.sp else 28.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
            maxLines = 1,
            softWrap = false,
        )
    }
}

private fun DrawScope.drawCalloutLeader(
    start: Offset,
    elbow: Offset,
    target: Offset,
    color: Color,
) {
    val path = Path().apply {
        moveTo(start.x, start.y)
        lineTo(elbow.x, elbow.y)
        lineTo(target.x, target.y)
    }
    // Soft luminous glow under the callout line
    drawPath(
        path = path,
        color = color.copy(alpha = .26f),
        style = Stroke(width = 6.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawPath(
        path = path,
        color = color.copy(alpha = .94f),
        style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    // Target ring dot on the center of the bumper
    drawCircle(color = color.copy(alpha = .32f), radius = 7.dp.toPx(), center = target)
    drawCircle(color = PdcStageDeepBg, radius = 3.8.dp.toPx(), center = target)
    drawCircle(color = color, radius = 3.8.dp.toPx(), center = target, style = Stroke(2.dp.toPx()))
}

private fun DrawScope.drawWedgeRadarDome(
    center: Offset,
    levels: List<Int>,
    startAngleDeg: Float,
    totalSweepDeg: Float,
    innerRadius: Float,
    ringStep: Float,
) {
    val sectorCount = levels.size.coerceAtLeast(1)
    val sectorStep = totalSweepDeg / sectorCount
    val gapDeg = if (totalSweepDeg >= 0f) 3.4f else -3.4f
    val arcSweep = sectorStep - gapDeg
    val coreWidth = (ringStep * .60f).coerceIn(4.dp.toPx(), 8.5.dp.toPx())
    val coreStroke = Stroke(width = coreWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val glowStroke = Stroke(width = coreWidth * 2.1f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val highlightStroke = Stroke(width = coreWidth * .32f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val inactiveColor = Color.White.copy(alpha = .085f)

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
                // Soft outer neon bloom
                drawArc(
                    color = color.copy(alpha = .26f),
                    startAngle = sectorStart,
                    sweepAngle = arcSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = glowStroke,
                )
                // Vibrant solid core bar
                drawArc(
                    color = color,
                    startAngle = sectorStart,
                    sweepAngle = arcSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = coreStroke,
                )
                // Subtle specular inner core highlight for glass/LED depth
                drawArc(
                    color = Color.White.copy(alpha = .32f),
                    startAngle = sectorStart,
                    sweepAngle = arcSweep,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = highlightStroke,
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
