package com.mobnet.vpn

import android.net.VpnService
import android.content.Intent
import android.util.Log

class MobVpnService : VpnService() {

    companion object {
        private const val TAG = "MOB_NET_VPN"
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        Log.i(TAG, "Serviço MOB Net VPN iniciado")

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()

        Log.i(TAG, "Serviço MOB Net VPN encerrado")
    }
}
