package com.shilapi.xcertplay

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Separate developer surface, packaged only in simulation. Polling stops when it is hidden. */
class JunsunSimulationActivity : Activity() {
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var status: TextView
    private val palette = DiPlayPalette.DARK
    private val tick = object : Runnable {
        override fun run() { status.text = SimulationRuntime.snapshot(); handler.postDelayed(this, 250) }
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(palette.background)
            setPadding(dp(PANEL_PADDING_DP), dp(PANEL_PADDING_DP), dp(PANEL_PADDING_DP), dp(PANEL_PADDING_DP))
        }
        root.addView(TextView(this).apply {
            text = "Junsun Simulation Mode | tylko debug / simulation"
            textSize = 22f; setTextColor(palette.primaryText); AppType.apply(this, AppType.Weight.SEMIBOLD)
        })
        val compact = resources.configuration.screenWidthDp < COMPACT_WIDTH_DP
        val body = LinearLayout(this).apply { orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL }
        root.addView(body, LinearLayout.LayoutParams(-1, 0, 1f))
        val controls = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(controls) }
        body.addView(scroll, if (compact) LinearLayout.LayoutParams(-1, 0, 0.43f) else LinearLayout.LayoutParams(0, -1, 0.43f))
        fun action(title: String, run: () -> Unit) {
            controls.addView(Button(this).apply {
                text = title; isAllCaps = false
                setTextColor(palette.accentText)
                backgroundTintList = ColorStateList.valueOf(palette.button)
                AppType.apply(this, AppType.Weight.MEDIUM)
                minHeight = dp(CONTROL_HEIGHT_DP)
                setOnClickListener { run(); status.text = SimulationRuntime.snapshot() }
            }, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(CONTROL_GAP_DP) })
        }
        action("Connect (synthetic transport)", SimulationRuntime::connect)
        action("Profil ON — następna sesja") { SimulationRuntime.profile(true) }
        action("Profil OFF — następna sesja") { SimulationRuntime.profile(false) }
        action("Ekran aplikacji / ustawienia") { startActivity(Intent(this, DiPlayActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP).putExtra("page", "home")) }
        SimulationEvent.entries.forEach { event -> action(event.name) { SimulationRuntime.dispatch(event) } }
        status = TextView(this).apply {
            textSize = 14f; setTextColor(palette.primaryText)
            AppType.apply(this, AppType.Weight.REGULAR, tabular = true)
            setPadding(dp(PANEL_PADDING_DP), 0, 0, 0)
            setTextIsSelectable(true)
        }
        body.addView(ScrollView(this).apply { addView(status) }, if (compact) LinearLayout.LayoutParams(-1, 0, 0.57f) else LinearLayout.LayoutParams(0, -1, 0.57f))
        setContentView(root)
    }
    override fun onResume() { super.onResume(); handler.post(tick) }
    override fun onPause() { handler.removeCallbacks(tick); super.onPause() }
    companion object {
        private const val PANEL_PADDING_DP = 16
        private const val CONTROL_HEIGHT_DP = 60
        private const val CONTROL_GAP_DP = 8
        private const val COMPACT_WIDTH_DP = 720
    }
}
