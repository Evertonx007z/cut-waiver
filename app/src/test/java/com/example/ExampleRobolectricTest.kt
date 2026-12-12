package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.engine.ColorMath
import com.example.engine.ScopeAnalyzer
import com.example.engine.formatTimecode
import com.example.model.ColorGrade
import com.example.model.WheelGrade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExampleRobolectricTest {

    @Test
    fun `read app name from context`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("Cut Weaver", appName)
    }

    @Test
    fun `formatTimecode formats 30fps timecode accurately`() {
        assertEquals("00:04:15", formatTimecode(4500L, 30))
        assertEquals("01:21:00", formatTimecode(81_000L, 30))
    }

    @Test
    fun `color grade and scope analyzer process pixels`() {
        val bmp = Bitmap.createBitmap(64, 36, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(200, 100, 50))
        val graded = ColorMath.applyPrecisionGrade(
            bmp,
            ColorGrade(
                lift = WheelGrade(hueX = 0.2f, hueY = 0f, luma = 0.05f),
                saturation = 70f,
                contrast = 1.2f
            )
        )
        val scopes = ScopeAnalyzer.analyze(graded)
        assertTrue(scopes.lumaWaveform.any { it > 0f })
        assertTrue(scopes.paradeR.any { it > 0f })
        assertTrue(scopes.vectorscopeGrid.any { it > 0f })
        graded.recycle()
        bmp.recycle()
    }

    @Test
    fun `parametric shape bitmap renders filled pixels for rounded rect and star`() {
        val rectSpec = com.example.model.ClipShapeSpec(
            type = com.example.model.ShapeType.ROUNDED_RECT,
            fillColorHex = 0xFFFF6D00,
            widthFraction = 0.6f,
            heightFraction = 0.6f,
            cornerRadiusDp = 18f
        )
        val bmp = com.example.engine.ShapeAndMaskEngine.renderShapeBitmap(rectSpec, localMs = 0L, w = 120, h = 120)
        assertEquals(120, bmp.width)
        assertEquals(120, bmp.height)
        val centerPixel = bmp.getPixel(60, 60)
        val cornerPixel = bmp.getPixel(2, 2)
        assertTrue("Center of shape should be opaque", Color.alpha(centerPixel) > 200)
        assertEquals("Outside corner should stay transparent", 0, Color.alpha(cornerPixel))
        bmp.recycle()

        val starSpec = com.example.model.ClipShapeSpec(
            type = com.example.model.ShapeType.STAR,
            fillColorHex = 0xFF00E5FF,
            sides = 5,
            innerRadiusRatio = 0.45f
        )
        val starBmp = com.example.engine.ShapeAndMaskEngine.renderShapeBitmap(starSpec, localMs = 0L, w = 120, h = 120)
        assertTrue(Color.alpha(starBmp.getPixel(60, 60)) > 200)
        starBmp.recycle()
    }

    @Test
    fun `multi-layer alpha mask supports ADD, SUBTRACT, and inverted matte logic`() {
        val src = Bitmap.createBitmap(80, 80, Bitmap.Config.ARGB_8888)
        src.eraseColor(Color.WHITE)

        val circleMask = com.example.model.ClipMask(
            id = "m_circle",
            type = com.example.model.MaskType.CIRCLE,
            centerX = 0.5f,
            centerY = 0.5f,
            width = 0.6f,
            height = 0.6f,
            feather = 0f,
            combineMode = com.example.model.MaskCombineMode.ADD,
            scope = com.example.model.MaskScope.ALPHA_CUTOUT,
            rangeStartMs = 0L,
            rangeEndMs = 5000L
        )
        val holeMask = com.example.model.ClipMask(
            id = "m_hole",
            type = com.example.model.MaskType.RECTANGLE,
            centerX = 0.5f,
            centerY = 0.5f,
            width = 0.2f,
            height = 0.2f,
            feather = 0f,
            combineMode = com.example.model.MaskCombineMode.SUBTRACT,
            scope = com.example.model.MaskScope.ALPHA_CUTOUT,
            rangeStartMs = 0L,
            rangeEndMs = 5000L
        )
        val matte = com.example.engine.ShapeAndMaskEngine.buildCombinedAlphaMask(
            src = src,
            masks = listOf(circleMask, holeMask),
            localMs = 500L,
            desiredScope = com.example.model.MaskScope.ALPHA_CUTOUT
        )
        assertTrue(matte != null && matte.size == 80 * 80)
        val centerAlpha = matte!![40 * 80 + 40]
        val ringAlpha = matte[24 * 80 + 40] // outside inner hole, inside circle
        val edgeAlpha = matte[2 * 80 + 2]
        assertTrue("Center punched out by SUBTRACT hole should be ~0, got $centerAlpha", centerAlpha < 0.05f)
        assertTrue("Ring inside circle outside hole should be ~1, got $ringAlpha", ringAlpha > 0.95f)
        assertTrue("Outer corner should be ~0, got $edgeAlpha", edgeAlpha < 0.05f)

        val invertedCircle = circleMask.copy(inverted = true)
        val invMatte = com.example.engine.ShapeAndMaskEngine.buildCombinedAlphaMask(
            src = src,
            masks = listOf(invertedCircle),
            localMs = 500L,
            desiredScope = com.example.model.MaskScope.ALPHA_CUTOUT
        )!!
        assertTrue(invMatte[40 * 80 + 40] < 0.05f)
        assertTrue(invMatte[2 * 80 + 2] > 0.95f)
        src.recycle()
    }

    @Test
    fun `chroma key removes green background while preserving red subject`() {
        val w = 32
        val h = 32
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val color = if (x in 10..21 && y in 10..21) Color.rgb(220, 40, 40) else Color.rgb(0, 235, 30)
                src.setPixel(x, y, color)
            }
        }
        val keyed = com.example.engine.ShapeAndMaskEngine.applyChromaKey(
            src = src,
            keyColorHex = 0xFF00D820L,
            keyMixParam = 0.5f,
            toleranceParam = 0.45f,
            edgeSpillParam = 0.5f
        )
        val bgAlpha = Color.alpha(keyed.getPixel(2, 2))
        val fgAlpha = Color.alpha(keyed.getPixel(16, 16))
        assertTrue("Green background pixel should be keyed out (alpha=$bgAlpha)", bgAlpha < 20)
        assertTrue("Red foreground subject pixel should remain opaque (alpha=$fgAlpha)", fgAlpha > 235)
        keyed.recycle()
        src.recycle()
    }

    @Test
    fun `visual effects pixelate, mirror flip, posterize, radial blur, and glitch vhs modify frames`() {
        val w = 32
        val h = 32
        val src = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val r = if (x < 16) 240 else 30
                val g = (y * 7).coerceIn(0, 255)
                val b = ((x + y) * 3).coerceIn(0, 255)
                src.setPixel(x, y, Color.rgb(r, g, b))
            }
        }

        val fxTypes = listOf(
            com.example.model.EffectType.GLITCH_VHS,
            com.example.model.EffectType.RADIAL_BLUR,
            com.example.model.EffectType.PIXELATE,
            com.example.model.EffectType.MIRROR_FLIP,
            com.example.model.EffectType.POSTERIZE
        )
        for (fx in fxTypes) {
            val out = com.example.engine.ShapeAndMaskEngine.applyVisualEffect(
                src = src,
                type = fx,
                p1 = 0.75f,
                p2 = 0.6f,
                p3 = 0.5f,
                keyColorHex = 0xFF00D820L,
                localMs = 420L
            )
            assertEquals(w, out.width)
            assertEquals(h, out.height)
            var changed = false
            for (y in 0 until h) {
                for (x in 0 until w) {
                    if (out.getPixel(x, y) != src.getPixel(x, y)) {
                        changed = true
                        break
                    }
                }
                if (changed) break
            }
            assertTrue("Expected effect $fx to transform pixels", changed)
            out.recycle()
        }
        src.recycle()
    }
}

