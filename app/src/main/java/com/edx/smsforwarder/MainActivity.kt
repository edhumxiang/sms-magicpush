package com.edx.smsforwarder

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.switchmaterial.SwitchMaterial
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var switchEnabled: SwitchMaterial
    private lateinit var tvServiceState: TextView
    private lateinit var tvSmsStatus: TextView
    private lateinit var btnGrantSms: Button
    private lateinit var tvNotifStatus: TextView
    private lateinit var btnGrantNotif: Button
    private lateinit var tvBatteryStatus: TextView
    private lateinit var btnBattery: Button
    private var refreshing = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        switchEnabled = findViewById(R.id.switchEnabled)
        tvServiceState = findViewById(R.id.tvServiceState)
        tvSmsStatus = findViewById(R.id.tvSmsStatus)
        btnGrantSms = findViewById(R.id.btnGrantSms)
        tvNotifStatus = findViewById(R.id.tvNotifStatus)
        btnGrantNotif = findViewById(R.id.btnGrantNotif)
        tvBatteryStatus = findViewById(R.id.tvBatteryStatus)
        btnBattery = findViewById(R.id.btnBattery)

        findViewById<Button>(R.id.btnGuide).setOnClickListener { showGuideDialog() }
        findViewById<Button>(R.id.btnSettings).setOnClickListener {
            startActivity(Intent(this, SettingsActivity::class.java))
        }
        findViewById<Button>(R.id.btnLog).setOnClickListener {
            startActivity(Intent(this, LogActivity::class.java))
        }

        switchEnabled.setOnCheckedChangeListener { _, checked ->
            if (refreshing) return@setOnCheckedChangeListener
            lifecycleScope.launch {
                val old = ConfigCache.ensure(this@MainActivity)
                val cfg = old.copy(enabled = checked)
                Prefs.save(this@MainActivity, cfg)
                ConfigCache.update(cfg)
                if (checked) {
                    if (hasSmsPermission()) {
                        KeepAliveService.start(this@MainActivity)
                    } else {
                        Toast.makeText(this@MainActivity, "请先授予短信权限", Toast.LENGTH_LONG).show()
                    }
                } else {
                    KeepAliveService.start(this@MainActivity, KeepAliveService.ACTION_STOP)
                }
                refresh()
                // 服务启停是异步的，立即查询可能拿到过渡态，稍后按真实状态再校正一次
                kotlinx.coroutines.delay(800)
                refresh()
            }
        }

        btnGrantSms.setOnClickListener {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.RECEIVE_SMS), REQ_SMS
            )
        }
        btnGrantNotif.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ActivityCompat.requestPermissions(
                    this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF
                )
            }
        }
        btnBattery.setOnClickListener { requestIgnoreBattery() }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        lifecycleScope.launch {
            val cfg = ConfigCache.ensure(this@MainActivity)
            refreshing = true
            switchEnabled.isChecked = cfg.enabled
            refreshing = false

            tvServiceState.text = if (KeepAliveService.isRunning(this@MainActivity)) "服务状态：运行中 ✓" else "服务状态：已停止"
            tvSmsStatus.text = if (hasSmsPermission()) "已授予 ✓" else "未授予 ✗"
            btnGrantSms.isEnabled = !hasSmsPermission()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                tvNotifStatus.visibility = View.VISIBLE
                btnGrantNotif.visibility = View.VISIBLE
                val granted = ContextCompat.checkSelfPermission(
                    this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                tvNotifStatus.text = if (granted) "已授予 ✓" else "未授予（不影响转发）"
                btnGrantNotif.isEnabled = !granted
            } else {
                tvNotifStatus.visibility = View.GONE
                btnGrantNotif.visibility = View.GONE
            }

            val pm = getSystemService(PowerManager::class.java)
            val ignoring = pm.isIgnoringBatteryOptimizations(packageName)
            tvBatteryStatus.text = if (ignoring) "已加入白名单 ✓" else "未豁免 ✗（可能被杀后台）"
        }
    }

    private fun hasSmsPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECEIVE_SMS) ==
            PackageManager.PERMISSION_GRANTED

    private fun requestIgnoreBattery() {
        val pm = getSystemService(PowerManager::class.java)
        if (pm.isIgnoringBatteryOptimizations(packageName)) {
            Toast.makeText(this, "已在白名单中", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            startActivity(
                Intent(
                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                    Uri.parse("package:$packageName")
                )
            )
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "请在系统设置中手动允许", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun showGuideDialog() {
        val msg = """
            为保证后台常驻，请在手机厂商设置中开启自启动/后台运行：

            · 小米/红米：设置 → 应用设置 → 授权管理 → 自启动管理 → 允许本应用；省电策略设为「无限制」
            · 华为/荣耀：设置 → 应用 → 应用启动管理 → 关闭「自动管理」，勾选允许自启动、后台活动
            · OPPO：设置 → 电池 → 应用耗电管理 → 允许后台运行；设置 → 应用管理 → 自动启动 → 允许
            · vivo：i管家 → 应用管理 → 自启动 → 允许；设置 → 电池 → 后台耗电管理 → 允许后台高耗电
            · 三星：设置 → 电池 → 后台使用限制 → 关闭「未使用的应用置于休眠」；应用程序 → 本应用 → 电池 → 不受限制

            另外建议在系统「最近任务」中将本应用锁定。
        """.trimIndent()
        AlertDialog.Builder(this)
            .setTitle("厂商自启动设置指引")
            .setMessage(msg)
            .setPositiveButton("知道了", null)
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_SMS && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            lifecycleScope.launch {
                val cfg = ConfigCache.ensure(this@MainActivity)
                if (cfg.enabled) KeepAliveService.start(this@MainActivity)
                refresh()
            }
        } else {
            refresh()
        }
    }

    companion object {
        private const val REQ_SMS = 100
        private const val REQ_NOTIF = 101
    }
}
