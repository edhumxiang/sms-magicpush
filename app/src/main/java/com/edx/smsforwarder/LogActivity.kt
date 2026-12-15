package com.edx.smsforwarder

import android.os.Bundle
import android.view.View
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.ListView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

class LogActivity : AppCompatActivity() {

    private lateinit var listView: ListView
    private lateinit var tvEmpty: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_log)

        listView = findViewById(R.id.listLog)
        tvEmpty = findViewById(R.id.tvEmpty)

        findViewById<Button>(R.id.btnBack).setOnClickListener { finish() }
        findViewById<Button>(R.id.btnClear).setOnClickListener {
            SmsLog.clear(this)
            refresh()
        }
        refresh()
    }

    private fun refresh() {
        val entries = SmsLog.read(this)
        if (entries.isEmpty()) {
            tvEmpty.visibility = View.VISIBLE
            listView.visibility = View.GONE
            return
        }
        tvEmpty.visibility = View.GONE
        listView.visibility = View.VISIBLE
        val lines = entries.map {
            "${it.time}  ${it.sender}\n状态：${it.status}（${it.detail}）\n${it.body}"
        }
        listView.adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, lines)
    }
}
