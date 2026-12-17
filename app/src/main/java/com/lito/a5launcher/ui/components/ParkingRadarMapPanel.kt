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
import androidx.compose.ui.graphics.PathEffect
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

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
    val closestFrontSector = remember(frontLevels) {
        frontLevels.indices.maxByOrNull { frontLevels[it] }?.takeIf { frontLevels[it] > 0 }
    }
    val closestRearSector = remember(rearLevels) {
        rearLevels.indices.maxByOrNull { rearLevels[it] }?.takeIf { rearLevels[it] > 0 }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(tokens.background)
            .padding(contentPadding)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val panelHeight = maxHeight
        val compact = maxWidth < 520.dp || panelHeight < 290.dp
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

                    // Precision Audi leader callout lines pointing to front & rear bumpers / closest arc
                    if (!compact) {
                        val frontLineColor = if (maxFrontLevel > 0) {
                            pdcRingColor(maxFrontLevel)
                        } else {
                            PdcFarColor.copy(alpha = .42f)
                        }
                        val frontTargetAngleDeg = when (closestFrontSector) {
                            0 -> -123f
                            1 -> -101f
                            2 -> -79f
                            3 -> -57f
                            else -> -104f
                        }
                        val frontTargetR = if (maxFrontLevel > 0) {
                            val ringIdx = (ParkingRadarState.MAX_PROXIMITY_LEVEL - maxFrontLevel).coerceIn(0, 5)
                            innerRadarR + ringIdx * ringStep
                        } else {
                            carH * .50f
                        }
                        val frontTarget = pointOnCircle(cx, cy, frontTargetR, frontTargetAngleDeg)
                        val frontStartY = size.height * .275f
                        val frontElbow = Offset(
                            x = (cx - sonarRingR * .34f).coerceAtMost(frontTarget.x - 16.dp.toPx()),
                            y = frontStartY,
                        )
                        drawCalloutLeader(
                            start = Offset(size.width * .19f, frontStartY),
                            elbow = frontElbow,
                            target = frontTarget,
                            color = frontLineColor,
                        )

                        val rearLineColor = if (maxRearLevel > 0) {
                            pdcRingColor(maxRearLevel)
                        } else {
                            PdcFarColor.copy(alpha = .42f)
                        }
                        val rearTargetAngleDeg = when (closestRearSector) {
                            0 -> 123f
                            1 -> 101f
                            2 -> 79f
                            3 -> 57f
                            else -> 76f
                        }
                        val rearTargetR = if (maxRearLevel > 0) {
                            val ringIdx = (ParkingRadarState.MAX_PROXIMITY_LEVEL - maxRearLevel).coerceIn(0, 5)
                            innerRadarR + ringIdx * ringStep
                        } else {
                            carH * .50f
                        }
                        val rearTarget = pointOnCircle(cx, cy, rearTargetR, rearTargetAngleDeg)
                        val rearStartY = size.height * .665f
                        val rearElbow = Offset(
                            x = (cx + sonarRingR * .34f).coerceAtLeast(rearTarget.x + 16.dp.toPx()),
                            y = rearStartY,
                        )
                        drawCalloutLeader(
                            start = Offset(size.width * .80f, rearStartY),
                            elbow = rearElbow,
                            target = rearTarget,
                            color = rearLineColor,
                        )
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

            // Anchored front & rear distance callouts aligned with the leader lines
            if (!compact) {
                DistanceCallout(
                    label = stringResource(R.string.pdc_front_label).uppercase(locale),
                    closestCm = minFrontCm,
                    maxLevel = maxFrontLevel,
                    alignEnd = false,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(start = 28.dp, top = panelHeight * .185f),
                )

                DistanceCallout(
                    label = stringResource(R.string.pdc_rear_label).uppercase(locale),
                    closestCm = minRearCm,
                    maxLevel = maxRearLevel,
                    alignEnd = true,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = 28.dp, top = panelHeight * .575f),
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
    val accent = if (maxLevel > 0) pdcRingColor(maxLevel) else Color.White.copy(alpha = .52f)
    val valueText = closestCm?.let { stringResource(R.string.pdc_distance_cm, it) }
        ?: stringResource(R.string.pdc_clear)

    Column(
        modifier = modifier,
        horizontalAlignment = if (alignEnd) Alignment.End else Alignment.Start,
    ) {
        Text(
            text = label,
            color = Color.White.copy(alpha = .76f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.labelFamily,
            letterSpacing = 1.1.sp,
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = valueText,
            color = if (maxLevel > 0) accent else Color.White.copy(alpha = .62f),
            fontSize = if (closestCm != null) 34.sp else 20.sp,
            lineHeight = if (closestCm != null) 34.sp else 20.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
        )
    }
}

private fun pointOnCircle(cx: Float, cy: Float, radius: Float, angleDeg: Float): Offset {
    val rad = angleDeg * PI / 180.0
    return Offset(
        x = cx + (cos(rad) * radius).toFloat(),
        y = cy + (sin(rad) * radius).toFloat(),
    )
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
        color = color.copy(alpha = .24f),
        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    drawPath(
        path = path,
        color = color.copy(alpha = .92f),
        style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    // Target ring dot on the bumper / closest active sensor
    drawCircle(color = color.copy(alpha = .28f), radius = 6.dp.toPx(), center = target)
    drawCircle(color = PdcStageDeepBg, radius = 3.2.dp.toPx(), center = target)
    drawCircle(color = color, radius = 3.2.dp.toPx(), center = target, style = Stroke(1.5.dp.toPx()))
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
