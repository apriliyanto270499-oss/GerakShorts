package com.gerakshorts.studio.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.gerakshorts.studio.data.AccentPalette
import com.gerakshorts.studio.data.CameraMotion
import com.gerakshorts.studio.data.ColorFilter
import com.gerakshorts.studio.data.MotionTemplate
import com.gerakshorts.studio.data.PreviewQuality
import com.gerakshorts.studio.data.SceneItem
import com.gerakshorts.studio.data.SceneMode
import com.gerakshorts.studio.data.SubtitleFont
import com.gerakshorts.studio.data.SubtitleStyle
import com.gerakshorts.studio.data.TransitionType
import com.gerakshorts.studio.data.VideoProject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

object SceneRenderer {

    private const val TRANSITION_MS = 380L

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shapePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val vignettePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val dashPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val wavePath = Path()
    private val tempRect = RectF()
    private val boldTypeface: Typeface by lazy { Typeface.create(Typeface.DEFAULT, Typeface.BOLD) }
    private val fontCache: Map<SubtitleFont, Typeface> by lazy {
        SubtitleFont.entries.associateWith { font ->
            runCatching { Typeface.create(font.family, Typeface.BOLD) }.getOrDefault(boldTypeface)
        }
    }
    private val colorFilterCache: Map<ColorFilter, ColorMatrixColorFilter?> by lazy {
        mapOf(
            ColorFilter.NONE to null,
            ColorFilter.CINEMATIC to ColorMatrixColorFilter(ColorMatrix().apply {
                setSaturation(0.88f)
                postConcat(ColorMatrix(floatArrayOf(
                    1.08f, 0f, 0f, 0f, -8f,
                    0f, 1.04f, 0f, 0f, -4f,
                    0f, 0f, 1.12f, 0f, 6f,
                    0f, 0f, 0f, 1f, 0f
                )))
            }),
            ColorFilter.WARM to ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                1.14f, 0f, 0f, 0f, 10f,
                0f, 1.04f, 0f, 0f, 2f,
                0f, 0f, 0.86f, 0f, -10f,
                0f, 0f, 0f, 1f, 0f
            ))),
            ColorFilter.COOL to ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                0.88f, 0f, 0f, 0f, -8f,
                0f, 1.02f, 0f, 0f, 0f,
                0f, 0f, 1.18f, 0f, 14f,
                0f, 0f, 0f, 1f, 0f
            ))),
            ColorFilter.NEON to ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
                1.18f, 0f, 0.14f, 0f, 6f,
                0f, 0.90f, 0.10f, 0f, -12f,
                0.15f, 0f, 1.28f, 0f, 18f,
                0f, 0f, 0f, 1f, 0f
            ))),
            ColorFilter.NOIR to ColorMatrixColorFilter(ColorMatrix().apply {
                setSaturation(0.08f)
                postConcat(ColorMatrix(floatArrayOf(
                    1.26f, 0f, 0f, 0f, -24f,
                    0f, 1.26f, 0f, 0f, -24f,
                    0f, 0f, 1.26f, 0f, -24f,
                    0f, 0f, 0f, 1f, 0f
                )))
            })
        )
    }
    private var lastDashScale = -1f

    fun renderFrame(
        canvas: Canvas,
        width: Int,
        height: Int,
        project: VideoProject,
        timeMs: Long,
        bitmapLookup: (String?) -> Bitmap?,
        showSafeZone: Boolean = false,
        quality: PreviewQuality = PreviewQuality.HIGH
    ) {
        val lowDetail = quality == PreviewQuality.LOW
        val w = width.toFloat()
        val h = height.toFloat()
        val scale = w / 720f

        canvas.drawColor(Color.parseColor("#070A12"))

        val scenes = project.scenes
        if (scenes.isEmpty()) {
            drawEmptyState(canvas, w, h, scale)
            return
        }

        val bounds = project.sceneBounds()
        val totalMs = project.totalDurationMs.coerceAtLeast(1000L)
        val clampedTime = timeMs.coerceIn(0L, totalMs)

        val currentIndex = bounds.indexOfFirst { (_, start, end) ->
            clampedTime >= start && clampedTime < end
        }.let { if (it == -1) bounds.lastIndex else it }

        val (scene, startMs, endMs) = bounds[currentIndex]
        val localMs = (clampedTime - startMs).coerceAtLeast(0L)
        val durMs = (endMs - startMs).coerceAtLeast(1000L)
        val progress = (localMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)

        val inTransition = currentIndex > 0 && localMs < TRANSITION_MS && scene.transition != TransitionType.CUT
        if (inTransition) {
            val prev = bounds[currentIndex - 1]
            val prevDur = (prev.third - prev.second).coerceAtLeast(1000L)
            val t = easeOutCubic(localMs.toFloat() / TRANSITION_MS.toFloat())

            when (scene.transition) {
                TransitionType.FADE -> {
                    drawSceneContent(canvas, w, h, scale, prev.first, 1f, prevDur, bitmapLookup, lowDetail)
                    val save = canvas.saveLayerAlpha(0f, 0f, w, h, (t * 255).toInt().coerceIn(0, 255))
                    drawSceneContent(canvas, w, h, scale, scene, progress, localMs, bitmapLookup, lowDetail)
                    canvas.restoreToCount(save)
                }

                TransitionType.SLIDE_LEFT -> {
                    canvas.save()
                    canvas.translate(-w * t, 0f)
                    drawSceneContent(canvas, w, h, scale, prev.first, 1f, prevDur, bitmapLookup, lowDetail)
                    canvas.restore()

                    canvas.save()
                    canvas.translate(w * (1f - t), 0f)
                    drawSceneContent(canvas, w, h, scale, scene, progress, localMs, bitmapLookup, lowDetail)
                    canvas.restore()
                }

                TransitionType.ZOOM_FADE -> {
                    canvas.save()
                    val prevScale = 1f + 0.14f * t
                    canvas.scale(prevScale, prevScale, w * 0.5f, h * 0.5f)
                    drawSceneContent(canvas, w, h, scale, prev.first, 1f, prevDur, bitmapLookup, lowDetail)
                    canvas.restore()

                    val save = canvas.saveLayerAlpha(0f, 0f, w, h, (t * 255).toInt().coerceIn(0, 255))
                    val nextScale = 1.12f - 0.12f * t
                    canvas.scale(nextScale, nextScale, w * 0.5f, h * 0.5f)
                    drawSceneContent(canvas, w, h, scale, scene, progress, localMs, bitmapLookup, lowDetail)
                    canvas.restoreToCount(save)
                }

                TransitionType.CUT -> {
                    drawSceneContent(canvas, w, h, scale, scene, progress, localMs, bitmapLookup, lowDetail)
                }
            }
        } else {
            drawSceneContent(canvas, w, h, scale, scene, progress, localMs, bitmapLookup, lowDetail)
        }

        // Overlay typography & subtitles
        drawBadgeAndHeadline(canvas, w, h, scale, scene, localMs, progress)
        drawDynamicSubtitles(canvas, w, h, scale, project, scene, progress)

        // Top Shorts segmented progress bar
        drawProgressBar(canvas, w, scale, bounds, currentIndex, progress, scene.palette)

        // Optional watermark
        if (project.showWatermark && project.watermarkText.isNotBlank()) {
            drawWatermark(canvas, w, h, scale, project.watermarkText.trim())
        }

        // Preview-only TikTok / YT Shorts UI safe zone guide
        if (showSafeZone) {
            drawSafeZoneOverlay(canvas, w, h, scale)
        }
    }

    private fun drawSceneContent(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
        scene: SceneItem,
        progress: Float,
        localMs: Long,
        bitmapLookup: (String?) -> Bitmap?,
        lowDetail: Boolean
    ) {
        val timeSec = localMs / 1000f
        if (scene.mode == SceneMode.IMAGE_STORY) {
            val bmp = bitmapLookup(scene.imagePath)
            if (bmp != null && !bmp.isRecycled) {
                drawImageWithCameraMotion(canvas, w, h, bmp, scene.cameraMotion, scene.colorFilter, progress, timeSec)
                drawReadabilityOverlay(canvas, w, h, scene.palette)
                return
            }
        }

        // Motion graphics or fallback illustrated backdrop if no image picked yet
        drawGradientBase(canvas, w, h, scene.palette, timeSec)
        when (scene.motionTemplate) {
            MotionTemplate.GRADIENT_PARTICLES -> drawBokehParticles(canvas, w, h, scale, scene.palette, timeSec, lowDetail)
            MotionTemplate.NEON_GRID -> drawNeonGrid(canvas, w, h, scale, scene.palette, timeSec, lowDetail)
            MotionTemplate.KINETIC_TYPO -> drawKineticAccentBars(canvas, w, h, scale, scene.palette, progress, timeSec)
            MotionTemplate.STARFIELD -> drawStarfield(canvas, w, h, scale, scene.palette, timeSec, lowDetail)
            MotionTemplate.WAVE_ENERGY -> drawWaveEnergy(canvas, w, h, scale, scene.palette, timeSec, lowDetail)
            MotionTemplate.QUIZ_COUNTDOWN -> drawQuizCountdown(canvas, w, h, scale, scene.palette, progress, timeSec)
        }
        drawVignette(canvas, w, h)
    }

    private fun drawGradientBase(canvas: Canvas, w: Float, h: Float, palette: AccentPalette, timeSec: Float) {
        bgPaint.shader = LinearGradient(
            0f,
            0f,
            w * (0.4f + 0.3f * sin(timeSec * 0.7f)),
            h,
            palette.bgTopHex.toInt(),
            palette.bgBottomHex.toInt(),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Soft glowing ambient orbs
        val orb1X = w * (0.28f + 0.14f * sin(timeSec * 0.5f))
        val orb1Y = h * (0.26f + 0.08f * cos(timeSec * 0.45f))
        bgPaint.shader = RadialGradient(
            orb1X, orb1Y, w * 0.65f,
            withAlpha(palette.primaryHex.toInt(), 92),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(orb1X, orb1Y, w * 0.65f, bgPaint)

        val orb2X = w * (0.76f + 0.10f * cos(timeSec * 0.6f))
        val orb2Y = h * (0.70f + 0.09f * sin(timeSec * 0.5f))
        bgPaint.shader = RadialGradient(
            orb2X, orb2Y, w * 0.60f,
            withAlpha(palette.secondaryHex.toInt(), 86),
            Color.TRANSPARENT,
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(orb2X, orb2Y, w * 0.60f, bgPaint)
        bgPaint.shader = null
    }

    private fun drawBokehParticles(
        canvas: Canvas, w: Float, h: Float, scale: Float,
        palette: AccentPalette, t: Float, lowDetail: Boolean = false
    ) {
        val c1 = palette.primaryHex.toInt()
        val c2 = palette.secondaryHex.toInt()
        for (i in 0 until if (lowDetail) 12 else 26) {
            val seed = (i * 137.5f)
            val speed = 0.055f + (i % 5) * 0.018f
            val px = ((sin(seed) * 0.5f + 0.5f) + 0.05f * sin(t * 0.8f + i)) * w
            val py = (((cos(seed * 1.3f) * 0.5f + 0.5f) - t * speed) % 1f).let {
                if (it < 0f) it + 1f else it
            } * h
            val r = (8f + (i % 6) * 7f) * scale
            val alpha = (48 + (i % 4) * 28).coerceAtMost(155)
            shapePaint.color = withAlpha(if (i % 2 == 0) c1 else c2, alpha)
            canvas.drawCircle(px, py, r, shapePaint)
        }
    }

    private fun drawNeonGrid(
        canvas: Canvas, w: Float, h: Float, scale: Float,
        palette: AccentPalette, t: Float, lowDetail: Boolean = false
    ) {
        val horizonY = h * 0.56f
        val primary = palette.primaryHex.toInt()
        val secondary = palette.secondaryHex.toInt()

        // Glowing synth sun
        val sunR = w * 0.24f
        bgPaint.shader = LinearGradient(
            w * 0.5f, horizonY - sunR * 1.7f,
            w * 0.5f, horizonY,
            primary, secondary,
            Shader.TileMode.CLAMP
        )
        canvas.save()
        canvas.clipRect(0f, 0f, w, horizonY)
        canvas.drawCircle(w * 0.5f, horizonY - sunR * 0.25f, sunR, bgPaint)
        bgPaint.shader = null
        // Sun slice stripes
        shapePaint.color = palette.bgBottomHex.toInt()
        for (k in 0 until 5) {
            val sy = horizonY - (k * 24f + 12f) * scale
            canvas.drawRect(w * 0.5f - sunR, sy, w * 0.5f + sunR, sy + (5f + k) * scale, shapePaint)
        }
        canvas.restore()

        // Horizon line glow
        strokePaint.color = withAlpha(primary, 220)
        strokePaint.strokeWidth = 3f * scale
        canvas.drawLine(0f, horizonY, w, horizonY, strokePaint)

        // Perspective vertical rays
        strokePaint.color = withAlpha(primary, 115)
        strokePaint.strokeWidth = 2f * scale
        for (i in -6..6) {
            val bottomX = w * 0.5f + i * w * 0.21f
            canvas.drawLine(w * 0.5f, horizonY, bottomX, h, strokePaint)
        }

        // Scrolling horizontal lines
        val rows = if (lowDetail) 7 else 12
        for (i in 0 until rows) {
            val p = ((i.toFloat() / rows) + t * 0.45f) % 1f
            val y = horizonY + (p * p) * (h - horizonY)
            strokePaint.color = withAlpha(secondary, (55 + p * 165).toInt())
            strokePaint.strokeWidth = (1.5f + p * 2.4f) * scale
            canvas.drawLine(0f, y, w, y, strokePaint)
        }
    }

    private fun drawKineticAccentBars(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
        palette: AccentPalette,
        progress: Float,
        t: Float
    ) {
        val c1 = palette.primaryHex.toInt()
        val c2 = palette.secondaryHex.toInt()

        canvas.save()
        canvas.rotate(-14f, w * 0.5f, h * 0.5f)
        for (i in 0 until 8) {
            val y = (i * h * 0.16f) - h * 0.12f
            val shift = sin(t * 1.4f + i * 0.7f) * w * 0.12f
            val barH = (26f + (i % 3) * 18f) * scale
            shapePaint.color = withAlpha(if (i % 2 == 0) c1 else c2, 34 + (i % 3) * 14)
            canvas.drawRoundRect(-w * 0.2f + shift, y, w * 1.2f + shift, y + barH, barH, barH, shapePaint)
        }
        canvas.restore()

        // Pulsing corner brackets around center title area
        val enter = easeOutBack((progress * 4f).coerceIn(0f, 1f))
        val bx = w * 0.08f
        val by = h * 0.22f
        val bw = w * 0.84f * enter.coerceAtLeast(0.4f)
        val cx = w * 0.5f
        val left = cx - bw * 0.5f
        val right = cx + bw * 0.5f
        val bracket = 44f * scale
        strokePaint.color = withAlpha(c1, 200)
        strokePaint.strokeWidth = 5f * scale
        canvas.drawLine(left, by, left + bracket, by, strokePaint)
        canvas.drawLine(left, by, left, by + bracket, strokePaint)
        canvas.drawLine(right, by, right - bracket, by, strokePaint)
        canvas.drawLine(right, by, right, by + bracket, strokePaint)
    }

    private fun drawStarfield(
        canvas: Canvas, w: Float, h: Float, scale: Float,
        palette: AccentPalette, t: Float, lowDetail: Boolean = false
    ) {
        val cx = w * 0.5f
        val cy = h * 0.44f
        val c1 = palette.primaryHex.toInt()
        for (i in 0 until if (lowDetail) 35 else 75) {
            val angle = (i * 2.39996f)
            val depth = ((t * 0.55f + i * 0.037f) % 1f)
            val dist = depth * depth * max(w, h) * 0.72f
            val prevDist = (depth - 0.05f).coerceAtLeast(0f).let { it * it * max(w, h) * 0.72f }

            val x1 = cx + cos(angle) * dist
            val y1 = cy + sin(angle) * dist
            val x0 = cx + cos(angle) * prevDist
            val y0 = cy + sin(angle) * prevDist

            val alpha = (depth * 240).toInt().coerceIn(25, 245)
            strokePaint.color = if (i % 4 == 0) withAlpha(c1, alpha) else withAlpha(Color.WHITE, alpha)
            strokePaint.strokeWidth = (1.5f + depth * 3.8f) * scale
            canvas.drawLine(x0, y0, x1, y1, strokePaint)
        }
    }

    private fun drawWaveEnergy(
        canvas: Canvas, w: Float, h: Float, scale: Float,
        palette: AccentPalette, t: Float, lowDetail: Boolean = false
    ) {
        val c1 = palette.primaryHex.toInt()
        val c2 = palette.secondaryHex.toInt()

        for (layer in 0 until if (lowDetail) 3 else 5) {
            wavePath.reset()
            val baseY = h * (0.46f + layer * 0.065f)
            val amp = (28f + layer * 10f) * scale
            val freq = 0.0085f + layer * 0.0018f
            val speed = 2.4f + layer * 0.45f
            val step = 16f * scale
            var x = 0f
            while (x <= w + step) {
                val y = baseY + sin(x * freq + t * speed + layer) * amp +
                    cos(x * freq * 0.55f - t * speed * 0.7f) * (amp * 0.4f)
                if (x == 0f) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
                x += step
            }
            strokePaint.color = withAlpha(if (layer % 2 == 0) c1 else c2, 185 - layer * 24)
            strokePaint.strokeWidth = (4.5f - layer * 0.45f) * scale
            canvas.drawPath(wavePath, strokePaint)
        }
    }

    private fun drawQuizCountdown(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
        palette: AccentPalette,
        progress: Float,
        t: Float
    ) {
        drawBokehParticles(canvas, w, h, scale, palette, t * 0.7f)

        val cx = w * 0.5f
        val cy = h * 0.52f
        val radius = 108f * scale
        val rect = RectF(cx - radius, cy - radius, cx + radius, cy + radius)

        // Track ring
        strokePaint.color = withAlpha(Color.WHITE, 45)
        strokePaint.strokeWidth = 18f * scale
        strokePaint.strokeCap = Paint.Cap.ROUND
        canvas.drawOval(rect, strokePaint)

        // Countdown arc
        val remaining = (1f - progress).coerceIn(0f, 1f)
        strokePaint.color = palette.primaryHex.toInt()
        canvas.drawArc(rect, -90f, 360f * remaining, false, strokePaint)
        strokePaint.strokeCap = Paint.Cap.BUTT

        // Inner glowing disc
        shapePaint.color = withAlpha(palette.bgBottomHex.toInt(), 210)
        canvas.drawCircle(cx, cy, radius - 18f * scale, shapePaint)

        // Number 3 -> 2 -> 1 -> checkmark
        val stageProgress = progress.coerceIn(0f, 0.9999f)
        val displayText = when {
            stageProgress < 0.25f -> "3"
            stageProgress < 0.50f -> "2"
            stageProgress < 0.75f -> "1"
            else -> "!"
        }
        val pop = 1f + 0.14f * (1f - ((stageProgress * 4f) % 1f))
        textPaint.color = palette.primaryHex.toInt()
        textPaint.textSize = 98f * scale * pop
        textPaint.typeface = boldTypeface
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.setShadowLayer(18f * scale, 0f, 0f, withAlpha(palette.primaryHex.toInt(), 180))
        val textY = cy - (textPaint.descent() + textPaint.ascent()) * 0.5f
        canvas.drawText(displayText, cx, textY, textPaint)
        textPaint.clearShadowLayer()
    }

    private fun drawImageWithCameraMotion(
        canvas: Canvas,
        w: Float,
        h: Float,
        bitmap: Bitmap,
        motion: CameraMotion,
        filter: ColorFilter,
        progress: Float,
        t: Float
    ) {
        val bw = bitmap.width.toFloat().coerceAtLeast(1f)
        val bh = bitmap.height.toFloat().coerceAtLeast(1f)
        val baseScale = max(w / bw, h / bh)

        val eased = easeInOutSine(progress)
        var zoom = 1.08f
        var tx = 0f
        var ty = 0f
        when (motion) {
            CameraMotion.ZOOM_IN -> zoom = 1.03f + 0.18f * eased
            CameraMotion.ZOOM_OUT -> zoom = 1.22f - 0.18f * eased
            CameraMotion.PAN_LEFT -> {
                zoom = 1.18f
                tx = (0.5f - eased) * w * 0.12f
            }

            CameraMotion.PAN_RIGHT -> {
                zoom = 1.18f
                tx = (eased - 0.5f) * w * 0.12f
            }

            CameraMotion.PULSE -> {
                zoom = 1.10f + 0.06f * sin(t * 3.8f)
            }

            CameraMotion.SHAKE -> {
                zoom = 1.14f
                tx = sin(t * 17f) * w * 0.012f
                ty = cos(t * 13f) * h * 0.008f
            }
        }

        val drawW = bw * baseScale * zoom
        val drawH = bh * baseScale * zoom
        val left = (w - drawW) * 0.5f + tx
        val top = (h - drawH) * 0.5f + ty
        val dst = RectF(left, top, left + drawW, top + drawH)

        imagePaint.colorFilter = buildColorFilter(filter)
        canvas.drawBitmap(bitmap, null, dst, imagePaint)
        imagePaint.colorFilter = null
    }

    private fun buildColorFilter(filter: ColorFilter): ColorMatrixColorFilter? {
        return colorFilterCache[filter]
    }

    private fun drawReadabilityOverlay(canvas: Canvas, w: Float, h: Float, palette: AccentPalette) {
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(
                Color.argb(150, 5, 8, 18),
                Color.argb(40, 5, 8, 18),
                Color.argb(85, 5, 8, 18),
                withAlpha(palette.bgBottomHex.toInt(), 210)
            ),
            floatArrayOf(0f, 0.35f, 0.65f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null
    }

    private fun drawVignette(canvas: Canvas, w: Float, h: Float) {
        vignettePaint.shader = RadialGradient(
            w * 0.5f, h * 0.48f, max(w, h) * 0.68f,
            intArrayOf(Color.TRANSPARENT, Color.argb(145, 0, 0, 0)),
            floatArrayOf(0.55f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, vignettePaint)
        vignettePaint.shader = null
    }

    private fun drawBadgeAndHeadline(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
        scene: SceneItem,
        localMs: Long,
        progress: Float
    ) {
        val enterT = easeOutBack((localMs / 460f).coerceIn(0f, 1f))
        val alpha = ((localMs / 240f).coerceIn(0f, 1f) * 255).toInt()
        val yOffset = (1f - enterT.coerceAtMost(1.08f)) * 42f * scale
        val topY = h * 0.145f + yOffset

        var cursorY = topY
        if (scene.badgeText.isNotBlank()) {
            val badge = scene.badgeText.uppercase().trim()
            textPaint.textSize = 24f * scale
            textPaint.typeface = boldTypeface
            textPaint.textAlign = Paint.Align.CENTER
            textPaint.color = Color.parseColor("#07101C")
            val textW = textPaint.measureText(badge)
            val padH = 26f * scale
            val pillH = 44f * scale
            val rect = RectF(
                w * 0.5f - textW * 0.5f - padH,
                cursorY,
                w * 0.5f + textW * 0.5f + padH,
                cursorY + pillH
            )
            shapePaint.color = withAlpha(scene.palette.primaryHex.toInt(), alpha)
            canvas.drawRoundRect(rect, pillH, pillH, shapePaint)
            textPaint.color = withAlpha(Color.parseColor("#06101C"), alpha)
            val textY = rect.centerY() - (textPaint.descent() + textPaint.ascent()) * 0.5f
            canvas.drawText(badge, w * 0.5f, textY, textPaint)
            cursorY += pillH + 28f * scale
        }

        if (scene.headline.isNotBlank()) {
            val maxW = (w * 0.84f).toInt().coerceAtLeast(100)
            textPaint.textSize = 54f * scale
            textPaint.typeface = boldTypeface
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = withAlpha(Color.WHITE, alpha)
            textPaint.setShadowLayer(
                18f * scale, 0f, 6f * scale,
                withAlpha(Color.BLACK, (alpha * 0.72f).toInt())
            )
            val layout = StaticLayout.Builder.obtain(
                scene.headline,
                0,
                scene.headline.length,
                textPaint,
                maxW
            )
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, 1.06f)
                .setIncludePad(false)
                .build()

            canvas.save()
            val subtleScale = 0.94f + 0.06f * enterT.coerceIn(0f, 1.12f) + 0.015f * progress
            canvas.translate(w * 0.5f, cursorY + layout.height * 0.5f)
            canvas.scale(subtleScale, subtleScale)
            canvas.translate(-maxW * 0.5f, -layout.height * 0.5f)
            layout.draw(canvas)
            canvas.restore()
            textPaint.clearShadowLayer()
        }
    }

    private fun drawDynamicSubtitles(
        canvas: Canvas,
        w: Float,
        h: Float,
        scale: Float,
        project: VideoProject,
        scene: SceneItem,
        progress: Float
    ) {
        val raw = scene.narration.trim()
        if (raw.isEmpty()) return

        val words = raw.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return

        // Typewriter mode progressively reveals words instead of fixed 4-word chunks.
        val shownWords = if (project.subtitleTypewriter) {
            val visible = (ceil(progress.toDouble() * words.size).toInt()).coerceIn(1, words.size)
            words.subList(0, visible)
        } else words
        val activeGlobalIndex = (progress * words.size).toInt().coerceIn(0, shownWords.lastIndex)
        val chunkSize = 4
        val chunkIndex = activeGlobalIndex / chunkSize
        val startIdx = min(chunkIndex * chunkSize, shownWords.lastIndex)
        val endIdx = min(startIdx + chunkSize, shownWords.size)
        val chunkWords = shownWords.subList(startIdx, endIdx)
        val activeLocalIndex = (activeGlobalIndex - startIdx).coerceIn(0, chunkWords.lastIndex)

        val fontSize = 38f * scale * project.subtitleScale.coerceIn(0.75f, 1.35f)
        textPaint.textSize = fontSize
        textPaint.typeface = fontCache[project.subtitleFont] ?: boldTypeface
        textPaint.textAlign = Paint.Align.LEFT

        val maxLineW = w * 0.80f
        val spaceW = textPaint.measureText(" ")

        // Wrap words into 1 or 2 centered lines
        val lines = mutableListOf<MutableList<Pair<Int, String>>>()
        var currentLine = mutableListOf<Pair<Int, String>>()
        var currentWidth = 0f
        chunkWords.forEachIndexed { idx, word ->
            val wordW = textPaint.measureText(word)
            val needed = if (currentLine.isEmpty()) wordW else spaceW + wordW
            if (currentLine.isNotEmpty() && currentWidth + needed > maxLineW) {
                lines.add(currentLine)
                currentLine = mutableListOf(idx to word)
                currentWidth = wordW
            } else {
                currentLine.add(idx to word)
                currentWidth += needed
            }
        }
        if (currentLine.isNotEmpty()) lines.add(currentLine)

        val lineHeight = fontSize * 1.32f
        val totalH = lines.size * lineHeight
        val centerY = h * project.subtitlePosition.yFraction
        val startY = centerY - totalH * 0.5f

        val activeColor = when (project.subtitleStyle) {
            SubtitleStyle.KARAOKE_YELLOW -> Color.parseColor("#FACC15")
            SubtitleStyle.PILL_BOX -> scene.palette.primaryHex.toInt()
            SubtitleStyle.NEON_GLOW -> scene.palette.primaryHex.toInt()
            SubtitleStyle.MINIMAL -> Color.WHITE
        }

        // Background pill for PILL_BOX style
        if (project.subtitleStyle == SubtitleStyle.PILL_BOX) {
            val widest = lines.maxOf { line ->
                line.sumOf { textPaint.measureText(it.second).toDouble() }.toFloat() +
                    (line.size - 1).coerceAtLeast(0) * spaceW
            }
            val padX = 28f * scale
            val padY = 18f * scale
            val box = RectF(
                w * 0.5f - widest * 0.5f - padX,
                startY - padY,
                w * 0.5f + widest * 0.5f + padX,
                startY + totalH + padY * 0.65f
            )
            shapePaint.color = Color.argb(196, 8, 12, 24)
            canvas.drawRoundRect(box, 24f * scale, 24f * scale, shapePaint)
            strokePaint.color = withAlpha(scene.palette.primaryHex.toInt(), 120)
            strokePaint.strokeWidth = 2.5f * scale
            canvas.drawRoundRect(box, 24f * scale, 24f * scale, strokePaint)
        }

        lines.forEachIndexed { lineIdx, line ->
            val lineW = line.sumOf { textPaint.measureText(it.second).toDouble() }.toFloat() +
                (line.size - 1).coerceAtLeast(0) * spaceW
            var x = w * 0.5f - lineW * 0.5f
            val baseline = startY + lineIdx * lineHeight + fontSize * 0.92f

            line.forEach { (localIdx, word) ->
                val isActive = localIdx == activeLocalIndex
                val wordW = textPaint.measureText(word)

                if (isActive && project.subtitleStyle == SubtitleStyle.KARAOKE_YELLOW) {
                    val padH = 9f * scale
                    val bgRect = RectF(
                        x - padH,
                        baseline - fontSize * 0.90f,
                        x + wordW + padH,
                        baseline + fontSize * 0.22f
                    )
                    shapePaint.color = activeColor
                    canvas.drawRoundRect(bgRect, 12f * scale, 12f * scale, shapePaint)
                    textPaint.color = Color.parseColor("#0B0F1A")
                    textPaint.clearShadowLayer()
                    canvas.drawText(word, x, baseline, textPaint)
                } else {
                    if (isActive && project.subtitleStyle == SubtitleStyle.NEON_GLOW) {
                        textPaint.setShadowLayer(22f * scale, 0f, 0f, activeColor)
                    } else {
                        textPaint.setShadowLayer(12f * scale, 0f, 4f * scale, Color.argb(210, 0, 0, 0))
                    }
                    textPaint.color = if (isActive) activeColor else Color.argb(238, 255, 255, 255)
                    canvas.drawText(word, x, baseline, textPaint)
                    textPaint.clearShadowLayer()
                }
                x += wordW + spaceW
            }
        }
    }

    private fun drawProgressBar(
        canvas: Canvas,
        w: Float,
        scale: Float,
        bounds: List<Triple<SceneItem, Long, Long>>,
        currentIndex: Int,
        progress: Float,
        palette: AccentPalette
    ) {
        val count = bounds.size.coerceAtLeast(1)
        val marginX = 24f * scale
        val gap = 8f * scale
        val barY = 30f * scale
        val barH = 6f * scale
        val segW = (w - marginX * 2f - gap * (count - 1)) / count

        for (i in 0 until count) {
            val left = marginX + i * (segW + gap)
            val rect = RectF(left, barY, left + segW, barY + barH)
            shapePaint.color = Color.argb(80, 255, 255, 255)
            canvas.drawRoundRect(rect, barH, barH, shapePaint)

            val fill = when {
                i < currentIndex -> 1f
                i == currentIndex -> progress
                else -> 0f
            }
            if (fill > 0f) {
                val fillRect = RectF(left, barY, left + segW * fill, barY + barH)
                shapePaint.color = palette.primaryHex.toInt()
                canvas.drawRoundRect(fillRect, barH, barH, shapePaint)
            }
        }
    }

    private fun drawWatermark(canvas: Canvas, w: Float, h: Float, scale: Float, text: String) {
        textPaint.textSize = 20f * scale
        textPaint.typeface = boldTypeface
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.argb(175, 255, 255, 255)
        textPaint.setShadowLayer(6f * scale, 0f, 2f * scale, Color.argb(180, 0, 0, 0))
        canvas.drawText(text, w * 0.5f, h * 0.088f, textPaint)
        textPaint.clearShadowLayer()
    }

    private fun drawSafeZoneOverlay(canvas: Canvas, w: Float, h: Float, scale: Float) {
        if (lastDashScale != scale) {
            dashPaint.color = Color.argb(135, 250, 204, 21)
            dashPaint.strokeWidth = 2f * scale
            dashPaint.pathEffect = DashPathEffect(floatArrayOf(12f * scale, 10f * scale), 0f)
            lastDashScale = scale
        }
        tempRect.set(w * 0.04f, h * 0.11f, w * 0.84f, h * 0.78f)
        canvas.drawRoundRect(tempRect, 18f * scale, 18f * scale, dashPaint)

        // Right-side TikTok/Shorts button guide
        shapePaint.color = Color.argb(55, 250, 204, 21)
        for (i in 0 until 4) {
            val cy = h * (0.48f + i * 0.08f)
            canvas.drawCircle(w * 0.92f, cy, 18f * scale, shapePaint)
        }
        textPaint.textSize = 18f * scale
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Color.argb(190, 250, 204, 21)
        canvas.drawText("Area aman teks Shorts/TikTok", w * 0.06f, h * 0.10f, textPaint)
    }

    private fun drawEmptyState(canvas: Canvas, w: Float, h: Float, scale: Float) {
        textPaint.textSize = 32f * scale
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Color.WHITE
        canvas.drawText("Tambahkan adegan untuk mulai", w * 0.5f, h * 0.5f, textPaint)
    }

    private fun withAlpha(color: Int, alpha: Int): Int {
        return Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun easeOutCubic(x: Float): Float {
        val inv = 1f - x.coerceIn(0f, 1f)
        return 1f - inv * inv * inv
    }

    private fun easeInOutSine(x: Float): Float {
        return (-(cos(PI * x.coerceIn(0f, 1f)) - 1.0) / 2.0).toFloat()
    }

    private fun easeOutBack(x: Float): Float {
        val t = x.coerceIn(0f, 1f)
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val p = t - 1f
        return 1f + c3 * p * p * p + c1 * p * p
    }
}
