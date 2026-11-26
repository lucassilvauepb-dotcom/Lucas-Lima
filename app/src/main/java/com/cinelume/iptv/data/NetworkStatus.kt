package com.cinelume.iptv.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

fun interface NetworkConnectivityChecker {
    fun isOnline(): Boolean
}

class AndroidNetworkConnectivityChecker(
    context: Context
) : NetworkConnectivityChecker {

    private val appContext = context.applicationContext

    override fun isOnline(): Boolean = runCatching {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return@runCatching true
        val activeNetwork = cm.activeNetwork ?: return@runCatching false
        val capabilities = cm.getNetworkCapabilities(activeNetwork) ?: return@runCatching false
        capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }.getOrDefault(true)
}
