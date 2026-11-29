package com.pastecamera.storage

// Renders normalized freehand doodle strokes onto a captured image and writes a new JPEG file.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import java.io.File
import java.io.FileOutputStream

/** Freehand stroke in normalized [0..1] image coordinates so display and export match exactly. */
data class DoodleStroke(
    val points: List<Pair<Float, Float>>,
    val colorArgb: Int,
    // Fraction of the shorter image dimension (e.g. 0.008f, 0.015f, 0.026f).
    val widthFraction: Float,
)

object DoodleRenderer {
    fun decodeSoftwareBitmap(context: Context, uri: Uri): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, _, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = true
        }
    }

    fun renderToFile(
        context: Context,
        sourceUri: Uri,
        strokes: List<DoodleStroke>,
        destination: File,
    ): Result<File> = runCatching {
        val bitmap = decodeSoftwareBitmap(context, sourceUri)
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val minDim = minOf(w, h)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        for (stroke in strokes) {
            if (stroke.points.isEmpty()) continue
            paint.color = stroke.colorArgb
            paint.strokeWidth = (stroke.widthFraction * minDim).coerceAtLeast(2f)

            if (stroke.points.size == 1) {
                val (nx, ny) = stroke.points[0]
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * w, ny * h, paint.strokeWidth / 2f, paint)
                paint.style = Paint.Style.STROKE
                continue
            }

            val path = Path()
            val (firstX, firstY) = stroke.points[0]
            path.moveTo(firstX * w, firstY * h)
            for (i in 1 until stroke.points.size) {
                val (prevX, prevY) = stroke.points[i - 1]
                val (curX, curY) = stroke.points[i]
                val midX = (prevX + curX) * 0.5f * w
                val midY = (prevY + curY) * 0.5f * h
                path.quadTo(prevX * w, prevY * h, midX, midY)
            }
            val (lastX, lastY) = stroke.points.last()
            path.lineTo(lastX * w, lastY * h)
            canvas.drawPath(path, paint)
        }

        FileOutputStream(destination).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 94, out)
        }
        bitmap.recycle()
        destination
    }
}
