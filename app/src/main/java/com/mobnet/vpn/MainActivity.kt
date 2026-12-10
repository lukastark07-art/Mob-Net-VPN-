package com.mobnet.vpn

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    private var isConnected = false
    private lateinit var status: TextView
    private lateinit var connectButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(30, 30, 30, 30)
            setBackgroundColor(Color.BLACK)
        }

        val title = TextView(this).apply {
            text = "MOB Net VPN"
            textSize = 30f
            setTextColor(Color.RED)
            gravity = Gravity.CENTER
        }

        status = TextView(this).apply {
            text = "Desconectado"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
        }

        connectButton = Button(this).apply {
            text = "CONECTAR"
            setOnClickListener {
                isConnected = !isConnected
                updateStatus()
            }
        }

        layout.addView(title)
        layout.addView(status)
        layout.addView(connectButton)

        setContentView(layout)
    }

    private fun updateStatus() {
        if (isConnected) {
            status.text = "Solicitação de ligação"
            connectButton.text = "DESCONECTAR"
        } else {
            status.text = "Desconectado"
            connectButton.text = "CONECTAR"
        }
    }
}
