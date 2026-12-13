package ru.semen.fishingspot.admin

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.semen.fishingspot.map.point.data.FishingSpot

class AdminModerationViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = AdminModerationRepository(application.applicationContext)
    private val TAG = "ADMIN_VM"

    // Список точек на модерации
    private val _pendingSpots = MutableLiveData<List<FishingSpot>>(emptyList())
    val pendingSpots: LiveData<List<FishingSpot>> = _pendingSpots

    // Индикатор загрузки (спиннер)
    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    // Сообщения для пользователя (тосты)
    private val _message = MutableLiveData<String?>()
    val message: LiveData<String?> = _message

    init {
        loadPendingSpots()
    }

    fun loadPendingSpots() {
        viewModelScope.launch {
            _isLoading.value = true
            val result = repository.getPendingSpots()
            _isLoading.value = false

            result.onSuccess { spots ->
                _pendingSpots.value = spots
            }.onFailure { error ->
                _message.value = "Ошибка загрузки: ${error.message}"
            }
        }
    }

    fun approveSpot(spotId: String) {
        viewModelScope.launch {
            _isLoading.value = true
            val result = repository.approveSpot(spotId)
            _isLoading.value = false

            result.onSuccess {
                _message.value = "Точка опубликована! 🎣"
                loadPendingSpots() // Обновляем список, чтобы точка исчезла из модерации
            }.onFailure { error ->
                _message.value = "Ошибка одобрения: ${error.message}"
            }
        }
    }

    fun rejectSpot(spotId: String, reason: String) {
        viewModelScope.launch {
            _isLoading.value = true
            val result = repository.rejectSpot(spotId, reason) // ✅ Теперь с причиной
            _isLoading.value = false

            result.onSuccess {
                _message.value = "Точка отклонена 🗑️"
                loadPendingSpots()
            }.onFailure { error ->
                _message.value = "Ошибка удаления: ${error.message}"
            }
        }
    }

    fun clearMessage() {
        _message.value = null
    }
}