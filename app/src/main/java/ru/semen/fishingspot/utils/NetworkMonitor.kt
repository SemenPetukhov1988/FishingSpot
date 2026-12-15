package ru.semen.fishingspot.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.lifecycle.LiveData

class NetworkMonitor(context: Context) : LiveData<Boolean>(true) {

    private val connectivityManager =
        context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
    private val TAG = "NETWORK_MONITOR"

    private val mainHandler = Handler(Looper.getMainLooper())

    // Дебаунс для false: чтобы короткие переключения сетей не мигали
    private val setFalseRunnable = Runnable {
        Log.d(TAG, "❌ Подтверждённое отсутствие сети → postValue(false)")
        postValue(false)
    }

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            Log.d(TAG, "✅ onAvailable: Сеть появилась!")
            mainHandler.removeCallbacks(setFalseRunnable)
            postValue(true)
        }

        override fun onLost(network: Network) {
            Log.d(TAG, "⚠️ onLost: Сеть пропала (проверим через 1.5 сек)")
            // Не сразу false, а с задержкой — вдруг уже подключилась другая сеть
            mainHandler.removeCallbacks(setFalseRunnable)
            mainHandler.postDelayed(setFalseRunnable, 1500)
        }

        override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
            val hasInternet = capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            Log.d(TAG, "🔄 onCapabilitiesChanged: hasInternet=$hasInternet")
            if (hasInternet) {
                mainHandler.removeCallbacks(setFalseRunnable)
                postValue(true)
            }
        }
    }

    override fun onActive() {
        super.onActive()
        Log.d(TAG, "👂 onActive: регистрируем default network callback")
        try {
            connectivityManager.registerDefaultNetworkCallback(networkCallback)
        } catch (e: Exception) {
            Log.e(TAG, "❌ Ошибка регистрации callback: ${e.message}", e)
        }

        // Принудительно проверяем текущий статус
        val currentStatus = isNetworkAvailable()
        Log.d(TAG, "🔍 Первоначальная проверка сети: $currentStatus")
        value = currentStatus
    }

    override fun onInactive() {
        super.onInactive()
        Log.d(TAG, "💤 onInactive: отменяем callback")
        mainHandler.removeCallbacks(setFalseRunnable)
        try {
            connectivityManager.unregisterNetworkCallback(networkCallback)
        } catch (e: Exception) {
            Log.w(TAG, "⚠️ Ошибка отмены callback: ${e.message}")
        }
    }

    private fun isNetworkAvailable(): Boolean {
        val activeNetwork = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        @Volatile
        private var instance: NetworkMonitor? = null

        fun getInstance(context: Context): NetworkMonitor {
            return instance ?: synchronized(this) {
                instance ?: NetworkMonitor(context.applicationContext).also { instance = it }
            }
        }
    }
}