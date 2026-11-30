package com.lito.a5launcher.ui.home

import androidx.compose.foundation.Canvas
import com.lito.a5launcher.R
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.lito.a5launcher.ui.components.FooterBlockItem
import com.lito.a5launcher.ui.components.MapViewportSpec
import com.lito.a5launcher.ui.components.fuelFraction
import com.lito.a5launcher.ui.components.fuelSegmentTone
import com.lito.a5launcher.ui.components.fuelSegments

/** The porthole themes share one layout and differ in their art. */
internal enum class IllustratedStyle(private val theme: HomeTheme) {
    SUBMARINE(HomeTheme.SUBMARINE),
    MOON(HomeTheme.MOON);

    val palette: IllustratedPalette
        @Composable get() = currentIllustratedPalette(theme)
}

/** Rounded rectangle of the screen taken by an instrument, in dp. */
@Immutable
internal data class Footprint(val left: Dp, val top: Dp, val width: Dp, val height: Dp, val radius: Dp) {
    val right: Dp get() = left + width
    val centerX: Dp get() = left + width / 2f

    fun inflate(by: Dp) = Footprint(left - by, top - by, width + by * 2f, height + by * 2f, radius + by)
    fun shift(dx: Dp, dy: Dp) = copy(left = left + dx, top = top + dy)
}

/** Map window between the instruments: a rounded rectangle with their outlines cut out. */
private class CutoutMapShape(
    private val corner: Dp,
    private val cutouts: List<Footprint>,
) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline.Generic =
        with(density) {
            val window = Path().apply {
                addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner.toPx())))
            }
            val holes = Path()
            cutouts.forEach { cut ->
                holes.addRoundRect(
                    RoundRect(
                        Rect(cut.left.toPx(), cut.top.toPx(), cut.right.toPx(), (cut.top + cut.height).toPx()),
                        CornerRadius(cut.radius.toPx()),
                    ),
                )
            }
            Outline.Generic(Path.combine(PathOperation.Difference, window, holes))
        }
}

private val FooterWeights = mapOf(
    FooterBlockItem.TIME to 1f,
    FooterBlockItem.TRIP to 1.1f,
    FooterBlockItem.CONSUMPTION to 1.25f,
    FooterBlockItem.REFUEL_DISTANCE to 1.15f,
    FooterBlockItem.RANGE to 1.15f,
    FooterBlockItem.FUEL to 1.4f,
    FooterBlockItem.WITNESSES to 2f,
    FooterBlockItem.ODOMETER to 1.5f,
)

/** Seaweed width as a fraction of the instruments' height. */
private const val SEAWEED_WIDTH = .3f

/** Brass of the Submarine map trim, matching the portholes. */
private val SubmarineTrim = Color(0xFFF2B428)
private val SubmarineTrimShade = Color(0xFF0B2C35)
private val SubmarineTrimWidth = 5.5.dp

/** How far the map reaches under the rim of each instrument. */
private val MAP_TUCK = 1.5.dp

/** Opacity of the Moon value bar: barely translucent. */
private const val MOON_FOOTER_ALPHA = .86f

/**
 * Illustrated home: a framed top bar, the speed dial and the RPM instrument
 * against the screen edges, the map filling everything between them and a
 * framed value bar at the bottom.
 */
@Composable
internal fun IllustratedHomeLayout(
    style: IllustratedStyle,
    state: HomeState,
    actions: HomeActions,
    slots: HomeSlots,
    modifier: Modifier = Modifier,
) {
    val palette = style.palette
    val night = LocalIllustratedNight.current
    BoxWithConstraints(modifier.fillMaxSize()) {
        val h = maxHeight
        val w = maxWidth
        val margin = h * .02f
        val topHeight = h * .11f
        val footerHeight = h * .16f
        val middleTop = margin * 2f + topHeight
        val middleHeight = h - margin * 4f - topHeight - footerHeight
        val left = Footprint(margin, middleTop, middleHeight, middleHeight, middleHeight / 2f)
        val right = when (style) {
            IllustratedStyle.SUBMARINE -> (middleHeight * TALL_PORTHOLE_ASPECT).let { width ->
                Footprint(w - margin - width, middleTop, width, middleHeight, width / 2f)
            }
            IllustratedStyle.MOON -> Footprint(w - margin - middleHeight, middleTop, middleHeight, middleHeight, middleHeight / 2f)
        }
        // The map spans from one instrument centre to the other and runs right up
        // to their rims, as in Classic: no gap, so the eye does not keep jumping
        // between outlines while driving. In Submarine the brass trim wraps both
        // portholes evenly: the cut sits just outside them and the trim covers the
        // seam. The Moon disc is drawn smaller than its footprint: there the map
        // reaches a little under the disc and its top and bottom edges line up
        // with the discs.
        val mapLeft = left.centerX
        val mapWidth = right.centerX - mapLeft
        val corner = h * .05f
        val discInset = when (style) {
            IllustratedStyle.SUBMARINE -> 0.dp
            IllustratedStyle.MOON -> middleHeight * (.5f - NEON_DIAL_RADIUS)
        }
        val cutGrow = when (style) {
            IllustratedStyle.SUBMARINE -> SubmarineTrimWidth / 2f - MAP_TUCK
            IllustratedStyle.MOON -> -(discInset + MAP_TUCK)
        }
        val mapTop = middleTop + discInset
        val mapHeight = middleHeight - discInset * 2f
        val cutouts = remember(left, right, mapLeft, mapTop, cutGrow) {
            listOf(left, right).map { it.inflate(cutGrow).shift(-mapLeft, -mapTop) }
        }
        val visibleStart = cutouts[0].right
        val visibleEnd = mapWidth - cutouts[1].left
        val groundInset = if (style == IllustratedStyle.MOON) mapHeight * .085f else 0.dp
        val mapShape = remember(corner, cutouts) { CutoutMapShape(corner, cutouts) }
        val viewport = remember(visibleStart, visibleEnd, groundInset, corner) {
            MapViewportSpec(obscuredLeft = visibleStart, obscuredRight = visibleEnd, obscuredBottom = groundInset, cornerRadius = corner)
        }

        IllustratedBackdrop(
            style,
            Modifier.fillMaxSize().startupOutlineAlpha(state.startupProgress),
            left,
            right,
            Rect(mapLeft.value, mapTop.value, (mapLeft + mapWidth).value, (mapTop + mapHeight).value),
            corner,
            topHeight,
            footerHeight,
            margin,
        )
        if (style == IllustratedStyle.SUBMARINE) {
            SubmarineSeaweed(left, Modifier.fillMaxSize().startupOutlineAlpha(state.startupProgress))
        }

        Box(
            Modifier
                .offset(x = mapLeft, y = mapTop)
                .size(mapWidth, mapHeight)
                .clip(mapShape),
        ) {
            slots.map(Modifier.fillMaxSize(), viewport)
            StartupMapCover(state)
            // Statistics replace only the map window, between the instruments.
            slots.mapOverlay(this, PaddingValues(start = visibleStart, end = visibleEnd, bottom = groundInset))
        }
        // Thin frame in the instruments' style; along the cutouts it runs under
        // their rims, so it only shows on the map's free edges.
        Box(
            Modifier
                .offset(x = mapLeft, y = mapTop)
                .size(mapWidth, mapHeight)
                .startupOutlineAlpha(state.startupProgress)
                .drawWithCache {
                    val outline = mapShape.createOutline(size, layoutDirection, this).path
                    onDrawBehind { drawMapFrame(style, palette, outline, night) }
                },
        )
        val leftDial = Modifier.offset(x = left.left, y = left.top).size(left.width, left.height).zIndex(1f)
        val rightDial = Modifier.offset(x = right.left, y = right.top).size(right.width, right.height).zIndex(1f)
        Box(leftDial) {
            IllustratedSpeedInstrument(style, state, left.width)
        }
        Box(rightDial) {
            IllustratedRpmInstrument(style, state, right.width, right.height)
        }

        if (style == IllustratedStyle.MOON) {
            MoonTerrain(
                mapBottom = mapTop + mapHeight,
                overlap = groundInset,
                footerTop = h - margin - footerHeight,
                modifier = Modifier.fillMaxSize().zIndex(1f).startupOutlineAlpha(state.startupProgress),
            )
            MoonCharacters(state, leftDial, rightDial)
        }

        IllustratedTopBar(
            style,
            state,
            actions,
            h,
            topHeight,
            Modifier
                .padding(start = margin, end = margin, top = margin)
                .fillMaxWidth()
                .height(topHeight)
                .startupContentAlpha(state)
                .zIndex(2f),
        )

        IllustratedFooter(
            style,
            state,
            actions,
            h,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(start = margin, end = margin, bottom = margin)
                .fillMaxWidth()
                .height(footerHeight)
                .startupContentAlpha(state)
                .zIndex(2f),
        )
    }
}

private fun DrawScope.drawMapFrame(style: IllustratedStyle, palette: IllustratedPalette, outline: Path, night: Boolean) {
    when (style) {
        // Thin brass trim like the portholes: a dark edge under a gold line.
        IllustratedStyle.SUBMARINE -> {
            drawPath(outline, if (night) palette.dialFace else SubmarineTrimShade, style = Stroke(SubmarineTrimWidth.toPx()))
            drawPath(outline, if (night) palette.frame else SubmarineTrim, style = Stroke(SubmarineTrimWidth.toPx() * .55f))
        }
        // The neon of the dial rims, a little heavier.
        IllustratedStyle.MOON -> drawGlow(outline, palette.frame, line = 2.5.dp, halo = 7.dp)
    }
}

/** Neon outline: two soft halos under a sharp line. */
internal fun DrawScope.drawGlow(outline: Path, color: Color, line: Dp = 1.5.dp, halo: Dp = 5.dp) {
    drawPath(outline, color.copy(alpha = .08f), style = Stroke(halo.toPx()))
    drawPath(outline, color.copy(alpha = .55f), style = Stroke(line.toPx()))
}

private fun roundRectPath(rect: Rect, radius: Float) = Path().apply {
    addRoundRect(RoundRect(rect, CornerRadius(radius)))
}

/** Frame of a bar or pill in the theme's style, drawn behind its content. */
@Composable
private fun Modifier.illustratedPanel(
    style: IllustratedStyle,
    radiusFraction: Float = .5f,
    fillAlpha: Float = 1f,
): Modifier {
    val palette = style.palette
    return drawWithCache {
        val inset = 2.dp.toPx()
        val rect = Rect(inset, inset, size.width - inset, size.height - inset)
        val radius = rect.height * radiusFraction
        val outline = roundRectPath(rect, radius)
        onDrawBehind {
            if (style != IllustratedStyle.SUBMARINE) drawPath(outline, palette.panel, alpha = fillAlpha)
            when (style) {
                // Clear glass over the water: only its outline is drawn.
                IllustratedStyle.SUBMARINE -> drawPath(outline, palette.panelBorder, style = Stroke(1.5.dp.toPx()))
                IllustratedStyle.MOON -> drawGlow(outline, palette.panelBorder)
            }
        }
    }
}

@Composable
private fun IllustratedTopBar(
    style: IllustratedStyle,
    state: HomeState,
    actions: HomeActions,
    h: Dp,
    barHeight: Dp,
    modifier: Modifier,
) {
    val palette = style.palette
    val pad = h * .035f
    val timeSize = (h.value * .056f).sp
    val dateSize = (h.value * .033f).sp
    val metrics = CommandMetrics(buttonSize = barHeight, iconSize = barHeight * .6f, horizontalPadding = h * .026f)
    val clock: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IllustratedText(state.time.value, timeSize, palette.content, FontWeight.Black)
            Box(Modifier.padding(horizontal = pad * .7f).width(2.dp).height(barHeight * .45f).drawBehind { drawRect(palette.divider) })
            IllustratedText(state.date.value, dateSize, palette.content, FontWeight.Bold)
        }
    }
    val temperature: @Composable () -> Unit = {
        OutsideTemperatureText(state, (h.value * .05f).sp)
    }
    val commands: @Composable () -> Unit = {
        HomeCommandGroup(state, actions, metrics, ReorderAxis.HORIZONTAL, dividers = style == IllustratedStyle.MOON)
    }
    if (style == IllustratedStyle.MOON) {
        // Three separate pills, as in the design.
        Box(modifier) {
            Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().illustratedPanel(style).padding(horizontal = pad), contentAlignment = Alignment.Center) { clock() }
            Box(Modifier.align(Alignment.Center).fillMaxHeight().illustratedPanel(style).padding(horizontal = pad * .5f), contentAlignment = Alignment.Center) { commands() }
            Row(Modifier.align(Alignment.CenterEnd).fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
                TopBarPlanet(R.drawable.illustration_moon_planet, barHeight * 1.05f, TripGesture.MOON_PLANET)
                Spacer(Modifier.width(pad))
                Box(Modifier.fillMaxHeight().illustratedPanel(style).padding(horizontal = pad), contentAlignment = Alignment.Center) { temperature() }
            }
        }
    } else {
        Box(modifier.illustratedPanel(style).padding(horizontal = pad * 1.4f)) {
            Box(Modifier.align(Alignment.CenterStart)) { clock() }
            Box(Modifier.align(Alignment.Center)) { commands() }
            Box(Modifier.align(Alignment.CenterEnd)) { temperature() }
        }
    }
}

@Composable
internal fun TopBarPlanet(resource: Int, height: Dp, gesture: TripGesture) {
    val image = ImageBitmap.imageResource(resource)
    val motion = LocalTripArt.current
    val filter = illustratedArtworkFilter()
    Box(Modifier.size(height * image.width / image.height, height).clipToBounds()) {
        Canvas(Modifier.fillMaxSize()) { drawOrbitingPlanet(image, motion[gesture], gesture == TripGesture.SATURN, filter) }
        TripTapTarget(gesture) { Rect(Offset.Zero, it) }
    }
}

@Composable
internal fun IllustratedText(text: String, size: TextUnit, color: Color, weight: FontWeight, modifier: Modifier = Modifier) {
    val tokens = LocalHomeTokens.current
    Text(
        text,
        color = color,
        fontSize = size,
        lineHeight = size,
        fontWeight = weight,
        fontFamily = tokens.numberFamily,
        maxLines = 1,
        style = TightTextStyle,
        modifier = modifier.capHeightBounds(size),
    )
}

@Composable
private fun IllustratedFooter(
    style: IllustratedStyle,
    state: HomeState,
    actions: HomeActions,
    h: Dp,
    modifier: Modifier,
) {
    val labelSize = (h.value * .024f).sp
    val valueSize = (h.value * .044f).sp
    val unitSize = (h.value * .028f).sp
    // On the Moon the bar lets a hint of the ground behind it show through.
    val moon = style == IllustratedStyle.MOON
    Box(modifier.illustratedPanel(style, radiusFraction = if (moon) .5f else .3f, fillAlpha = if (moon) MOON_FOOTER_ALPHA else 1f)) {
        BlockStrip(
            state = state,
            actions = actions,
            pinned = emptySet(),
            axis = ReorderAxis.HORIZONTAL,
            labelSize = labelSize,
            valueSize = valueSize,
            unitSize = unitSize,
            modifier = Modifier.fillMaxSize().padding(horizontal = h * .03f, vertical = 6.dp),
            itemWeight = { item -> if (item == FooterBlockItem.FUEL) 1.9f else FooterWeights.getValue(item) },
            labelGap = 9.dp,
        ) { item ->
            when (item) {
                FooterBlockItem.WITNESSES -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    WitnessGroup(state, scale = .9f, arrangement = Arrangement.SpaceEvenly, modifier = Modifier.fillMaxWidth())
                }
                FooterBlockItem.FUEL -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    SegmentedFuel(state, h, valueSize)
                }
                else -> DefaultBlockContent(item, state, actions, labelSize, valueSize, unitSize, 9.dp)
            }
        }
    }
}

/** Pump, segmented level and litres on one line. */
@Composable
private fun SegmentedFuel(state: HomeState, h: Dp, valueSize: TextUnit) {
    val tokens = LocalHomeTokens.current
    val fuel = state.fuel.value
    val segments = 10
    val active = (fuelFraction(fuel) * segments).let { kotlin.math.round(it).toInt() }.coerceIn(if (fuel > 0) 1 else 0, segments)
    val tone = fuelSegmentTone(fuelSegments(fuel))
    val textColor = fuelContentColor(tone, tokens)
    Row(verticalAlignment = Alignment.CenterVertically) {
        FuelPumpIcon(textColor, Modifier.size(h * .052f))
        Spacer(Modifier.width(8.dp))
        Canvas(Modifier.width(h * .19f).height(h * .03f)) {
            val gapPx = 3.dp.toPx()
            val segmentWidth = (size.width - gapPx * (segments - 1)) / segments
            repeat(segments) { index ->
                drawRoundRect(
                    fuelSegmentColor(index < active, tone, tokens),
                    Offset(index * (segmentWidth + gapPx), 0f),
                    Size(segmentWidth, size.height),
                    CornerRadius(3.dp.toPx()),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        IllustratedText(fuel.toString(), valueSize, textColor, FontWeight.Black)
    }
}

/** Background art that sits behind the instruments and the map window. */
@Composable
private fun IllustratedBackdrop(
    style: IllustratedStyle,
    modifier: Modifier,
    left: Footprint,
    right: Footprint,
    mapWindow: Rect,
    mapCorner: Dp,
    topHeight: Dp,
    footerHeight: Dp,
    margin: Dp,
) {
    val palette = style.palette
    val ground = if (style == IllustratedStyle.MOON) ImageBitmap.imageResource(R.drawable.illustration_moon_ground) else null
    val night = LocalIllustratedNight.current
    val filter = illustratedArtworkFilter()
    Canvas(
        modifier.drawWithCache {
            val sky = Brush.verticalGradient(listOf(palette.skyTop, palette.skyBottom))
            // Map window and instruments, in pixels: nothing may peek out from behind them.
            val px = density
            val covers = listOf(
                Rect(mapWindow.left * px, mapWindow.top * px, mapWindow.right * px, mapWindow.bottom * px) to mapCorner.toPx(),
            ) + listOf(left, right).map { Rect(it.left.toPx(), it.top.toPx(), it.right.toPx(), (it.top + it.height).toPx()) to it.radius.toPx() }
            val hidden = { p: Offset, r: Float -> covers.any { (rect, radius) -> roundRectDistance(p, rect, radius) < r } }
            // Behind the clear bars the bubbles stay faint so the values read cleanly.
            val barTop = margin.toPx() + topHeight.toPx()
            val barBottom = size.height - margin.toPx() - footerHeight.toPx()
            val fade = { p: Offset -> if (p.y < barTop || p.y > barBottom) .45f else 1f }
            onDrawBehind {
                drawRect(sky)
                when (style) {
                    IllustratedStyle.SUBMARINE -> {
                        drawBubbles(seed = 11, count = 90, color = if (night) Color(0xFFA2CFCA) else Color(0xFFBFF3F0), hidden = hidden, fade = fade)
                    }
                    IllustratedStyle.MOON -> {
                        drawStarField(seed = 3, count = 70, dot = palette.content, sparkle = palette.content, star = if (night) Color(0xFFB3A067) else Color(0xFFFFD43B))
                        // Lunar ground resting on the bottom edge of the screen, partly seen through the
                        // value bar. Each half of the screen holds one copy, the left one mirrored, so
                        // they meet seamlessly in the middle and the planet hill sits at both edges.
                        val half = size.width / 2f
                        val lunar = checkNotNull(ground)
                        val rightGround = Rect(half, size.height * .66f, size.width * 1.08f, size.height)
                        drawArt(lunar, rightGround, filter = filter)
                        scale(-1f, 1f, pivot = Offset(half, 0f)) { drawArt(lunar, rightGround, filter = filter) }
                    }
                }
            }
        },
    ) { }
}

/** Static foreground shared by the map and both dial rims. */
@Composable
private fun MoonTerrain(mapBottom: Dp, overlap: Dp, footerTop: Dp, modifier: Modifier) {
    val crater = painterResource(R.drawable.illustration_moon_crater)
    val filter = illustratedArtworkFilter()
    Box(modifier.drawWithCache {
        val apex = (mapBottom - overlap).toPx()
        val edge = mapBottom.toPx() + size.height * .012f
        val surface = Path().apply {
            moveTo(0f, edge)
            quadraticTo(size.width / 2f, 2f * apex - edge, size.width, edge)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        val soil = Brush.verticalGradient(
            0f to Color(0xFFDAB6EE), .24f to Color(0xFFBD8DDB), 1f to Color(0xFF8254AE),
            startY = apex, endY = size.height,
        )
        val sprite = crater.intrinsicSize
        val aspect = sprite.width / sprite.height
        fun craterBounds(xFraction: Float, widthInHeights: Float, depth: Float): Rect {
            val x = size.width * xFraction
            val width = minOf(size.height * widthInHeights, size.width * .10f)
            // The higher x-distance gives the lower horizon under either end of the rim.
            val distance = (kotlin.math.abs(2f * x - size.width) + width) / size.width
            val horizon = apex + (edge - apex) * distance * distance
            val band = (footerTop.toPx() - horizon).coerceAtLeast(0f)
            val h = minOf(width / aspect, band * .64f)
            return Rect(Offset(x - h * aspect / 2f, horizon + (band - h) * depth), Size(h * aspect, h))
        }
        val craters = listOf(
            craterBounds(.22f, .095f, .53f),
            craterBounds(.36f, .22f, .58f),
            craterBounds(.56f, .075f, .29f),
            craterBounds(.72f, .16f, .62f),
        )
        onDrawBehind {
            drawPath(surface, soil, colorFilter = filter)
            for (bounds in craters) {
                translate(bounds.left, bounds.top) {
                    scale(bounds.width / sprite.width, pivot = Offset.Zero) {
                        with(crater) { draw(sprite, colorFilter = filter) }
                    }
                }
            }
        }
    })
}

@Composable
private fun SubmarineSeaweed(left: Footprint, modifier: Modifier) {
    val image = ImageBitmap.imageResource(R.drawable.illustration_sub_seaweed)
    val filter = illustratedArtworkFilter()
    val motion = LocalTripArt.current
    val width = left.height * SEAWEED_WIDTH
    val height = width * (image.height.toFloat() / image.width)
    val pivot = left.height * .105f
    val bottom = left.top + left.height
    Box(modifier) {
        for (alignment in listOf(Alignment.TopStart, Alignment.TopEnd)) {
            Box(
                Modifier.align(alignment)
                    .offset(y = bottom - height).size(width, height),
            ) {
                val mirrored = alignment == Alignment.TopEnd
                Canvas(Modifier.fillMaxSize()) {
                    val base = image.rectAboveBase(pivot.toPx(), size.height, size.width)
                    val progress = motion[TripGesture.SEAWEED]
                    if (mirrored) {
                        scale(-1f, 1f, pivot = center) { drawSwayingSeaweed(image, base, progress, filter) }
                    } else drawSwayingSeaweed(image, base, progress, filter)
                }
                TripTapTarget(TripGesture.SEAWEED) { (w, h) ->
                    val cut = w * .54f
                    if (mirrored) Rect(w - cut, h * .20f, w, h) else Rect(0f, h * .20f, cut, h)
                }
            }
        }
    }
}
