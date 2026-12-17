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
private const val CABIN_ASPECT_RATIO = 817f / 590f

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
 * Single-zone Audi Virtual Cockpit climate stage replacing the map area.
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

    val temperature = climate.leftTemp ?: climate.rightTemp
    val airflow = if (climate.leftAirflow.anyDirection) climate.leftAirflow else climate.rightAirflow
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

        Box(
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
                .border(1.25.dp, borderBrush, cardShape)
                .padding(
                    start = if (compact) 12.dp else 16.dp,
                    end = if (compact) 8.dp else 10.dp,
                    top = if (compact) 6.dp else 8.dp,
                    bottom = if (compact) 6.dp else 10.dp,
                ),
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(if (compact) 4.dp else 6.dp),
            ) {
                // Left block (34%): centered temperature, glowing divider, pill fan bar, large fan speed + AUTO below
                Column(
                    modifier = Modifier
                        .weight(.34f)
                        .fillMaxHeight(),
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
                        fontSize = if (compact) 52.sp else 72.sp,
                        lineHeight = if (compact) 52.sp else 72.sp,
                        fontWeight = FontWeight.Medium,
                        fontFamily = tokens.numberFamily,
                        style = TightTextStyle,
                        maxLines = 1,
                    )

                    Spacer(Modifier.height(if (compact) 12.dp else 18.dp))

                    // Luminous tapered divider under temperature
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(.78f)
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
                            .fillMaxWidth(.94f)
                            .height(if (compact) 28.dp else 34.dp),
                    )

                    Spacer(Modifier.height(if (compact) 14.dp else 20.dp))

                    // Large fan icon, speed number and AUTO pill centered below the bar
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 10.dp else 12.dp),
                    ) {
                        ClimateFanBadge(
                            color = if (climate.powerOn) accent else Color.White.copy(alpha = .32f),
                            active = climate.powerOn,
                            modifier = Modifier.size(if (compact) 34.dp else 40.dp),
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
                        )

                        if (fanAuto && fanSpeed > 0) {
                            ClimateModePill(
                                label = stringResource(R.string.climate_badge_auto),
                                accent = accent,
                                highlighted = true,
                                compact = compact,
                            )
                        }
                    }
                }

                // Right block (66%): generous cabin cutaway with luminous airflow + centered mode pills underneath
                Column(
                    modifier = Modifier
                        .weight(.66f)
                        .fillMaxHeight(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        val fitWidth = minOf(maxWidth, maxHeight * CABIN_ASPECT_RATIO)
                        val fitHeight = fitWidth / CABIN_ASPECT_RATIO
                        CabinAirflowStage(
                            airflow = airflow,
                            powerOn = climate.powerOn,
                            accent = accent,
                            modifier = Modifier.size(width = fitWidth, height = fitHeight),
                        )
                    }

                    Spacer(Modifier.height(if (compact) 2.dp else 4.dp))

                    // Subtle glowing floor accent line separating the cabin from the mode pills
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(.82f)
                            .height(1.dp)
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        Color.Transparent,
                                        accent.copy(alpha = if (climate.powerOn) .52f else .16f),
                                        Color.Transparent,
                                    ),
                                ),
                            ),
                    )

                    Spacer(Modifier.height(if (compact) 4.dp else 6.dp))

                    // Active climate mode pills centered under the right block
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
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = .06f))
                    .border(1.dp, accent.copy(alpha = .38f), CircleShape)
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

            val showUp = powerOn && (airflow.up || (airflow.auto && !airflow.front && !airflow.down))
            val showFront = powerOn && (airflow.front || (airflow.auto && !airflow.up && !airflow.down))
            val showDown = powerOn && (airflow.down || (airflow.auto && !airflow.up && !airflow.front))
            val hintColor = Color.White.copy(alpha = if (powerOn) .07f else .03f)

            // 1. Arriba (windshield defroster)
            drawAirflowRibbon(
                start = pt(.20f, .36f),
                control = pt(.31f, .24f),
                end = pt(.48f, .14f),
                color = if (showUp) accent else hintColor,
                active = showUp,
            )
            if (showUp) {
                drawAirflowRibbon(
                    start = pt(.24f, .37f),
                    control = pt(.36f, .27f),
                    end = pt(.52f, .19f),
                    color = accent.copy(alpha = .82f),
                    active = true,
                    scale = .82f,
                )
            }

            // 2. De frente (center dash vent toward driver)
            drawAirflowRibbon(
                start = pt(.28f, .44f),
                control = pt(.45f, .41f),
                end = pt(.64f, .34f),
                color = if (showFront) accent else hintColor,
                active = showFront,
            )
            if (showFront) {
                drawAirflowRibbon(
                    start = pt(.28f, .48f),
                    control = pt(.45f, .46f),
                    end = pt(.62f, .42f),
                    color = accent.copy(alpha = .82f),
                    active = true,
                    scale = .82f,
                )
            }

            // 3. Abajo (footwell vent toward pedals)
            drawAirflowRibbon(
                start = pt(.23f, .64f),
                control = pt(.27f, .74f),
                end = pt(.23f, .86f),
                color = if (showDown) accent else hintColor,
                active = showDown,
            )
            if (showDown) {
                drawAirflowRibbon(
                    start = pt(.27f, .63f),
                    control = pt(.33f, .71f),
                    end = pt(.34f, .81f),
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
