package com.example.apiarymanager

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import com.example.apiarymanager.data.*
import com.example.apiarymanager.ui.HiveType
import com.example.apiarymanager.ui.hiveType
import com.example.apiarymanager.ui.workLabel
import org.junit.Assert.*
import org.junit.Test

class ReleaseResourcesTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun launcherNameAndLayers() {
        val manager = context.packageManager
        assertEquals("com.example.apiarymanager", context.packageName)
        assertEquals("Учёт пчелиных ульев", manager.getApplicationLabel(context.applicationInfo).toString())
        val launch = requireNotNull(manager.getLaunchIntentForPackage(context.packageName))
        val icon = manager.getActivityIcon(launch)
        assertVisible(icon)
        if (Build.VERSION.SDK_INT >= 26) {
            assertTrue(icon is AdaptiveIconDrawable)
            assertVisible((icon as AdaptiveIconDrawable).foreground)
            if (Build.VERSION.SDK_INT >= 33) assertVisible(requireNotNull(icon.monochrome))
        }
    }

    private fun assertVisible(image: Drawable) {
        val bitmap = Bitmap.createBitmap(108, 108, Bitmap.Config.ARGB_8888)
        image.setBounds(0, 0, 108, 108)
        image.draw(Canvas(bitmap))
        val pixels = IntArray(108 * 108)
        bitmap.getPixels(pixels, 0, 108, 0, 0, 108, 108)
        assertTrue(pixels.any { it ushr 24 != 0 })
        assertTrue(pixels.distinct().size > 1)
        bitmap.recycle()
    }

    @Test
    fun storedValuesAndFormattedLabels() {
        assertEquals(listOf("Подкормка", "Обработка", "Откачка", "Замена матки", "Кочёвка", "Другое"),
            Work.entries.map { it.stored })
        assertEquals(listOf("кг", "мл", "кг"), Work.entries.mapNotNull { it.unit })
        Work.entries.forEach { assertEquals(context.getString(it.titleRes), context.workLabel(it.stored)) }
        assertEquals(listOf("Дадан", "Рута", "Лежак", "Другой"), HiveType.entries.map { it.stored })
        assertEquals("Нестандартный", context.hiveType("Нестандартный"))
        assertEquals(listOf("Улей", "Матка", "Расплод", "Болезни и вредители", "Другое"),
            PhotoCategory.entries.map { it.stored })
        assertEquals("Вероятность осадков · 35 %", context.getString(R.string.rain, 35))
        assertEquals("2:03", context.getString(R.string.elapsed, 2L, 3L))
        val old = Event(1, 0, "Осенью", false, "", workType = "Обработка", quantity = "5", unit = "кг")
        val normalized = old.compatibleFields(context.getString(R.string.legacy_quantity))
        assertEquals("Прежнее количество · 5 кг", normalized.notes)
        assertNull(normalized.quantity)
    }
}
