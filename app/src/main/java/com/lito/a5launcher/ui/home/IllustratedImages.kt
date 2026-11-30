package com.lito.a5launcher.ui.home

import android.graphics.Paint
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

/** Draws an illustration stretched to [rect]; callers keep the source proportions. */
internal fun DrawScope.drawArt(image: ImageBitmap, rect: Rect, alpha: Float = 1f, filter: ColorFilter? = null) {
    drawImage(
        image = image,
        srcOffset = IntOffset.Zero,
        srcSize = IntSize(image.width, image.height),
        dstOffset = IntOffset(rect.left.roundToInt(), rect.top.roundToInt()),
        dstSize = IntSize(rect.width.roundToInt(), rect.height.roundToInt()),
        alpha = alpha,
        colorFilter = filter,
        filterQuality = FilterQuality.High,
    )
}

/** Rectangle of [width] keeping the image proportions, anchored by its bottom centre. */
internal fun ImageBitmap.rectAboveBase(centerX: Float, baseY: Float, width: Float): Rect {
    val height = width * this.height / this.width
    return Rect(centerX - width / 2f, baseY - height, centerX + width / 2f, baseY)
}

/** Rectangle of [width] keeping the image proportions, centred on a point. */
internal fun ImageBitmap.rectCentered(centerX: Float, centerY: Float, width: Float): Rect {
    val height = width * this.height / this.width
    return Rect(centerX - width / 2f, centerY - height / 2f, centerX + width / 2f, centerY + height / 2f)
}

/** Local coordinates in pixels of the original illustration. */
internal inline fun DrawScope.inArt(image: ImageBitmap, rect: Rect, draw: DrawScope.() -> Unit) =
    withTransform({
        translate(rect.left, rect.top)
        scale(rect.width / image.width, rect.height / image.height, Offset.Zero)
    }, draw)

internal fun DrawScope.drawArtSlice(
    image: ImageBitmap, x: Int, y: Int, width: Int, height: Int,
    destY: Int = y, destHeight: Int = height, alpha: Float = 1f, filter: ColorFilter? = null,
) = drawImage(
    image, IntOffset(x, y), IntSize(width, height), IntOffset(x, destY), IntSize(width, destHeight),
    alpha = alpha, colorFilter = filter, filterQuality = FilterQuality.High,
)

private val meshPaint = Paint(Paint.FILTER_BITMAP_FLAG)

internal fun DrawScope.drawArtMesh(image: ImageBitmap, columns: Int, rows: Int, vertices: FloatArray, filter: ColorFilter?) {
    drawIntoCanvas {
        meshPaint.colorFilter = filter?.asAndroidColorFilter()
        it.nativeCanvas.drawBitmapMesh(image.asAndroidBitmap(), columns, rows, vertices, 0, null, 0, meshPaint)
    }
}
