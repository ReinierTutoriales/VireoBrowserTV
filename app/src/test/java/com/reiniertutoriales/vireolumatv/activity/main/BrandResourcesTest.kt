package com.reiniertutoriales.vireolumatv.activity.main

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.LayerDrawable
import android.graphics.drawable.VectorDrawable
import android.os.Build
import com.reiniertutoriales.vireolumatv.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "mdpi")
class BrandResourcesTest {
    @Config(sdk = [24, 25])
    @Test fun legacyTvLaunchersKeepTheirRequiredLogicalSizes() {
        val app = RuntimeEnvironment.getApplication()
        val icon = app.getDrawable(R.mipmap.ic_launcher)!!
        assertEquals(48, icon.intrinsicWidth)
        assertEquals(48, icon.intrinsicHeight)
        val banner = app.getDrawable(R.mipmap.tv_banner)!!
        assertEquals(160, banner.intrinsicWidth)
        assertEquals(90, banner.intrinsicHeight)
    }

    @Test fun inAppArtworkCoversItsComposeBoundsAtMdpi() {
        val app = RuntimeEnvironment.getApplication()
        val mark = app.getDrawable(R.drawable.brand_lockup)!!
        assertEquals(320, mark.intrinsicWidth)
        assertEquals(137, mark.intrinsicHeight)
        val symbol = app.getDrawable(R.drawable.brand_symbol)!!
        assertTrue(symbol is VectorDrawable)
        assertTrue(app.getDrawable(R.drawable.brand_logo) is VectorDrawable)
        assertEquals(26, symbol.intrinsicWidth)
        assertEquals(26, symbol.intrinsicHeight)
    }

    @Test fun materialBrandPairsKeepReadableContrast() {
        val app = RuntimeEnvironment.getApplication()
        fun luminance(color: Int): Double {
            fun channel(shift: Int): Double {
                val value = (color shr shift and 255) / 255.0
                return if (value <= 0.04045) value / 12.92 else Math.pow((value + 0.055) / 1.055, 2.4)
            }
            return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
        }
        for ((foreground, background) in listOf(
            R.color.brand_foreground to R.color.brand_on_primary,
            R.color.brand_on_container to R.color.brand_container,
            R.color.on_surface to R.color.background,
            R.color.on_surface_variant to R.color.surface_high,
        )) {
            val a = luminance(app.getColor(foreground))
            val b = luminance(app.getColor(background))
            assertTrue((maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05) >= 4.5)
        }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [26, 34])
    @Test fun bannerLetteringStaysSharpAboveItsNominalSize() {
        val width = 1920
        val banner = RuntimeEnvironment.getApplication().getDrawable(R.mipmap.tv_banner)!!
        val bitmap = Bitmap.createBitmap(width, 1080, Bitmap.Config.ARGB_8888)
        try {
            banner.setBounds(0, 0, width, 1080)
            banner.draw(Canvas(bitmap))
            // Row across the first line at 3x: antialiasing blends one or two pixels per edge,
            // while a scaled bitmap leaves wider ramps and grain.
            val row = (740 until 1760).map { bitmap.getPixel(it, 345) shr 8 and 255 }
            assertTrue("Letters in the row", row.count { it == 255 } > 200)
            assertTrue("Soft lettering edges", row.windowed(3).none { edge -> edge.all { it in 1..254 } })
        } finally { bitmap.recycle() }
    }

    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [26, 28, 33, 37])
    @Test fun adaptiveIconAndTransparentArtworkRenderWithSafeBounds() {
        val app = RuntimeEnvironment.getApplication()
        val icon = app.getDrawable(R.mipmap.ic_launcher)!!
        val banner = app.getDrawable(R.mipmap.tv_banner)!!
        // Lettering and emblem are outlines, so any launcher size stays sharp.
        assertTrue((banner as LayerDrawable).getDrawable(0) is VectorDrawable)
        assertTrue(icon is AdaptiveIconDrawable)
        val background = app.getColor(R.color.brand_background)
        fun render(name: String, drawable: Drawable, width: Int, height: Int) {
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                drawable.setBounds(0, 0, width, height)
                drawable.draw(Canvas(bitmap))
                val pixels = IntArray(width * height)
                bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
                assertTrue("Visible mark in $name", pixels.count { (it shr 8 and 255) > 100 && (it and 255) > 100 && (it shr 16 and 255) < 40 } > width * height / 100)
                if (name == "banner" || name == "about") {
                    // Measure the ring along its horizontal diameter, before the wordmark.
                    val scan = if (name == "banner") 0 until 246 else 0 until 480
                    val ring = scan.filter { x ->
                        val pixel = bitmap.getPixel(x, height / 2)
                        (pixel shr 8 and 255) > 128 && (pixel shr 16 and 255) < 40
                    }
                    val left = if (name == "banner") 65 else 73
                    val diameter = if (name == "banner") 176 else 390
                    assertEquals("$name ring position", left.toDouble(), ring.first().toDouble(), 3.0)
                    assertEquals("$name ring diameter", diameter.toDouble(), (ring.last() - ring.first() + 1).toDouble(), 4.0)
                }
                if (drawable is AdaptiveIconDrawable) {
                    assertTrue("Adaptive backdrop", pixels.count { it == background } > width * height / 100)
                } else if (name == "banner") {
                    val art = pixels.indices.filter { (pixels[it] shr 8 and 255) > 85 }
                    assertEquals("Banner artwork bounds", listOf(65, 91, 580, 268), listOf(
                        art.minOf { it % width }, art.minOf { it / width }, art.maxOf { it % width }, art.maxOf { it / width }))
                    assertTrue("The launcher must not show a second card behind the logo",
                        pixels.all { (it ushr 24) == 255 })
                    for (x in listOf(0, width - 1)) {
                        for (y in listOf(0, height - 1)) {
                            assertEquals(background, bitmap.getPixel(x, y))
                        }
                    }
                } else {
                    for (x in listOf(width / 80, width - width / 80 - 1)) {
                        for (y in listOf(height / 40, height - height / 40 - 1)) {
                            assertTrue("Transparent corner in $name", (bitmap.getPixel(x, y) ushr 24) < 8)
                        }
                    }
                }
                val output = File("build/reports/ui/brand-$name-api-${Build.VERSION.SDK_INT}.png")
                output.parentFile!!.mkdirs()
                output.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            } finally { bitmap.recycle() }
        }
        render("icon", icon, 320, 320)
        render("banner", banner, 640, 360)
        render("favicon", app.getDrawable(R.drawable.brand_symbol)!!, 104, 104)
        render("internal", app.getDrawable(R.drawable.brand_logo)!!, 320, 320)
        render("about", app.getDrawable(R.drawable.brand_lockup)!!, 1280, 548)
    }
}
