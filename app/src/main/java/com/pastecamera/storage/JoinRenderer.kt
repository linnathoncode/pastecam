package com.pastecamera.storage

// Joins several captures into one JPEG: stacked top to bottom, side by side, or in a two-column grid.

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Rect
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class JoinLayout(val label: String) {
    Stack("Stack"),
    SideBySide("Side by side"),
    Grid("Grid"),
}

object JoinRenderer {
    /** Output is capped at about 12 megapixels so ten big photos never run the phone out of memory. */
    private const val MAX_OUTPUT_PIXELS = 12_000_000.0

    /** Each photo is drawn at most this wide (Stack, Grid) or this tall (Side by side). */
    private const val MAX_CELL_EDGE = 1600

    /** Gap between photos and around the edge, as a fraction of the cell edge. */
    private const val GAP_FRACTION = 0.012f

    fun renderToFile(
        context: Context,
        sources: List<Uri>,
        layout: JoinLayout,
        destination: File,
    ): Result<File> = runCatching {
        require(sources.size >= 2) { "Pick at least two photos to join" }
        val resolver = context.contentResolver
        // Read the sizes first, so the final scale is known before any full decode.
        val sizes = sources.map { uri -> imageSize(context, uri) }

        val plan = planLayout(sizes, layout)
        val output = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        canvas.drawColor(Color.WHITE)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        sources.forEachIndexed { index, uri ->
            val cell = plan.cells[index]
            val tile = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, _, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.setTargetSize(cell.width().coerceAtLeast(1), cell.height().coerceAtLeast(1))
            }
            canvas.drawBitmap(tile, null, cell, paint)
            tile.recycle()
        }

        FileOutputStream(destination).use { out ->
            output.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        output.recycle()
        destination
    }

    /** Size as ImageDecoder will draw it (EXIF rotation applied), read without a full-size decode. */
    private fun imageSize(context: Context, uri: Uri): Pair<Int, Int> {
        var size = 0 to 0
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            size = info.size.width to info.size.height
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(1, 1)
        }.recycle()
        return size
    }

    private class Plan(val width: Int, val height: Int, val cells: List<Rect>)

    private fun planLayout(sizes: List<Pair<Int, Int>>, layout: JoinLayout): Plan {
        val aspects = sizes.map { (w, h) -> w.toFloat() / h.coerceAtLeast(1) }
        // Lay everything out at a nominal cell edge, then scale the whole plan down to fit the pixel cap.
        val edge = minOf(MAX_CELL_EDGE, sizes.maxOf { (w, h) -> if (layout == JoinLayout.SideBySide) h else w })
            .toFloat()
        val gap = edge * GAP_FRACTION
        val raw = mutableListOf<FloatArray>() // left, top, width, height
        var totalW = 0f
        var totalH = 0f
        when (layout) {
            JoinLayout.Stack -> {
                var y = gap
                for (a in aspects) {
                    val h = edge / a
                    raw += floatArrayOf(gap, y, edge, h)
                    y += h + gap
                }
                totalW = edge + gap * 2
                totalH = y
            }
            JoinLayout.SideBySide -> {
                var x = gap
                for (a in aspects) {
                    val w = edge * a
                    raw += floatArrayOf(x, gap, w, edge)
                    x += w + gap
                }
                totalW = x
                totalH = edge + gap * 2
            }
            JoinLayout.Grid -> {
                val columns = 2
                val cellW = edge / columns
                // Each row is as tall as its tallest photo; shorter ones sit centred in their slot.
                var y = gap
                aspects.chunked(columns).forEach { row ->
                    val rowH = row.maxOf { cellW / it }
                    row.forEachIndexed { col, a ->
                        val h = cellW / a
                        val x = gap + col * (cellW + gap)
                        raw += floatArrayOf(x, y + (rowH - h) / 2f, cellW, h)
                    }
                    y += rowH + gap
                }
                totalW = gap + columns * (cellW + gap)
                totalH = y
            }
        }

        val scale = minOf(1.0, sqrt(MAX_OUTPUT_PIXELS / (totalW.toDouble() * totalH))).toFloat()
        val cells = raw.map { (l, t, w, h) ->
            Rect(
                (l * scale).roundToInt(),
                (t * scale).roundToInt(),
                ((l + w) * scale).roundToInt(),
                ((t + h) * scale).roundToInt(),
            )
        }
        return Plan(
            width = max(1, ceil(totalW * scale).toInt()),
            height = max(1, ceil(totalH * scale).toInt()),
            cells = cells,
        )
    }
}
