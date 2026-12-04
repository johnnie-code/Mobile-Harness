package com.jarves.mh.diagnostics

import android.app.Activity
import android.os.Bundle
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.jarves.mh.MainActivity

/** Native UI so a Compose startup failure cannot hide its own report. */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val report = CrashReport(filesDir)
        val text = runCatching { report.read() }.getOrDefault("Crash report unavailable")
        val dark = resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
        val background = android.graphics.Color.parseColor(if(dark) "#10121B" else "#F6F5FC")
        val foreground = android.graphics.Color.parseColor(if(dark) "#E5E6F2" else "#1B1C2B")
        fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(20))
            setBackgroundColor(background)
        }
        content.addView(TextView(this).apply {
            this.text = "Let’s get you back to work."
            textSize = 28f; setTextColor(foreground); setTypeface(typeface,android.graphics.Typeface.BOLD)
            setPadding(0,0,0,dp(16)); isAccessibilityHeading = true
        })
        content.addView(TextView(this).apply {
            this.text = "kage stopped unexpectedly. Your workspace data is kept. Copy or share the report to help investigate."
            textSize = 16f; setTextColor(foreground); setPadding(0,0,0,dp(16))
        })
        fun button(label: String, action: () -> Unit) {
            content.addView(Button(this).apply { this.text = label; minHeight=dp(48); isAllCaps=false; setOnClickListener { action() } })
        }
        button("Copy report") {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Crash report", text))
        }
        button("Share report") {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text)
            }, "Share crash report"))
        }
        button("Continue to app") {
            report.acknowledge()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        }
        content.addView(ScrollView(this).apply { addView(TextView(this@CrashActivity).apply { this.text = text; textSize=13f; setTextColor(foreground); typeface=android.graphics.Typeface.MONOSPACE; setPadding(0,dp(16),0,0); setTextIsSelectable(true) }) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(content)
    }
}
