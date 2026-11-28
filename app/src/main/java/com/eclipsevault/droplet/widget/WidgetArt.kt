package com.eclipsevault.droplet.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.util.LruCache
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import com.eclipsevault.droplet.data.settings.DropletSettings
import com.eclipsevault.droplet.ui.theme.AppThemeMode
import com.eclipsevault.droplet.ui.theme.LivingAppearance
import com.eclipsevault.droplet.ui.theme.LivingArtwork
import com.eclipsevault.droplet.ui.theme.LivingScene
import com.eclipsevault.droplet.ui.theme.LivingWallpaper
import com.eclipsevault.droplet.ui.theme.livingArtworkPosition
import com.eclipsevault.droplet.ui.theme.readableForeground
import com.eclipsevault.droplet.ui.theme.resolveDropletTheme
import kotlin.math.PI
import kotlin.math.sin

internal data class WidgetAppearance(
    val mode: AppThemeMode = AppThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    val living: LivingAppearance = LivingAppearance()
) {
    constructor(settings: DropletSettings) : this(settings.themeMode, settings.dynamicColor, settings.livingAppearance)
}

internal data class WidgetPalette(
    val base: Int, val shadow: Int, val accent: Int, val text: Int, val muted: Int,
    val tile: Int, val control: Int, val onControl: Int, val down: Int, val up: Int, val paused: Int, val track: Int
)

internal fun widgetPalette(context: Context, appearance: WidgetAppearance): WidgetPalette {
    val dark = when (appearance.mode) {
        AppThemeMode.SYSTEM -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        AppThemeMode.LIGHT -> false
        else -> true
    }
    val (scheme, semantic) = resolveDropletTheme(context, appearance.mode, appearance.dynamicColor, appearance.living, dark)
    val base = scheme.background
    val soft = lerp(base, scheme.surfaceContainerHigh, .82f)
    val artPigment = if (appearance.living.enabled) appearance.living.scene.primary else scheme.primary
    val artExtreme = lerp(soft, artPigment, if (appearance.living.highContrast) .08f else .22f)
    val surfaces = listOf(base, soft, artExtreme, scheme.surfaceContainerHighest)
    val goal = if (appearance.living.enabled && appearance.living.highContrast) 7f else 4.5f
    fun text(color: Color) = readableForeground(color, surfaces, goal).toArgb()
    val control = scheme.primaryContainer
    return WidgetPalette(
        base.toArgb(), soft.toArgb(), text(scheme.primary), text(scheme.onSurface), text(scheme.onSurfaceVariant),
        scheme.surfaceContainerHighest.toArgb(), control.toArgb(),
        readableForeground(scheme.onPrimaryContainer, listOf(control), goal).toArgb(),
        text(semantic.downloadingOnContainer), text(semantic.seedingOnContainer), text(semantic.pausedOnContainer),
        lerp(scheme.surfaceContainerHighest, scheme.outline, .38f).toArgb()
    )
}

internal data class WidgetRate(val down: Long, val up: Long)

internal object WidgetArt {
    private data class Backdrop(val palette: WidgetPalette, val setup: LivingAppearance, val tall: Boolean, val frame: Int)
    private val backgrounds = LruCache<Backdrop, Bitmap>(16)

    fun backdrop(palette: WidgetPalette, setup: LivingAppearance, tall: Boolean, frame: Int): Bitmap {
        val key = Backdrop(palette, setup, tall, frame)
        backgrounds.get(key)?.let { return it }
        val bitmap = Bitmap.createBitmap(232, if (tall) 218 else 143, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = bitmap.width.toFloat()
        val h = bitmap.height.toFloat()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.shader = LinearGradient(0f, 0f, w, h, palette.base, palette.shadow, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        val scene = setup.scene
        val phase = frame * 2f * PI.toFloat() / 12f
        val wallpaper = setup.enabled && setup.wallpaper != LivingWallpaper.SOLID
        val artwork = setup.enabled && (setup.cards != LivingArtwork.OFF || setup.panels != LivingArtwork.OFF)
        val strength = when {
            !setup.enabled -> .085f
            wallpaper -> (.22f - setup.shading * .10f) * (.70f + .30f * setup.brightness)
            artwork -> .16f * setup.artworkStrength
            else -> 0f
        }.coerceAtMost(if (setup.highContrast) .08f else .22f)
        val tint = if (setup.enabled) scene.primary.toArgb() else palette.accent
        val accent = if (setup.enabled) scene.tertiary.toArgb() else palette.down
        val displacement = if (setup.enabled && setup.sceneMotion.currents) sin(phase) * setup.travel * setup.sceneMotion.intensity else 0f

        if (strength > 0f) {
            val (gx, gy) = livingArtworkPosition(setup, phase * 1.2f)
            paint.color = transparent(accent, strength * .45f)
            canvas.drawCircle(w * (if (wallpaper) .78f else gx), h * (if (wallpaper) .42f else gy), w * .20f, paint)
            if (wallpaper && scene == LivingScene.MOONRISE) {
                paint.color = transparent(tint, strength * .65f)
                val ridge = Path().apply {
                    moveTo(0f, h * .85f); lineTo(w * .24f, h * .67f); lineTo(w * .38f, h * .75f)
                    lineTo(w * .62f, h * .46f); lineTo(w, h * .77f); lineTo(w, h); lineTo(0f, h); close()
                }
                canvas.drawPath(ridge, paint)
            }
            repeat(3) { index ->
                val y = h * (.77f + index * .085f)
                val drift = h * .06f * displacement
                paint.color = transparent(tint, strength * (.55f - index * .095f))
                val wave = Path().apply {
                    moveTo(0f, y + drift)
                    cubicTo(w * .33f, y - h * .30f, w * .61f, y + h * .22f, w, y - h * .19f + drift)
                    lineTo(w, h); lineTo(0f, h); close()
                }
                canvas.drawPath(wave, paint)
            }
            if (wallpaper && setup.sceneMotion.highlights) {
                paint.color = transparent(accent, strength * (.45f + sin(phase) * .15f))
                repeat(9) { index ->
                    val x = w * ((index * 43 % 91) / 100f + .04f)
                    val y = h * ((index * 19 % 37) / 100f + .31f)
                    canvas.drawCircle(x, y, if (index % 3 == 0) 1.2f else .75f, paint)
                }
            }
        }
        paint.color = transparent(palette.accent, if (setup.highContrast) .38f else .23f)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1f
        canvas.drawRoundRect(.5f, .5f, w - .5f, h - .5f, 20f, 20f, paint)
        backgrounds.put(key, bitmap)
        return bitmap
    }

    fun track(palette: WidgetPalette, accent: Int, percent: Int, ring: Boolean): Bitmap {
        val bitmap = Bitmap.createBitmap(if (ring) 96 else 168, if (ring) 96 else 8, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = palette.track }
        if (ring) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 7f
            paint.strokeCap = Paint.Cap.ROUND
            val box = RectF(7f, 7f, 89f, 89f)
            canvas.drawOval(box, paint)
            paint.color = accent
            if (percent > 0) canvas.drawArc(box, -90f, percent * 3.6f, false, paint)
        } else {
            canvas.drawRoundRect(0f, 0f, 168f, 8f, 4f, 4f, paint)
            paint.color = accent
            if (percent > 0) canvas.drawRoundRect(0f, 0f, 168f * percent / 100f, 8f, 4f, 4f, paint)
        }
        return bitmap
    }

    fun graph(palette: WidgetPalette, rates: List<WidgetRate>): Bitmap {
        val bitmap = Bitmap.createBitmap(280, 70, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = transparent(palette.muted, .22f)
        repeat(3) { index -> canvas.drawLine(2f, 19f + index * 22f, 278f, 19f + index * 22f, paint) }
        val max = (rates.maxOfOrNull { maxOf(it.down, it.up) } ?: 0L).coerceAtLeast(1).toFloat()
        fun trace(color: Int, series: (WidgetRate) -> Long) {
            val path = Path()
            rates.forEachIndexed { index, item ->
                val x = 2f + index * 275f / (rates.size - 1)
                val y = 62f - (series(item).coerceAtLeast(0) / max) * 55f
                if (index == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            paint.color = color
            paint.strokeJoin = Paint.Join.ROUND
            paint.strokeCap = Paint.Cap.ROUND
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.8f
            canvas.drawPath(path, paint)
        }
        if (rates.size >= 2) {
            trace(palette.up, WidgetRate::up)
            trace(palette.down, WidgetRate::down)
        }
        return bitmap
    }

    private fun transparent(color: Int, alpha: Float): Int =
        (color and 0x00FFFFFF) or ((alpha.coerceIn(0f, 1f) * 255).toInt() shl 24)
}
