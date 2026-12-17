package com.edx.smsforwarder

import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var etServer: EditText
    private lateinit var etToken: EditText
    private lateinit var etTitle: EditText
    private lateinit var etContent: EditText
    private lateinit var swFilter: SwitchMaterial
    private lateinit var rgMode: RadioGroup
    private lateinit var etKeywords: EditText
    private lateinit var etNumbers: EditText
    private lateinit var swIgnoreSsl: SwitchMaterial
    private lateinit var btnTest: Button
    private lateinit var tvTestResult: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        etServer = findViewById(R.id.etServer)
        etToken = findViewById(R.id.etToken)
        etTitle = findViewById(R.id.etTitle)
        etContent = findViewById(R.id.etContent)
        swFilter = findViewById(R.id.swFilter)
        rgMode = findViewById(R.id.rgMode)
        etKeywords = findViewById(R.id.etKeywords)
        etNumbers = findViewById(R.id.etNumbers)
        swIgnoreSsl = findViewById(R.id.swIgnoreSsl)
        btnTest = findViewById(R.id.btnTest)
        tvTestResult = findViewById(R.id.tvTestResult)

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnSave).setOnClickListener { save() }
        btnTest.setOnClickListener { test() }

        lifecycleScope.launch {
            val cfg = Prefs.flow(this@SettingsActivity).first()
            etServer.setText(cfg.serverUrl)
            etToken.setText(cfg.token)
            etTitle.setText(cfg.titleTemplate)
            etContent.setText(cfg.contentTemplate)
            swFilter.isChecked = cfg.filterEnabled
            rgMode.check(if (cfg.filterMode == "only") R.id.rbOnly else R.id.rbExclude)
            etKeywords.setText(cfg.filterKeywords)
            etNumbers.setText(cfg.filterNumbers)
            swIgnoreSsl.isChecked = cfg.ignoreSsl
        }
    }

    private fun readConfig(): Prefs.Config? {
        val url = etServer.text.toString().trim()
        if (url.isEmpty() || (!url.startsWith("http://") && !url.startsWith("https://"))) {
            Toast.makeText(this, "服务地址必须以 http:// 或 https:// 开头", Toast.LENGTH_LONG).show()
            return null
        }
        return Prefs.Config(
            enabled = ConfigCache.config?.enabled ?: false,
            serverUrl = url,
            token = etToken.text.toString().trim(),
            titleTemplate = etTitle.text.toString(),
            contentTemplate = etContent.text.toString(),
            filterEnabled = swFilter.isChecked,
            filterMode = if (rgMode.checkedRadioButtonId == R.id.rbOnly) "only" else "exclude",
            filterKeywords = etKeywords.text.toString(),
            filterNumbers = etNumbers.text.toString(),
            ignoreSsl = swIgnoreSsl.isChecked,
        )
    }

    private fun save() {
        val cfg = readConfig() ?: return
        lifecycleScope.launch {
            Prefs.save(this@SettingsActivity, cfg)
            ConfigCache.update(cfg)
            if (cfg.enabled) KeepAliveService.start(this@SettingsActivity)
            Toast.makeText(this@SettingsActivity, "已保存", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun test() {
        val cfg = readConfig() ?: return
        if (cfg.token.isBlank()) {
            Toast.makeText(this, "请先填写 Token", Toast.LENGTH_LONG).show()
            return
        }
        btnTest.isEnabled = false
        tvTestResult.text = "测试中…"
        lifecycleScope.launch {
            val r = PushClient.push(
                cfg, "测试推送", "这是一条来自「短信转发」的测试消息"
            )
            tvTestResult.text = if (r.ok) "✓ ${r.message}" else "✗ ${r.message}"
            btnTest.isEnabled = true
        }
    }
}
