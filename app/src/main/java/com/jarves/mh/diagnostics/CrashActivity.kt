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
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        content.addView(TextView(this).apply { this.text = "Mobile Harness stopped unexpectedly. Copy or share the report below. Your workspace data is kept." })
        fun button(label: String, action: () -> Unit) {
            content.addView(Button(this).apply { this.text = label; setOnClickListener { action() } })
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
        content.addView(ScrollView(this).apply { addView(TextView(this@CrashActivity).apply { this.text = text; setTextIsSelectable(true) }) }, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(content)
    }
}
