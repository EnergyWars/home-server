package com.wafflehq.lightdeck.data.widget

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network

class NetworkChangeRefreshCallback(private val scheduler: WidgetRefreshScheduler) : ConnectivityManager.NetworkCallback() {

    override fun onAvailable(network: Network) = scheduler.refreshIn(0)

    override fun onLost(network: Network) = scheduler.refreshIn(0)

    fun register(context: Context) {
        context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(this)
    }
}
