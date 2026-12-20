package com.lito.a5launcher.ui.components

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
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
import com.lito.a5launcher.model.ClimateAirflow
import com.lito.a5launcher.model.ClimateTemperature
import com.lito.a5launcher.model.VehicleClimateState
import com.lito.a5launcher.ui.home.LocalHomeTokens
import com.lito.a5launcher.ui.home.TightTextStyle
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.delay

internal const val CLIMATE_PANEL_AUTO_HIDE_MS = 5_000L
private const val MAX_FAN_SEGMENTS = 12
private const val CABIN_ASPECT_RATIO = 713f / 542f

private val StageDeepBg = Color(0xFF04070D)
private val StageCenterBg = Color(0xFF0A1420)
private val ClimateIceBlue = Color(0xFF2EE8FF)
private val ClimateCoolBlue = Color(0xFF38D4FF)
private val ClimateWarmAmber = Color(0xFFFF9248)
private val ClimateHotCoral = Color(0xFFFF5942)

internal fun climateAccentColor(temperature: ClimateTemperature?, powerOn: Boolean): Color {
    if (!powerOn) return Color(0xFF7B8596)
    return when (temperature) {
        ClimateTemperature.Lo -> ClimateIceBlue
        ClimateTemperature.Hi -> ClimateHotCoral
        is ClimateTemperature.Celsius -> when {
            temperature.value <= 19.5 -> ClimateIceBlue
            temperature.value <= 22.0 -> ClimateCoolBlue
            temperature.value <= 24.5 -> ClimateWarmAmber
            else -> ClimateHotCoral
        }
        null -> ClimateIceBlue
    }
}

/**
 * Leaf host reading [climateState] inside the map overlay slot so climate
 * adjustments never recompose the surrounding dashboard or gauges.
 */
@Composable
internal fun ClimateMapOverlayHost(
    climateState: State<VehicleClimateState>,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
    onVisibilityChanged: ((visible: Boolean, sequence: Long, powerOn: Boolean, reason: String) -> Unit)? = null,
) {
    val climate = climateState.value
    var visible by remember { mutableStateOf(false) }
    var dismissedSequence by remember { mutableLongStateOf(0L) }

    LaunchedEffect(climate.interactionSequence, climate.powerOn) {
        val ageMs = if (climate.updatedAtElapsedMs > 0L) {
            (SystemClock.elapsedRealtime() - climate.updatedAtElapsedMs).coerceAtLeast(0L)
        } else {
            0L
        }
        if (
            !climate.powerOn ||
            climate.interactionSequence <= 0L ||
            climate.interactionSequence == dismissedSequence ||
            ageMs >= CLIMATE_PANEL_AUTO_HIDE_MS
        ) {
            if (visible) {
                visible = false
                onVisibilityChanged?.invoke(
                    false,
                    climate.interactionSequence,
                    climate.powerOn,
                    "power_off_or_ineligible",
                )
            }
            return@LaunchedEffect
        }
        visible = true
        onVisibilityChanged?.invoke(
            true,
            climate.interactionSequence,
            climate.powerOn,
            "sequence_trigger",
        )
        delay(CLIMATE_PANEL_AUTO_HIDE_MS - ageMs)
        visible = false
        onVisibilityChanged?.invoke(
            false,
            climate.interactionSequence,
            climate.powerOn,
            "auto_hide",
        )
    }

    AnimatedVisibility(
        visible = visible && climate.available && climate.powerOn,
        enter = fadeIn(tween(160)),
        exit = fadeOut(tween(220)),
        modifier = modifier,
    ) {
        ClimateMapPanel(
            climate = climate,
            onClose = {
                dismissedSequence = climate.interactionSequence
                visible = false
                onVisibilityChanged?.invoke(
                    false,
                    climate.interactionSequence,
                    climate.powerOn,
                    "user_close",
                )
            },
            contentPadding = contentPadding,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal fun VehicleClimateState.panelAirflow(): ClimateAirflow {
    if (!powerOn) return ClimateAirflow()
    val zone = if (leftAirflow.anyDirection) leftAirflow else rightAirflow
    // AUTO can arrive together with the outlets currently selected by the controller.
    return if (zone.auto) ClimateAirflow(auto = true) else zone
}

/** Single-zone Audi Virtual Cockpit climate stage replacing the map area. */
@Composable
internal fun ClimateMapPanel(
    climate: VehicleClimateState,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    if (LocalOnBackPressedDispatcherOwner.current != null) {
        BackHandler(onBack = onClose)
    }
    val tokens = LocalHomeTokens.current
    val locale = LocalConfiguration.current.locales[0]

    val temperature = climate.leftTemp ?: climate.rightTemp
    val airflow = climate.panelAirflow()
    val fanSpeed = (climate.leftFanSpeed ?: climate.rightFanSpeed ?: 0).coerceIn(0, MAX_FAN_SEGMENTS)
    val fanAuto = climate.powerOn && (climate.leftFanAuto || climate.rightFanAuto)
    val accent = climateAccentColor(temperature, climate.powerOn)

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
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        val compact = maxWidth < 560.dp || maxHeight < 290.dp
        val cardShape = RoundedCornerShape(22.dp)
        val borderBrush = Brush.linearGradient(
            colors = listOf(
                accent.copy(alpha = if (climate.powerOn) .72f else .28f),
                accent.copy(alpha = if (climate.powerOn) .22f else .12f),
                accent.copy(alpha = if (climate.powerOn) .60f else .24f),
            ),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .clip(cardShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(StageCenterBg, StageDeepBg),
                    ),
                )
                .drawBehind {
                    drawClimateStageAtmosphere(accent = accent, powerOn = climate.powerOn)
                }
                .border(1.25.dp, borderBrush, cardShape),
        ) {
            val cardWidth = maxWidth
            val cardHeight = maxHeight
            val leftColWidth = cardWidth * .37f
            val rightZoneWidth = cardWidth - leftColWidth

            // Full-bleed cabin cutaway vertically centered and anchored to the right edge so the
            // sport seat continues cleanly off-frame instead of floating as a cutout inside the card.
            val cabinHeight = (cardHeight * if (compact) .60f else .64f)
                .coerceAtMost(cardWidth * .52f)
            val cabinWidth = cabinHeight * CABIN_ASPECT_RATIO
            val rightBleed = cabinWidth * .04f
            val cabinVisualBottom = (cardHeight + cabinHeight * .88f) / 2f
            val bottomZoneHeight = (cardHeight - cabinVisualBottom)
                .coerceAtLeast(if (compact) 46.dp else 64.dp)
            CabinAirflowStage(
                airflow = airflow,
                powerOn = climate.powerOn,
                accent = accent,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = rightBleed)
                    .size(width = cabinWidth, height = cabinHeight),
            )

            if (airflow.auto) {
                Box(
                    modifier = Modifier.align(Alignment.TopEnd)
                        .width(rightZoneWidth)
                        .height((cardHeight - cabinHeight) / 2),
                    contentAlignment = Alignment.Center,
                ) {
                    ClimateModePill(
                        label = stringResource(R.string.climate_badge_auto),
                        accent = accent,
                        highlighted = true,
                        compact = compact,
                    )
                }
            }

            // Left block (37%): centered temperature, glowing divider, pill fan bar,
            // left-aligned fan icon, centered speed number, right-aligned compact "A" auto indicator
            Column(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .width(leftColWidth)
                    .fillMaxHeight()
                    .padding(
                        start = if (compact) 14.dp else 20.dp,
                        end = if (compact) 4.dp else 8.dp,
                    ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val tempText = if (!climate.powerOn) {
                    stringResource(R.string.climate_badge_off)
                } else {
                    temperature?.format(locale) ?: "—"
                }
                Text(
                    text = tempText,
                    color = if (climate.powerOn) Color.White else Color.White.copy(alpha = .45f),
                    fontSize = if (compact) 52.sp else 74.sp,
                    lineHeight = if (compact) 52.sp else 74.sp,
                    fontWeight = FontWeight.Medium,
                    fontFamily = tokens.numberFamily,
                    style = TightTextStyle,
                    maxLines = 1,
                )

                Spacer(Modifier.height(if (compact) 12.dp else 18.dp))

                // Luminous tapered divider under temperature
                Box(
                    modifier = Modifier
                        .fillMaxWidth(.76f)
                        .height(2.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    accent.copy(alpha = if (climate.powerOn) .85f else .25f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                Spacer(Modifier.height(if (compact) 16.dp else 22.dp))

                // Pill-enclosed 12-segment skewed velocity bar
                FanSpeedCapsuleBar(
                    level = if (climate.powerOn) fanSpeed else 0,
                    accentColor = accent,
                    modifier = Modifier
                        .fillMaxWidth(.92f)
                        .height(if (compact) 28.dp else 34.dp),
                )

                Spacer(Modifier.height(if (compact) 14.dp else 20.dp))

                // Fan icon aligned left, fan speed centered, compact circular "A" auto badge aligned right
                Box(
                    modifier = Modifier.fillMaxWidth(.92f),
                ) {
                    val badgeSize = if (compact) 34.dp else 40.dp
                    ClimateFanBadge(
                        color = if (climate.powerOn) accent else Color.White.copy(alpha = .32f),
                        active = climate.powerOn,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .size(badgeSize),
                    )

                    Text(
                        text = when {
                            !climate.powerOn -> "0"
                            fanAuto && fanSpeed == 0 -> stringResource(R.string.climate_badge_auto)
                            else -> fanSpeed.toString()
                        },
                        color = if (climate.powerOn) Color.White else Color.White.copy(alpha = .45f),
                        fontSize = if (compact) 30.sp else 38.sp,
                        lineHeight = if (compact) 30.sp else 38.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = tokens.numberFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                        modifier = Modifier.align(Alignment.Center),
                    )

                    if (fanAuto && fanSpeed > 0) {
                        ClimateAutoBadge(
                            accent = accent,
                            compact = compact,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(badgeSize),
                        )
                    }
                }
            }

            // Bottom-right mode strip vertically centered between the cabin illustration and bottom edge
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .width(rightZoneWidth)
                    .height(bottomZoneHeight),
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(.76f)
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    accent.copy(alpha = if (climate.powerOn) .48f else .14f),
                                    Color.Transparent,
                                ),
                            ),
                        ),
                )

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = 1.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    ClimateRightModeStrip(
                        climate = climate,
                        accent = accent,
                        compact = compact,
                    )
                }
            }

            // Quiet circular dismiss control floating top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(StageDeepBg.copy(alpha = .58f))
                    .border(1.dp, accent.copy(alpha = .42f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.climate_close_description),
                    tint = Color.White.copy(alpha = .85f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun DrawScope.drawClimateStageAtmosphere(accent: Color, powerOn: Boolean) {
    val alphaScale = if (powerOn) 1f else .30f
    // Upper-left luminous ambient wash
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = .22f * alphaScale), Color.Transparent),
            center = Offset(size.width * .12f, size.height * .08f),
            radius = size.maxDimension * .46f,
        ),
        radius = size.maxDimension * .46f,
        center = Offset(size.width * .12f, size.height * .08f),
    )
    // Lower-right subtle cabin backlight glow
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = .16f * alphaScale), Color.Transparent),
            center = Offset(size.width * .82f, size.height * .72f),
            radius = size.maxDimension * .40f,
        ),
        radius = size.maxDimension * .40f,
        center = Offset(size.width * .82f, size.height * .72f),
    )
    // Upper sweeping cyan horizon curve
    val topSweep = Path().apply {
        moveTo(0f, size.height * .24f)
        quadraticTo(size.width * .28f, size.height * .16f, size.width * .56f, 0f)
    }
    drawPath(
        path = topSweep,
        brush = Brush.horizontalGradient(
            colors = listOf(
                accent.copy(alpha = .05f * alphaScale),
                accent.copy(alpha = .48f * alphaScale),
                Color.Transparent,
            ),
            endX = size.width * .56f,
        ),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
    )
    // Subtle lower-right sweeping rim light
    val bottomSweep = Path().apply {
        moveTo(size.width * .52f, size.height)
        quadraticTo(size.width * .86f, size.height * .94f, size.width, size.height * .62f)
    }
    drawPath(
        path = bottomSweep,
        brush = Brush.linearGradient(
            colors = listOf(Color.Transparent, accent.copy(alpha = .40f * alphaScale), Color.Transparent),
            start = Offset(size.width * .52f, size.height),
            end = Offset(size.width, size.height * .62f),
        ),
        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round),
    )
}

@Composable
private fun CabinAirflowStage(
    airflow: ClimateAirflow,
    powerOn: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        // Subtle cyan rim backlight behind the driver & seat
        Canvas(Modifier.fillMaxSize()) {
            if (powerOn) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = .15f), Color.Transparent),
                        center = Offset(size.width * .62f, size.height * .48f),
                        radius = size.minDimension * .55f,
                    ),
                    radius = size.minDimension * .55f,
                    center = Offset(size.width * .62f, size.height * .48f),
                )
            }
        }

        Image(
            painter = painterResource(R.drawable.audi_a5_climate_cabin),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alpha = if (powerOn) .95f else .40f,
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun pt(fx: Float, fy: Float) = Offset(w * fx, h * fy)

            val showUp = airflow.up
            val showFront = airflow.front
            val showDown = airflow.down
            val hintColor = Color.White.copy(alpha = if (powerOn) .07f else .03f)

            // 1. Arriba (top dash defroster vent)
            drawAirflowRibbon(
                start = pt(.10f, .29f),
                control = pt(.23f, .16f),
                end = pt(.42f, .06f),
                color = if (showUp) accent else hintColor,
                active = showUp,
            )
            if (showUp) {
                drawAirflowRibbon(
                    start = pt(.15f, .31f),
                    control = pt(.29f, .20f),
                    end = pt(.47f, .12f),
                    color = accent.copy(alpha = .82f),
                    active = true,
                    scale = .82f,
                )
            }

            // 2. De frente (center dash vent toward driver)
            drawAirflowRibbon(
                start = pt(.18f, .40f),
                control = pt(.39f, .37f),
                end = pt(.62f, .30f),
                color = if (showFront) accent else hintColor,
                active = showFront,
            )
            if (showFront) {
                drawAirflowRibbon(
                    start = pt(.18f, .44f),
                    control = pt(.39f, .43f),
                    end = pt(.60f, .39f),
                    color = accent.copy(alpha = .82f),
                    active = true,
                    scale = .82f,
                )
            }

            // 3. Abajo (footwell vent toward pedals)
            drawAirflowRibbon(
                start = pt(.14f, .62f),
                control = pt(.18f, .73f),
                end = pt(.14f, .86f),
                color = if (showDown) accent else hintColor,
                active = showDown,
            )
            if (showDown) {
                drawAirflowRibbon(
                    start = pt(.18f, .61f),
                    control = pt(.25f, .70f),
                    end = pt(.27f, .81f),
                    color = accent.copy(alpha = .82f),
                    active = true,
                    scale = .82f,
                )
            }
        }
    }
}

private fun DrawScope.drawAirflowRibbon(
    start: Offset,
    control: Offset,
    end: Offset,
    color: Color,
    active: Boolean,
    scale: Float = 1f,
) {
    val path = Path().apply {
        moveTo(start.x, start.y)
        quadraticTo(control.x, control.y, end.x, end.y)
    }
    val coreWidth = (2.9.dp.toPx() * scale).coerceAtLeast(1.6.dp.toPx())
    if (active) {
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(color.copy(alpha = .08f), color.copy(alpha = .40f), color.copy(alpha = .50f)),
                start = start,
                end = end,
            ),
            style = Stroke(width = coreWidth * 4.0f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(color.copy(alpha = .28f), color, Color.White.copy(alpha = .95f)),
                start = start,
                end = end,
            ),
            style = Stroke(width = coreWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    } else {
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = coreWidth * .65f, cap = StrokeCap.Round),
        )
    }

    val dx = end.x - control.x
    val dy = end.y - control.y
    val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    val headLen = 9.5.dp.toPx() * scale
    val wing = 5.4.dp.toPx() * scale
    val tip = Path().apply {
        moveTo(end.x - ux * headLen - uy * wing, end.y - uy * headLen + ux * wing)
        lineTo(end.x, end.y)
        lineTo(end.x - ux * headLen + uy * wing, end.y - uy * headLen - ux * wing)
    }
    drawPath(
        path = tip,
        color = if (active) Color.White.copy(alpha = .95f) else color,
        style = Stroke(width = coreWidth * .95f, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

@Composable
private fun ClimateRightModeStrip(
    climate: VehicleClimateState,
    accent: Color,
    compact: Boolean,
) {
    val modes = buildList {
        if (!climate.powerOn) {
            add(stringResource(R.string.climate_badge_off) to false)
        } else {
            if (climate.acOn) add(stringResource(R.string.climate_badge_ac) to true)
            if (climate.eco) add(stringResource(R.string.climate_badge_eco) to true)
            if (climate.frontDefrost) add(stringResource(R.string.climate_badge_front_defrost) to true)
            if (climate.rearDefrost) add(stringResource(R.string.climate_badge_rear_defrost) to true)
            if (climate.recircOn) add(stringResource(R.string.climate_badge_recirc) to true)
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth().height(if (compact) 32.dp else 38.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        modes.forEach { (label, highlighted) ->
            ClimateModePill(
                label = label,
                accent = accent,
                highlighted = highlighted,
                compact = compact,
            )
        }
    }
}

@Composable
private fun ClimateModePill(
    label: String,
    accent: Color,
    highlighted: Boolean,
    compact: Boolean,
) {
    val shape = RoundedCornerShape(999.dp)
    val rim = if (highlighted) accent.copy(alpha = .78f) else Color.White.copy(alpha = .24f)
    val fill = if (highlighted) accent.copy(alpha = .14f) else Color.White.copy(alpha = .06f)
    val textColor = if (highlighted) Color.White else Color.White.copy(alpha = .58f)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(fill)
            .border(1.2.dp, rim, shape)
            .padding(
                horizontal = if (compact) 16.dp else 22.dp,
                vertical = if (compact) 6.dp else 9.dp,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = if (compact) 12.sp else 14.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.0.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun FanSpeedCapsuleBar(
    level: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val capsuleShape = RoundedCornerShape(999.dp)
    Box(
        modifier = modifier
            .clip(capsuleShape)
            .background(Color.White.copy(alpha = .04f))
            .border(1.dp, accentColor.copy(alpha = .32f), capsuleShape)
            .padding(horizontal = 10.dp, vertical = 7.dp),
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val gap = 4.dp.toPx()
            val slant = size.height * .24f
            val totalSlant = slant
            val segWidth = ((size.width - totalSlant - gap * (MAX_FAN_SEGMENTS - 1)) / MAX_FAN_SEGMENTS)
                .coerceAtLeast(3.dp.toPx())
            val h = size.height
            val inactiveColor = Color.White.copy(alpha = .16f)

            for (index in 0 until MAX_FAN_SEGMENTS) {
                val left = index * (segWidth + gap)
                val segPath = Path().apply {
                    moveTo(left + slant, 0f)
                    lineTo(left + slant + segWidth, 0f)
                    lineTo(left + segWidth, h)
                    lineTo(left, h)
                    close()
                }
                val lit = index < level
                if (lit) {
                    // Subtle luminous glow behind active segment
                    drawPath(
                        path = segPath,
                        color = accentColor.copy(alpha = .32f),
                        style = Stroke(width = 4.dp.toPx(), join = StrokeJoin.Round),
                    )
                    drawPath(
                        path = segPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color.White.copy(alpha = .92f), accentColor),
                        ),
                    )
                } else {
                    drawPath(path = segPath, color = inactiveColor)
                }
            }
        }
    }
}

@Composable
private fun ClimateAutoBadge(
    accent: Color,
    compact: Boolean,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalHomeTokens.current
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = .24f), accent.copy(alpha = .08f)),
                ),
            )
            .border(1.5.dp, accent.copy(alpha = .78f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "A",
            color = Color.White,
            fontSize = if (compact) 15.sp else 18.sp,
            lineHeight = if (compact) 15.sp else 18.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = tokens.numberFamily,
            style = TightTextStyle,
            maxLines = 1,
        )
    }
}

@Composable
private fun ClimateFanBadge(
    color: Color,
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val outerR = size.minDimension * .47f

        if (active) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(color.copy(alpha = .24f), Color.Transparent),
                    center = Offset(cx, cy),
                    radius = outerR * 1.15f,
                ),
                radius = outerR * 1.15f,
                center = Offset(cx, cy),
            )
        }
        drawCircle(
            color = color.copy(alpha = if (active) .75f else .30f),
            radius = outerR,
            center = Offset(cx, cy),
            style = Stroke(1.5.dp.toPx()),
        )
        // Three sculpted teardrop fan blades
        val bladeR = outerR * .54f
        val hubR = outerR * .16f
        for (i in 0 until 3) {
            val angle = (i * 120.0 - 90.0) * PI / 180.0
            val tipX = cx + (cos(angle) * bladeR).toFloat()
            val tipY = cy + (sin(angle) * bladeR).toFloat()
            val perpAngle = angle + PI / 2.0
            val side = outerR * .24f
            val path = Path().apply {
                moveTo(cx, cy)
                quadraticTo(
                    cx + (cos(angle) * bladeR * .55 + cos(perpAngle) * side).toFloat(),
                    cy + (sin(angle) * bladeR * .55 + sin(perpAngle) * side).toFloat(),
                    tipX,
                    tipY,
                )
                quadraticTo(
                    cx + (cos(angle) * bladeR * .55 - cos(perpAngle) * side * .55).toFloat(),
                    cy + (sin(angle) * bladeR * .55 - sin(perpAngle) * side * .55).toFloat(),
                    cx,
                    cy,
                )
                close()
            }
            drawPath(path, color = color)
        }
        drawCircle(color = StageDeepBg, radius = hubR * .55f, center = Offset(cx, cy))
        drawCircle(color = color, radius = hubR, center = Offset(cx, cy), style = Stroke(1.3.dp.toPx()))
    }
}
