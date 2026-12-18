package ru.semen.fishingspot.map.point

import android.app.Application
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.switchMap
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import ru.semen.fishingspot.R
import ru.semen.fishingspot.diary.calendar.DiaryFilterManager
import ru.semen.fishingspot.diary.calendar.PublicMonthFilterManager
import ru.semen.fishingspot.map.point.data.FishingSpot
import ru.semen.fishingspot.map.point.repository.SavedSpotsRepository
import ru.semen.fishingspot.map.point.repository.SpotAppwriteRepository
import ru.semen.fishingspot.utils.AppwriteManager
import ru.semen.fishingspot.utils.NetworkMonitor
import ru.semen.fishingspot.utils.UserSessionManager

class SpotViewModel(application: Application) : AndroidViewModel(application) {

    private val server = SpotAppwriteRepository(application)
    private val favorites = SavedSpotsRepository(application)
    private val networkMonitor = NetworkMonitor.Companion.getInstance(application)
    private val userId = UserSessionManager.getCurrentUserId(application) ?: ""
    private val userName = UserSessionManager.getCurrentNickname(application) ?: "Неизвестно"

    private val TAG = "SPOT_VIEWMODEL"

    enum class MapMode { MY_SPOTS, PUBLIC_SPOTS }

    sealed class DetailsState {
        object Loading : DetailsState()
        data class Content(val spot: FishingSpot) : DetailsState()
    }

    var selectedTabId: Int = R.id.nav_my_places

    private val _mapMode = MutableLiveData(MapMode.MY_SPOTS)
    val mapMode: LiveData<MapMode> = _mapMode

    private val _mySpots = MutableLiveData<List<FishingSpot>>(emptyList())
    val mySpots: LiveData<List<FishingSpot>> = _mySpots
    val localSpots: LiveData<List<FishingSpot>> = _mySpots

    private val _publicSpots = MutableLiveData<List<FishingSpot>>(emptyList())
    val publicSpots: LiveData<List<FishingSpot>> = _publicSpots

    val currentSpots: LiveData<List<FishingSpot>> = _mapMode.switchMap { mode ->
        if (mode == MapMode.MY_SPOTS) _mySpots else _publicSpots
    }

    private var requestedSpotId: String? = null

    private val _detailsState = MutableLiveData<DetailsState>()
    val detailsState: LiveData<DetailsState> = _detailsState

    private val _currentSpotDetails = MutableLiveData<FishingSpot?>()
    val currentSpotDetails: LiveData<FishingSpot?> = _currentSpotDetails

    private val _isSpotSaved = MutableLiveData(false)
    val isSpotSaved: LiveData<Boolean> = _isSpotSaved

    private val _isLoading = MutableLiveData(false)
    val isLoading: LiveData<Boolean> = _isLoading

    private val _errorMessage = MutableLiveData<String?>()
    val errorMessage: LiveData<String?> = _errorMessage

    init {
        loadMySpots()
    }

    private fun hasNetwork(): Boolean {
        if (networkMonitor.value == true) return true
        _errorMessage.value = "Нет подключения к интернету"
        _isLoading.value = false
        return false
    }

    fun switchToMySpots() {
        selectedTabId = R.id.nav_my_places
        _mapMode.value = MapMode.MY_SPOTS
        loadMySpots()
    }

    fun switchToPublicSpots() {
        selectedTabId = R.id.nav_global_map
        _mapMode.value = MapMode.PUBLIC_SPOTS
        loadPublicSpots()
    }

    fun refreshMap() {
        if (_mapMode.value == MapMode.PUBLIC_SPOTS) loadPublicSpots() else loadMySpots()
    }

    fun loadMySpots() {
        viewModelScope.launch {
            if (userId.isEmpty()) {
                _errorMessage.value = "Пользователь не авторизован"
                return@launch
            }
            if (!hasNetwork()) return@launch

            _isLoading.value = true
            val result = server.getMySpots(userId)
            _isLoading.value = false

            if (result.isSuccess) {
                val spots = result.getOrNull() ?: emptyList()
                _mySpots.value = spots
                _errorMessage.value = null
            } else {
                _mySpots.value = emptyList()
                _errorMessage.value = "Не удалось загрузить точки: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun loadPublicSpots() {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch
            _isLoading.value = true
            val result = server.getPublicSpots()
            _isLoading.value = false
            if (result.isSuccess) {
                _publicSpots.value = result.getOrNull() ?: emptyList()
                _errorMessage.value = null
            } else {
                _publicSpots.value = emptyList()
                _errorMessage.value = "Не удалось загрузить публичные точки"
            }
        }
    }

    fun loadSpotDetails(documentId: String) {
        viewModelScope.launch {
            if (documentId.isBlank()) {
                _errorMessage.value = "Не передан ID точки"
                return@launch
            }

            requestedSpotId = documentId

            val cached = (_mySpots.value ?: emptyList()).find { it.documentId == documentId }
                ?: (_publicSpots.value ?: emptyList()).find { it.documentId == documentId }

            if (cached != null) {
                _detailsState.value = DetailsState.Content(cached)
                _currentSpotDetails.value = cached
                if (!hasNetwork()) return@launch
            } else {
                if (!hasNetwork()) return@launch
                _detailsState.value = DetailsState.Loading
            }

            _isLoading.value = true
            val result = server.getSpotByDocumentId(documentId)
            _isLoading.value = false

            if (result.isSuccess) {
                val spot = result.getOrNull()
                if (spot == null) {
                    if (cached == null) {
                        _errorMessage.value = "Точка не найдена на сервере"
                        _detailsState.value = DetailsState.Loading
                    }
                    return@launch
                }
                if (requestedSpotId == documentId) {
                    _detailsState.value = DetailsState.Content(spot)
                    _currentSpotDetails.value = spot
                }
                upsertInLists(spot)
                checkIfSpotSaved(spot.documentId)
            } else if (cached == null) {
                _detailsState.value = DetailsState.Loading
                _errorMessage.value = "Точка не найдена на сервере"
            }
        }
    }

    private fun upsertInLists(spot: FishingSpot) {
        val my = (_mySpots.value ?: emptyList()).filter { it.documentId != spot.documentId }
        _mySpots.value = listOf(spot) + my

        val pub = (_publicSpots.value ?: emptyList()).filter { it.documentId != spot.documentId }
        _publicSpots.value = if (spot.visibility == "public") listOf(spot) + pub else pub
    }

    private fun removeFromLists(documentId: String) {
        _mySpots.value = (_mySpots.value ?: emptyList()).filter { it.documentId != documentId }
        _publicSpots.value = (_publicSpots.value ?: emptyList()).filter { it.documentId != documentId }
    }

    fun addFullSpot(
        lat: Double, lon: Double, name: String,
        description: String,
        postText: String,
        weight: Double,
        visibility: String,
        photoPath: String?,
        photoUrl: String?,
        fishType: String? = null,
        isVerified: Boolean = false,
        createdAt: Long = System.currentTimeMillis(),
        authorId: String? = null,
        authorName: String? = null,
        isApproved: Boolean = true,
        authorLat: Double = 0.0,
        authorLon: Double = 0.0
    ) {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch

            val finalAuthorId = authorId?.takeIf { it.isNotEmpty() && it != "unknown_user" } ?: userId
            val finalAuthorName = if (finalAuthorId == userId) userName
            else authorName?.takeIf { it.isNotEmpty() && it != "Рыбак" } ?: "Неизвестно"

            val spot = FishingSpot(
                documentId = "", latitude = lat, longitude = lon, name = name,
                description = description,
                postText = postText,
                catchWeight = weight, fishType = fishType,
                photoPath = photoPath, photoUrl = photoUrl, isVerified = isVerified,
                visibility = visibility, isPublicOnMap = visibility == "public",
                createdAt = createdAt, authorId = finalAuthorId, authorName = finalAuthorName,
                isApproved = isApproved,
                authorLat = authorLat,
                authorLon = authorLon
            )

            val result = server.createSpot(spot)
            if (result.isSuccess) {
                val created = result.getOrNull() ?: return@launch
                upsertInLists(created)
                _errorMessage.value = null

                // ✅ Инвалидируем кэш дневника и публичных месяцев
                DiaryFilterManager.clearCache()
                PublicMonthFilterManager.clearCache()

                if (visibility == "friends") {
                    server.notifyFriendsAboutNewSpot(
                        authorId = finalAuthorId,
                        authorName = finalAuthorName,
                        spotId = created.documentId,
                        spotName = created.name
                    ).onFailure { e ->
                        Log.e(TAG, "⚠️ Не удалось разослать уведомления друзьям: ${e.message}")
                    }
                }
            } else {
                _errorMessage.value = "Ошибка сохранения: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun updateSpotVisibility(documentId: String, newVisibility: String) {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch

            val currentSpot = _detailsState.value.let { state ->
                if (state is DetailsState.Content && state.spot.documentId == documentId) state.spot
                else null
            } ?: run {
                (_mySpots.value ?: emptyList()).find { it.documentId == documentId }
            }

            if (currentSpot == null) {
                _errorMessage.value = "Не удалось найти точку для обновления"
                return@launch
            }

            val result = server.updateSpotVisibility(documentId, newVisibility)

            if (result.isSuccess) {
                val updatedSpot = currentSpot.copy(
                    visibility = newVisibility,
                    isPublicOnMap = newVisibility == "public"
                )

                _detailsState.value = DetailsState.Content(updatedSpot)
                _currentSpotDetails.value = updatedSpot
                upsertInLists(updatedSpot)
                _errorMessage.value = null

                // ✅ Инвалидируем кэш дневника и публичных месяцев
                DiaryFilterManager.clearCache()
                PublicMonthFilterManager.clearCache()

                if (newVisibility == "friends") {
                    server.notifyFriendsAboutNewSpot(
                        authorId = updatedSpot.authorId,
                        authorName = updatedSpot.authorName,
                        spotId = updatedSpot.documentId,
                        spotName = updatedSpot.name
                    ).onFailure { e ->
                        Log.e(TAG, "⚠️ Не удалось разослать уведомления друзьям: ${e.message}")
                    }
                }
            } else {
                _errorMessage.value = "Ошибка изменения видимости: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun deleteSpot(documentId: String) {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch

            val spot = currentSpots.value?.find { it.documentId == documentId }
            spot?.photoUrl?.let { url ->
                try {
                    val fileId = url.substringAfter("/files/").substringBefore("/")
                    AppwriteManager.storage.deleteFile(bucketId = "6ada43f9003aa9f4d6a2", fileId = fileId)
                } catch (e: Exception) { Log.e("SPOT_SERVER", "⚠️ Ошибка удаления файла: ${e.message}") }
            }

            val result = server.deleteSpotByDocumentId(documentId)
            if (result.isSuccess) {
                removeFromLists(documentId)
                _errorMessage.value = null
                // ✅ Инвалидируем кэш дневника и публичных месяцев
                DiaryFilterManager.clearCache()
                PublicMonthFilterManager.clearCache()
            } else {
                _errorMessage.value = "Ошибка удаления: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun checkIfSpotSaved(documentId: String) {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch
            val result = favorites.isSpotSaved(userId, documentId)
            _isSpotSaved.value = result.getOrNull() ?: false
        }
    }

    fun saveToFavorites(spot: FishingSpot) {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch
            if (spot.documentId.isEmpty()) { _errorMessage.value = "У точки нет серверного ID"; return@launch }

            val result = favorites.saveSpot(userId = userId, spot = spot)
            if (result.isSuccess) {
                _isSpotSaved.value = true; _errorMessage.value = null; loadMySpots()
            } else {
                _errorMessage.value = "Ошибка добавления в избранное: ${result.exceptionOrNull()?.message}"
            }
        }
    }

    fun unsaveFromFavorites(spot: FishingSpot) {
        viewModelScope.launch {
            if (!hasNetwork()) return@launch
            val result = favorites.unsaveSpot(userId, spot.documentId)
            if (result.isSuccess) {
                _isSpotSaved.value = false; _errorMessage.value = null; loadMySpots()
            } else {
                _errorMessage.value = "Ошибка удаления из избранного: ${result.exceptionOrNull()?.message}"
            }
        }
    }
}