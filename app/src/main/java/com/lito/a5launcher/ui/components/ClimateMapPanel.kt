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
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.text.style.TextOverflow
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
private const val CABIN_ASPECT_RATIO = 817f / 590f

private val StageDeepBg = Color(0xFF07090E)
private val StageCenterBg = Color(0xFF0D121B)
private val StageBorder = Color(0x2EFFFFFF)
private val ClimateIceBlue = Color(0xFF38E1FF)
private val ClimateCoolBlue = Color(0xFF56C8FF)
private val ClimateWarmAmber = Color(0xFFFF8A4C)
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
        val cardShape = RoundedCornerShape(20.dp)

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
                    // Subtle temperature-reactive ambient aura behind the left readout & cabin vents.
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accent.copy(alpha = if (climate.powerOn) .18f else .06f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * .26f, size.height * .46f),
                            radius = size.minDimension * .62f,
                        ),
                        radius = size.minDimension * .62f,
                        center = Offset(size.width * .26f, size.height * .46f),
                    )
                }
                .border(1.dp, StageBorder, cardShape)
                .padding(horizontal = if (compact) 16.dp else 26.dp, vertical = if (compact) 12.dp else 18.dp),
        ) {
            // Main 2-column Audi HMI stage + clean bottom status dock
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 22.dp),
                ) {
                    // Left: Sculptural Temperature Hero + Fan Velocity
                    Column(
                        modifier = Modifier
                            .weight(.40f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.Start,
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
                            fontSize = if (compact) 54.sp else 74.sp,
                            lineHeight = if (compact) 54.sp else 74.sp,
                            fontWeight = FontWeight.Medium,
                            fontFamily = tokens.numberFamily,
                            style = TightTextStyle,
                            maxLines = 1,
                        )

                        Spacer(Modifier.height(if (compact) 14.dp else 22.dp))

                        // Fan velocity cluster
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            ClimateFanGlyph(
                                color = if (climate.powerOn) accent else Color.White.copy(alpha = .32f),
                                modifier = Modifier.size(if (compact) 20.dp else 24.dp),
                            )
                            Text(
                                text = when {
                                    !climate.powerOn -> "0"
                                    fanAuto && fanSpeed == 0 -> stringResource(R.string.climate_badge_auto)
                                    else -> fanSpeed.toString()
                                },
                                color = if (climate.powerOn) Color.White else Color.White.copy(alpha = .42f),
                                fontSize = if (compact) 20.sp else 24.sp,
                                lineHeight = if (compact) 20.sp else 24.sp,
                                fontWeight = FontWeight.Medium,
                                fontFamily = tokens.numberFamily,
                                style = TightTextStyle,
                                maxLines = 1,
                            )
                            if (fanAuto && fanSpeed > 0) {
                                ClimateStatusChip(
                                    label = stringResource(R.string.climate_badge_auto),
                                    accent = accent,
                                    highlighted = true,
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        FanSpeedBar(
                            level = if (climate.powerOn) fanSpeed else 0,
                            accentColor = accent,
                            inactiveColor = Color.White.copy(alpha = .12f),
                            modifier = Modifier
                                .fillMaxWidth(.92f)
                                .height(if (compact) 16.dp else 22.dp),
                        )
                    }

                    // Right: Audi A5 Cabin Cutaway + Live Volumetric Airflow Streams
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(.62f)
                            .fillMaxHeight()
                            .padding(end = 6.dp),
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
                }

                Spacer(Modifier.height(if (compact) 8.dp else 12.dp))

                // Sleek Audi MMI bottom dock: active airflow caption + active mode indicators
                ClimateBottomDock(
                    climate = climate,
                    airflow = airflow,
                    accent = accent,
                )
            }

            // Quiet circular dismiss control floating top-right
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = .07f))
                    .border(1.dp, Color.White.copy(alpha = .14f), CircleShape)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = stringResource(R.string.climate_close_description),
                    tint = Color.White.copy(alpha = .72f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun CabinAirflowStage(
    airflow: ClimateAirflow,
    powerOn: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Image(
            painter = painterResource(R.drawable.audi_a5_climate_cabin),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            alpha = if (powerOn) .96f else .42f,
            modifier = Modifier.fillMaxSize(),
        )

        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            fun pt(fx: Float, fy: Float) = Offset(w * fx, h * fy)

            val showUp = powerOn && (airflow.up || (airflow.auto && !airflow.front && !airflow.down))
            val showFront = powerOn && (airflow.front || (airflow.auto && !airflow.up && !airflow.down))
            val showDown = powerOn && (airflow.down || (airflow.auto && !airflow.up && !airflow.front))

            // Subtle inactive vent hints when power is on so inactive paths feel intentional
            val hintColor = Color.White.copy(alpha = if (powerOn) .08f else .04f)

            // 1. Arriba (defroster along inner raked windshield)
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
                    color = accent.copy(alpha = .78f),
                    active = true,
                    scale = .82f,
                )
            }

            // 2. De frente (center dash vent across steering wheel toward chest/face)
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
                    color = accent.copy(alpha = .78f),
                    active = true,
                    scale = .82f,
                )
            }

            // 3. Abajo (under-dash footwell vent down toward pedals/feet)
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
                    color = accent.copy(alpha = .78f),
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
    val coreWidth = (3.0.dp.toPx() * scale).coerceAtLeast(1.6.dp.toPx())
    if (active) {
        // Outer luminous bloom
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(color.copy(alpha = .08f), color.copy(alpha = .36f), color.copy(alpha = .45f)),
                start = start,
                end = end,
            ),
            style = Stroke(width = coreWidth * 3.8f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Bright tapered core ribbon
        drawPath(
            path = path,
            brush = Brush.linearGradient(
                colors = listOf(color.copy(alpha = .28f), color, Color.White.copy(alpha = .92f)),
                start = start,
                end = end,
            ),
            style = Stroke(width = coreWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    } else {
        drawPath(
            path = path,
            color = color,
            style = Stroke(width = coreWidth * .7f, cap = StrokeCap.Round),
        )
    }

    // Tangent arrow tip at the quadratic Bezier endpoint (direction = end - control)
    val dx = end.x - control.x
    val dy = end.y - control.y
    val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat().coerceAtLeast(1f)
    val ux = dx / len
    val uy = dy / len
    val headLen = 9.5.dp.toPx() * scale
    val wing = 5.5.dp.toPx() * scale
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
private fun ClimateBottomDock(
    climate: VehicleClimateState,
    airflow: ClimateAirflow,
    accent: Color,
) {
    val directionLabel = formatAirflowDescription(airflow = airflow, powerOn = climate.powerOn)
    val activeModes = buildList {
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
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color.White.copy(alpha = .045f))
            .border(1.dp, Color.White.copy(alpha = .09f), RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = directionLabel,
            color = if (climate.powerOn) accent else Color.White.copy(alpha = .5f),
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.weight(1f))
        activeModes.forEach { (label, highlighted) ->
            ClimateStatusChip(label = label, accent = accent, highlighted = highlighted)
        }
    }
}

@Composable
private fun ClimateStatusChip(
    label: String,
    accent: Color,
    highlighted: Boolean,
) {
    val fg = if (highlighted) accent else Color.White.copy(alpha = .55f)
    Text(
        text = label,
        color = fg,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.6.sp,
        maxLines = 1,
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(fg.copy(alpha = if (highlighted) .15f else .08f))
            .border(1.dp, fg.copy(alpha = if (highlighted) .38f else .18f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

@Composable
private fun FanSpeedBar(
    level: Int,
    accentColor: Color,
    inactiveColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier) {
        val gap = 3.dp.toPx()
        val barWidth = ((size.width - gap * (MAX_FAN_SEGMENTS - 1)) / MAX_FAN_SEGMENTS)
            .coerceAtLeast(2.dp.toPx())
        for (index in 0 until MAX_FAN_SEGMENTS) {
            val fraction = .34f + (index.toFloat() / (MAX_FAN_SEGMENTS - 1)) * .66f
            val barHeight = size.height * fraction
            val left = index * (barWidth + gap)
            val top = size.height - barHeight
            val lit = index < level
            val color = if (lit) {
                accentColor.copy(alpha = .68f + .32f * (index.toFloat() / (MAX_FAN_SEGMENTS - 1)))
            } else {
                inactiveColor
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(left, top),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth * .4f),
            )
        }
    }
}

@Composable
private fun ClimateFanGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * .43f
        val stroke = Stroke(size.minDimension * .09f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        drawCircle(color = color.copy(alpha = .24f), radius = r, center = Offset(cx, cy), style = stroke)
        drawCircle(color = color, radius = r * .22f, center = Offset(cx, cy))
        val bladeOffset = r * .74f
        val blades = arrayOf(
            Offset(cx, cy - bladeOffset) to Offset(cx + r * .28f, cy - r * .30f),
            Offset(cx + bladeOffset, cy) to Offset(cx + r * .30f, cy + r * .28f),
            Offset(cx, cy + bladeOffset) to Offset(cx - r * .28f, cy + r * .30f),
            Offset(cx - bladeOffset, cy) to Offset(cx - r * .30f, cy - r * .28f),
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
