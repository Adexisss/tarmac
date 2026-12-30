package com.shilapi.xcertplay

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView
import com.shilapi.xcertplay.host.R
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class JunsunRecoverySettingsTest {
    @Test fun profileIsOffByDefaultLivesOnlyInAdvancedAndSavingDoesNotReconnect() {
        val activity = Robolectric.buildActivity(DiPlayActivity::class.java).get()
        activity.setTheme(android.R.style.Theme_Material_NoActionBar)
        assertFalse(JunsunRecoverySettings.enabled(activity))
        assertEquals(listOf(SettingsCategory.ADVANCED), SettingsInformationArchitecture.sectionsByCategory
            .filterValues { SettingsSection.JUNSUN_RECOVERY in it }.keys.toList())
        val row = LinearLayout(activity)
        build(activity, row)
        val switch = all(row).filterIsInstance<Switch>().single()
        assertFalse(switch.isChecked)
        switch.isChecked = true
        assertTrue(JunsunRecoverySettings.enabled(activity))
        assertFalse(CarPlayBackgroundSession.hasSession())
        JunsunRecoverySettings.save(activity, false)
    }

    @Test fun compactFullAndRtlAtLargeFontsAndHighDensity() {
        val activity = Robolectric.buildActivity(DiPlayActivity::class.java).get()
        activity.setTheme(android.R.style.Theme_Material_NoActionBar)
        for ((filename, widthDp, localeName) in listOf(
            Triple("compact-en", 360, "en-US"), Triple("full-en", 960, "en-US"), Triple("compact-ar-rtl", 360, "ar-SA"))) {
            val locale = Locale.forLanguageTag(localeName)
            val config = Configuration(activity.resources.configuration).apply {
                fontScale = 1.5f
                densityDpi = if (widthDp == 360) 320 else 160
                setLocale(locale)
                setLayoutDirection(locale)
            }
            @Suppress("DEPRECATION")
            activity.resources.updateConfiguration(config, activity.resources.displayMetrics)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = config.layoutDirection
            }
            build(activity, row)
            assertTrue(all(row).filterIsInstance<TextView>().any {
                it.text.toString() == activity.getString(R.string.settings_junsun_recovery_enabled)
            })
            val width = (widthDp * activity.resources.displayMetrics.density).toInt()
            row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
            row.layout(0, 0, width, row.measuredHeight)
            val bitmap = Bitmap.createBitmap(width, row.measuredHeight, Bitmap.Config.ARGB_8888)
            try {
                row.draw(Canvas(bitmap))
                val directory = File("build/reports/junsun-recovery-ui").apply { mkdirs() }
                File(directory, "$filename.png").outputStream().use { assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            } finally { bitmap.recycle() }
        }
    }

    @Test fun diagnosticsUseOnlyFixedCategoriesAndNumericTiming() {
        val activity = Robolectric.buildActivity(DiPlayActivity::class.java).get()
        DiPlayPreferences.savePhone(activity, "11:22:33:44:55:66", "Private phone")
        JunsunRecoveryDiagnostics.launched(JunsunRecoveryDiagnostics.Source.WARM_RESUME)
        JunsunRecoveryDiagnostics.ended(JunsunRecoveryDiagnostics.End.TRANSPORT)
        JunsunRecoveryDiagnostics.attempt()
        JunsunRecoveryDiagnostics.resumed()
        val report = ReflectionHelpers.callInstanceMethod<String>(activity, "diagnosticReportText",
            ReflectionHelpers.ClassParameter.from(android.content.Context::class.java, activity))
        val lines = report.lineSequence().filter { it.startsWith("Recovery") }.joinToString("\n")
        assertTrue(lines.contains("launch=WARM_RESUME"))
        assertTrue(lines.contains("resumed=true"))
        assertTrue("The last end reason must survive the next attempt", lines.contains("end=TRANSPORT"))
        assertTrue(lines.contains("bluetoothWaitMs="))
        assertFalse(lines.contains("Private phone"))
        assertFalse(lines.contains("11:22:33:44:55:66"))
    }

    @Test fun savingDuringALiveSessionOnlyMarksReconnectNeeded() {
        val activity = Robolectric.buildActivity(DiPlayActivity::class.java).get()
        activity.setTheme(android.R.style.Theme_Material_NoActionBar)
        val controller = org.mockito.Mockito.mock(com.shilapi.xcertplay.orchestration.CarPlayController::class.java)
        val sink = org.mockito.Mockito.mock(com.shilapi.xcertplay.media.AndroidMediaSink::class.java)
        val display = CarPlaySessionDisplay(800, 480, 0, true, true, 800, 480)
        CarPlayBackgroundSession.store(controller, sink, 800, 480, Any(), display) { fail("Saving must not disconnect") }
        try {
            val row = LinearLayout(activity)
            build(activity, row)
            all(row).filterIsInstance<Switch>().single().isChecked = true
            assertTrue(PendingReconnect.isPending(controller))
            assertTrue(JunsunRecoverySettings.enabled(activity))
            assertNull("The existing OFF session must remain OFF", CarPlayBackgroundSession.recoveryPolicy)
            org.mockito.Mockito.verifyNoInteractions(controller, sink)
        } finally {
            PendingReconnect.clear()
            CarPlayBackgroundSession.clear()
            JunsunRecoverySettings.save(activity, false)
        }
    }

    private fun build(activity: DiPlayActivity, row: LinearLayout) {
        DiPlayActivity::class.java.getDeclaredMethod("junsunRecoverySettings", LinearLayout::class.java)
            .apply { isAccessible = true }.invoke(activity, row)
    }
    private fun all(view: View): Sequence<View> = sequence {
        yield(view)
        if (view is ViewGroup) for (i in 0 until view.childCount) yieldAll(all(view.getChildAt(i)))
    }
}
