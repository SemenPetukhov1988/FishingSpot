package ru.semen.fishingspot.utils

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat

/**
 * Простой одноразовый помощник для получения текущей GPS-позиции.
 * Работает офлайн (GPS-модуль не требует интернета).
 *
 * Использование:
 *   LocationHelper.getCurrentLocation(
 *       context = requireContext(),
 *       onSuccess = { lat, lon -> ... },
 *       onError = { message -> ... }
 *   )
 */
object LocationHelper {

    private const val TAG = "LOCATION_HELPER"
    private const val TIMEOUT_MS = 10_000L
    private const val FRESH_LOCATION_MS = 60_000L // последний известный фикс считаем свежим, если ему < 60 сек

    /**
     * Получает текущую GPS-позицию.
     * Колбэки вызываются на главном потоке.
     */
    @SuppressLint("MissingPermission")
    fun getCurrentLocation(
        context: Context,
        onSuccess: (lat: Double, lon: Double) -> Unit,
        onError: (message: String) -> Unit
    ) {
        val appContext = context.applicationContext

        // 1. Проверяем разрешение
        val hasFine = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            appContext, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            Log.w(TAG, "❌ Нет разрешения на геолокацию")
            onError("Нет разрешения на геолокацию")
            return
        }

        val locationManager = appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        if (locationManager == null) {
            Log.e(TAG, "❌ LocationManager недоступен")
            onError("Геолокация недоступна на этом устройстве")
            return
        }

        val mainHandler = Handler(Looper.getMainLooper())

        // 2. Пробуем последний известный фикс (если свежий)
        val lastKnown = getBestLastKnownLocation(locationManager, hasFine, hasCoarse)
        if (lastKnown != null && (System.currentTimeMillis() - lastKnown.time) < FRESH_LOCATION_MS) {
            Log.d(TAG, "✅ Используем свежий lastKnown: ${lastKnown.latitude}, ${lastKnown.longitude} (возраст ${System.currentTimeMillis() - lastKnown.time} мс)")
            mainHandler.post { onSuccess(lastKnown.latitude, lastKnown.longitude) }
            return
        }

        // 3. Иначе — запрашиваем одноразовое обновление
        val providers = buildList {
            if (hasFine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) add(LocationManager.GPS_PROVIDER)
            if (hasCoarse && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) add(LocationManager.NETWORK_PROVIDER)
        }

        if (providers.isEmpty()) {
            // Если GPS выключен, но есть lastKnown — отдаём его (даже если старый)
            if (lastKnown != null) {
                Log.d(TAG, "⚠️ Провайдеры выключены, отдаём старый lastKnown")
                mainHandler.post { onSuccess(lastKnown.latitude, lastKnown.longitude) }
            } else {
                Log.e(TAG, "❌ Нет доступных провайдеров геолокации")
                onError("Включите GPS и попробуйте снова")
            }
            return
        }

        var finished = false
        var listener: LocationListener? = null

        // Таймаут
        val timeoutRunnable = Runnable {
            if (!finished) {
                finished = true
                listener?.let { runCatching { locationManager.removeUpdates(it) } }
                Log.w(TAG, "⏱️ Таймаут ожидания GPS")
                if (lastKnown != null) {
                    Log.d(TAG, "⚠️ Таймаут, отдаём lastKnown")
                    onSuccess(lastKnown.latitude, lastKnown.longitude)
                } else {
                    onError("Не удалось определить местоположение. Попробуйте на открытом воздухе")
                }
            }
        }
        mainHandler.postDelayed(timeoutRunnable, TIMEOUT_MS)

        listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (finished) return
                finished = true
                mainHandler.removeCallbacks(timeoutRunnable)
                runCatching { locationManager.removeUpdates(this) }
                Log.d(TAG, "✅ Получен фикс: ${location.latitude}, ${location.longitude} (provider=${location.provider})")
                mainHandler.post { onSuccess(location.latitude, location.longitude) }
            }

            @Deprecated("Deprecated in Java")
            override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) {}
        }

        try {
            // Запрашиваем у первого доступного провайдера (обычно GPS)
            locationManager.requestSingleUpdate(providers.first(), listener, Looper.getMainLooper())
            Log.d(TAG, "📡 Запрошен одноразовый фикс у ${providers.first()}")
        } catch (e: SecurityException) {
            finished = true
            mainHandler.removeCallbacks(timeoutRunnable)
            Log.e(TAG, "❌ SecurityException: ${e.message}", e)
            onError("Нет разрешения на геолокацию")
        } catch (e: Exception) {
            finished = true
            mainHandler.removeCallbacks(timeoutRunnable)
            Log.e(TAG, "❌ Ошибка запроса геолокации: ${e.message}", e)
            onError("Не удалось получить местоположение")
        }
    }

    @SuppressLint("MissingPermission")
    private fun getBestLastKnownLocation(
        locationManager: LocationManager,
        hasFine: Boolean,
        hasCoarse: Boolean
    ): Location? {
        return try {
            val candidates = mutableListOf<Location>()
            if (hasFine && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { candidates.add(it) }
            }
            if (hasCoarse && locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)?.let { candidates.add(it) }
            }
            // Выбираем самый свежий
            candidates.maxByOrNull { it.time }
        } catch (e: SecurityException) {
            null
        } catch (e: Exception) {
            null
        }
    }
}