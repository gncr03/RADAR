package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.SharedLocationRepository
import com.example.model.SharedLocation
import com.example.model.SharedLocationStatus
import com.example.service.LocationLinkParser
import com.example.service.ParsedSharedLocation
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface SharedLocationsUiState {
    data object Loading : SharedLocationsUiState
    data class Success(val items: List<SharedLocation>) : SharedLocationsUiState
    data class Error(val message: String) : SharedLocationsUiState
}

data class PhoneSyncActionState(
    val isSending: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
)

class PhoneSyncViewModel(
    private val repository: SharedLocationRepository,
    val currentUserId: String,
) : ViewModel() {

    val locationsState: StateFlow<SharedLocationsUiState> = repository
        .observeSharedLocations(currentUserId)
        .map<List<SharedLocation>, SharedLocationsUiState> { list ->
            SharedLocationsUiState.Success(list)
        }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing sharedLocations", rootError)
            emit(
                SharedLocationsUiState.Error(
                    rootError.localizedMessage ?: "Bulut konumları alınamadı."
                )
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = SharedLocationsUiState.Loading,
        )

    private val _actionState = MutableStateFlow(PhoneSyncActionState())
    val actionState: StateFlow<PhoneSyncActionState> = _actionState.asStateFlow()

    private val handledIncomingIds = mutableSetOf<String>()

    fun claimNewPendingLocation(items: List<SharedLocation>): SharedLocation? {
        val newestPending = items
            .filter { it.status == SharedLocationStatus.PENDING && it.id.isNotBlank() }
            .firstOrNull { it.id !in handledIncomingIds }
            ?: return null
        handledIncomingIds.add(newestPending.id)
        return newestPending
    }

    fun sendRawLocationToCloud(
        rawText: String,
        originLat: Double,
        originLon: Double,
        defaultSenderLabel: String = "Telefon",
        onSent: ((ParsedSharedLocation) -> Unit)? = null,
    ) {
        val clean = rawText.trim()
        if (clean.isEmpty()) {
            _actionState.update { it.copy(errorMessage = "Lütfen bir WhatsApp / Google Haritalar bağlantısı veya adres yapıştırın.", statusMessage = null) }
            return
        }
        viewModelScope.launch {
            _actionState.update { it.copy(isSending = true, errorMessage = null, statusMessage = null) }
            val parsed = LocationLinkParser.parse(clean, originLat, originLon, defaultSenderLabel)
            if (parsed == null) {
                _actionState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = "Bağlantı veya adres çözümlenemedi. Koordinat ya da Google Haritalar linki deneyin.",
                    )
                }
                return@launch
            }
            val result = repository.sendLocation(
                userId = currentUserId,
                title = parsed.title,
                rawText = parsed.rawText,
                lat = parsed.lat,
                lon = parsed.lon,
                senderLabel = parsed.senderLabel,
            )
            result.onSuccess { docId ->
                // Avoid immediately treating our own just-sent location as an external arrival on the same device
                handledIncomingIds.add(docId)
                _actionState.update {
                    it.copy(
                        isSending = false,
                        statusMessage = "Araca gönderildi: ${parsed.title}",
                        errorMessage = null,
                    )
                }
                onSent?.invoke(parsed)
            }.onFailure { err ->
                _actionState.update {
                    it.copy(
                        isSending = false,
                        errorMessage = err.localizedMessage ?: "Araca gönderim başarısız oldu.",
                    )
                }
            }
        }
    }

    fun markLocationOpened(locationId: String) {
        if (locationId.isBlank()) return
        handledIncomingIds.add(locationId)
        viewModelScope.launch {
            repository.updateStatus(currentUserId, locationId, SharedLocationStatus.OPENED)
        }
    }

    fun dismissLocation(locationId: String) {
        if (locationId.isBlank()) return
        handledIncomingIds.add(locationId)
        viewModelScope.launch {
            repository.updateStatus(currentUserId, locationId, SharedLocationStatus.DISMISSED)
        }
    }

    fun deleteLocation(locationId: String) {
        if (locationId.isBlank()) return
        viewModelScope.launch {
            repository.deleteLocation(currentUserId, locationId)
        }
    }

    fun clearFeedback() {
        _actionState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    private companion object {
        const val TAG = "PhoneSyncVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
