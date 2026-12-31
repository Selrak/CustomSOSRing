package com.lorenzomarci.sosring

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import androidx.appcompat.content.res.AppCompatResources
import kotlin.math.cos
import kotlin.math.sin

/** What the small disc beside a name shows. */
enum class DiscKind { NONE, PHOTOS, EVERYONE, GROUP }

object PhotoDiscPolicy {
    const val MAX_PHOTOS = 4

    /** [hasPhoto]: one entry per person. Up to four people share the disc as soon as one has a photo. */
    fun kind(everyone: Boolean, hasPhoto: List<Boolean>): DiscKind = when {
        everyone -> DiscKind.EVERYONE
        hasPhoto.size <= MAX_PHOTOS && hasPhoto.any { it } -> DiscKind.PHOTOS
        hasPhoto.size > 1 -> DiscKind.GROUP
        else -> DiscKind.NONE
    }

    /** WhatsApp's silhouette for someone without a visible photo: nearly the whole picture in three flat colours. */
    fun isPlaceholder(argb: IntArray): Boolean {
        val opaque = argb.filter { it ushr 24 > 200 }
        if (opaque.isEmpty()) return true
        val biggest = opaque.groupingBy { it and 0xF0F0F0 }.eachCount().values.sortedDescending().take(3).sum()
        return biggest >= opaque.size * 0.9
    }

    /** Start angle of the first slice: left half, top third, top left quarter. */
    fun firstAngle(count: Int): Float = when (count) { 2 -> 90f; 3 -> 210f; else -> 180f }

    /** The largest centred part of the photo with the proportions of its slice. */
    fun crop(width: Int, height: Int, ratio: Float): Rect {
        val w = minOf(width.toFloat(), height * ratio)
        val h = w / ratio
        val left = (width - w) / 2
        val top = (height - h) / 2
        return Rect(left.toInt(), top.toInt(), (left + w).toInt(), (top + h).toInt())
    }
}

object PhotoDisc {
    fun draw(context: Context, everyone: Boolean, photos: List<Bitmap?>, sizePx: Int): Bitmap? {
        val kind = PhotoDiscPolicy.kind(everyone, photos.map { it != null })
        if (kind == DiscKind.NONE) return null
        val result = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val size = sizePx.toFloat()
        val disc = RectF(0f, 0f, size, size)
        canvas.drawOval(disc, Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = ThemeManager.color(context, com.google.android.material.R.attr.colorPrimaryContainer)
        })
        if (kind == DiscKind.PHOTOS) slices(canvas, photos, disc) else {
            val icon = AppCompatResources.getDrawable(context, if (kind == DiscKind.EVERYONE) R.drawable.ic_everyone else R.drawable.ic_group)!!.mutate()
            icon.setTint(ThemeManager.color(context, com.google.android.material.R.attr.colorOnPrimaryContainer))
            val margin = (size * 0.18f).toInt()
            icon.setBounds(margin, margin, sizePx - margin, sizePx - margin)
            icon.draw(canvas)
        }
        return result
    }

    private fun slices(canvas: Canvas, photos: List<Bitmap?>, disc: RectF) {
        val count = photos.size
        val sweep = 360f / count
        val centre = disc.centerX()
        photos.forEachIndexed { i, photo ->
            if (photo == null) return@forEachIndexed
            val path = Path()
            if (count == 1) path.addOval(disc, Path.Direction.CW) else {
                path.moveTo(centre, centre)
                path.arcTo(disc, PhotoDiscPolicy.firstAngle(count) + i * sweep, sweep)
                path.close()
            }
            val box = RectF().also { path.computeBounds(it, true) }
            // In a layer: the slice first, then the photo only where the slice is.
            val layer = canvas.saveLayer(disc, null)
            canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG))
            canvas.drawBitmap(photo, PhotoDiscPolicy.crop(photo.width, photo.height, box.width() / box.height()), box,
                Paint(Paint.FILTER_BITMAP_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN) })
            canvas.restoreToCount(layer)
        }
        if (count == 1) return
        val gap = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
            strokeWidth = disc.width() / 24
        }
        repeat(count) { i ->
            val angle = Math.toRadians((PhotoDiscPolicy.firstAngle(count) + i * sweep).toDouble())
            canvas.drawLine(centre, centre, centre + centre * cos(angle).toFloat(), centre + centre * sin(angle).toFloat(), gap)
        }
    }
}
