package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AnitaAiService
import com.example.data.AnitaFeeling
import com.example.data.AnitaRepository
import com.example.data.CameraEmotionResult
import com.example.data.ChatMessage
import com.example.data.MemoryCategory
import com.example.data.MessageSource
import com.example.data.MoodEntry
import com.example.data.MoodSource
import com.example.data.SharedMemory
import com.example.data.SupportType
import com.example.data.UserEmotion
import com.example.data.UserProfile
import com.example.data.VideoDirectorResult
import com.example.media.MediaEditUtils
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

private const val VM_TAG = "AnitaViewModel"
private const val STOP_TIMEOUT_MS = 5000L

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

sealed interface CameraCheckUiState {
    data object Idle : CameraCheckUiState
    data class Analyzing(val previewBitmap: Bitmap) : CameraCheckUiState
    data class Success(val result: CameraEmotionResult, val capturedBitmap: Bitmap) : CameraCheckUiState
    data class Error(val message: String) : CameraCheckUiState
}

sealed interface PhotoEditUiState {
    data object Idle : PhotoEditUiState
    data object Loading : PhotoEditUiState
    data class Success(val editedBitmap: Bitmap) : PhotoEditUiState
    data class Error(val message: String) : PhotoEditUiState
}

sealed interface VideoDirectorUiState {
    data object Idle : VideoDirectorUiState
    data object Loading : VideoDirectorUiState
    data class Success(val result: VideoDirectorResult) : VideoDirectorUiState
    data class Error(val message: String) : VideoDirectorUiState
}

data class VideoStudioState(
    val sourceUri: Uri? = null,
    val durationMs: Long = 0L,
    val keyframes: List<Bitmap> = emptyList(),
    val selectedFilter: String = "Original",
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = 0L,
    val isLoadingVideo: Boolean = false,
    val isTrimming: Boolean = false,
    val exportedFile: File? = null,
    val directorState: VideoDirectorUiState = VideoDirectorUiState.Idle
)

class AnitaViewModel(
    private val repository: AnitaRepository,
    private val aiService: AnitaAiService,
    private val currentUserId: String,
    initialDisplayName: String
) : ViewModel() {

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        this.map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(VM_TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.localizedMessage ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val profileState: StateFlow<UiState<UserProfile?>> =
        repository.observeUserProfile(currentUserId).toUiState("profile")

    val messagesState: StateFlow<UiState<List<ChatMessage>>> =
        repository.observeMessages(currentUserId).toUiState("messages")

    val moodsState: StateFlow<UiState<List<MoodEntry>>> =
        repository.observeMoodEntries(currentUserId).toUiState("mood entries")

    val memoriesState: StateFlow<UiState<List<SharedMemory>>> =
        repository.observeMemories(currentUserId).toUiState("memories")

    private val _isAnitaThinking = MutableStateFlow(false)
    val isAnitaThinking: StateFlow<Boolean> = _isAnitaThinking.asStateFlow()

    private val _lastSuggestedAction = MutableStateFlow<String?>(null)
    val lastSuggestedAction: StateFlow<String?> = _lastSuggestedAction.asStateFlow()

    private val _lastSupportType = MutableStateFlow<SupportType?>(null)
    val lastSupportType: StateFlow<SupportType?> = _lastSupportType.asStateFlow()

    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError.asStateFlow()

    private val _statusToast = MutableStateFlow<String?>(null)
    val statusToast: StateFlow<String?> = _statusToast.asStateFlow()

    private val _cameraState = MutableStateFlow<CameraCheckUiState>(CameraCheckUiState.Idle)
    val cameraState: StateFlow<CameraCheckUiState> = _cameraState.asStateFlow()

    private val _sourcePhoto = MutableStateFlow<Bitmap?>(null)
    val sourcePhoto: StateFlow<Bitmap?> = _sourcePhoto.asStateFlow()

    private val _photoEditState = MutableStateFlow<PhotoEditUiState>(PhotoEditUiState.Idle)
    val photoEditState: StateFlow<PhotoEditUiState> = _photoEditState.asStateFlow()

    private val _videoStudioState = MutableStateFlow(VideoStudioState())
    val videoStudioState: StateFlow<VideoStudioState> = _videoStudioState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureUserProfile(currentUserId, initialDisplayName)
                .onFailure { e ->
                    _chatError.value = e.localizedMessage ?: "Could not initialize Anita profile."
                }
        }
    }

    fun clearStatusToast() {
        _statusToast.value = null
    }

    fun clearChatError() {
        _chatError.value = null
    }

    fun sendChatMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isAnitaThinking.value) return

        viewModelScope.launch {
            _chatError.value = null
            _isAnitaThinking.value = true
            try {
                repository.saveUserMessage(currentUserId, text, MessageSource.CHAT)
                    .getOrThrow()

                val profile = (profileState.value as? UiState.Success)?.data
                val recentMessages = (messagesState.value as? UiState.Success)?.data.orEmpty()
                val memories = (memoriesState.value as? UiState.Success)?.data.orEmpty()

                val result = aiService.respondEmpathetically(
                    userMessage = text,
                    recentMessages = recentMessages,
                    memories = memories,
                    profile = profile
                )

                _lastSuggestedAction.value = result.suggestedAction.ifBlank { null }
                _lastSupportType.value = result.supportType

                repository.saveAnitaReplyAndMood(
                    userId = currentUserId,
                    userPromptSnippet = text,
                    turnResult = result,
                    source = MessageSource.CHAT,
                    moodSource = MoodSource.CHAT_AUTO
                ).getOrThrow()
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Anita chat timed out", e)
                _chatError.value = "Anita took too long to respond. Please check your connection and try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Anita chat failed", e)
                _chatError.value = e.localizedMessage ?: "Could not reach Anita right now."
            } finally {
                _isAnitaThinking.value = false
            }
        }
    }

    fun logManualMood(emotion: UserEmotion, intensity: Int, note: String) {
        viewModelScope.launch {
            _isAnitaThinking.value = true
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val language = profile?.preferredLanguage ?: "Hinglish"
                val turnResult = aiService.respondToManualMood(
                    emotion = emotion,
                    intensity = intensity,
                    note = note,
                    preferredLanguage = language
                )
                repository.logManualMoodEntry(
                    userId = currentUserId,
                    emotion = emotion,
                    intensity = intensity,
                    note = note,
                    anitaFeeling = turnResult.anitaFeeling,
                    anitaResponse = turnResult.replyText,
                    source = MoodSource.MANUAL
                ).getOrThrow()
                _statusToast.value = "Mood logged — Anita is ${turnResult.anitaFeeling.label.lowercase()}"
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Manual mood AI reply timed out", e)
                _chatError.value = "Mood analysis timed out. Please try again."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Manual mood logging failed", e)
                _chatError.value = e.localizedMessage ?: "Failed to save mood check-in."
            } finally {
                _isAnitaThinking.value = false
            }
        }
    }

    fun deleteMoodEntry(entryId: String) {
        viewModelScope.launch {
            repository.deleteMoodEntry(currentUserId, entryId)
                .onFailure { _chatError.value = it.localizedMessage ?: "Could not delete mood entry." }
        }
    }

    fun addMemory(title: String, category: MemoryCategory) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        viewModelScope.launch {
            repository.addMemory(currentUserId, clean, category)
                .onSuccess { _statusToast.value = "Anita saved that memory!" }
                .onFailure { _chatError.value = it.localizedMessage ?: "Could not save memory." }
        }
    }

    fun deleteMemory(memoryId: String) {
        viewModelScope.launch {
            repository.deleteMemory(currentUserId, memoryId)
                .onFailure { _chatError.value = it.localizedMessage ?: "Could not delete memory." }
        }
    }

    fun updatePreferences(displayName: String, preferredLanguage: String, personaTone: String) {
        viewModelScope.launch {
            repository.updateProfilePreferences(
                userId = currentUserId,
                displayName = displayName,
                preferredLanguage = preferredLanguage,
                anitaPersonaTone = personaTone
            ).onSuccess {
                _statusToast.value = "Preferences updated"
            }.onFailure {
                _chatError.value = it.localizedMessage ?: "Failed to update settings."
            }
        }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repository.clearChatHistory(currentUserId)
                .onSuccess { _statusToast.value = "Chat cleared" }
                .onFailure { _chatError.value = it.localizedMessage ?: "Could not clear chat." }
        }
    }

    // --- Camera Emotion & Tension Check ---

    fun analyzeCameraBitmap(bitmap: Bitmap, contextNote: String = "") {
        val scaled = MediaEditUtils.scaleDownIfNeeded(bitmap, 1024)
        _cameraState.value = CameraCheckUiState.Analyzing(scaled)
        viewModelScope.launch {
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val language = profile?.preferredLanguage ?: "Hinglish"
                val result = aiService.analyzeCameraEmotion(scaled, language, contextNote)

                _cameraState.value = CameraCheckUiState.Success(result, scaled)

                // Persist camera mood scan to Mood Journal & Profile
                repository.logManualMoodEntry(
                    userId = currentUserId,
                    emotion = result.detectedEmotion,
                    intensity = result.tensionLevel,
                    note = result.visualObservations,
                    anitaFeeling = result.anitaFeeling,
                    anitaResponse = result.anitaMessage,
                    source = MoodSource.CAMERA_CHECK
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Camera emotion analysis timed out", e)
                _cameraState.value = CameraCheckUiState.Error("Camera check timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Camera emotion analysis failed", e)
                _cameraState.value = CameraCheckUiState.Error(
                    e.localizedMessage ?: "Could not analyze photo expression."
                )
            }
        }
    }

    fun resetCameraCheck() {
        _cameraState.value = CameraCheckUiState.Idle
    }

    fun shareCameraCheckToChat(result: CameraEmotionResult) {
        viewModelScope.launch {
            val turn = com.example.data.AnitaChatTurnResult(
                replyText = "${result.anitaMessage}\n\nTip: ${result.careTip}",
                detectedEmotion = result.detectedEmotion,
                emotionIntensity = result.tensionLevel,
                anitaFeeling = result.anitaFeeling,
                supportType = if (result.detectedEmotion.needsComfort) {
                    SupportType.SUPPORTIVE
                } else {
                    SupportType.CELEBRATORY
                },
                suggestedAction = result.careTip,
                memoryToSave = ""
            )
            repository.saveAnitaReplyAndMood(
                userId = currentUserId,
                userPromptSnippet = "Camera scan: ${result.visualObservations}",
                turnResult = turn,
                source = MessageSource.CAMERA_CHECK,
                moodSource = MoodSource.CAMERA_CHECK
            ).onSuccess {
                _statusToast.value = "Shared Anita's check-in to Chat!"
            }.onFailure {
                _chatError.value = it.localizedMessage ?: "Could not share to chat."
            }
        }
    }

    // --- Studio: AI Photo Editor ---

    fun loadPhotoForEditing(context: Context, uri: Uri) {
        viewModelScope.launch {
            try {
                val bmp = MediaEditUtils.loadScaledBitmap(context, uri, 1280)
                _sourcePhoto.value = bmp
                _photoEditState.value = PhotoEditUiState.Idle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Failed to load photo", e)
                _photoEditState.value = PhotoEditUiState.Error(
                    e.localizedMessage ?: "Could not load selected photo."
                )
            }
        }
    }

    fun editPhoto(instruction: String) {
        val source = _sourcePhoto.value ?: return
        val prompt = instruction.trim()
        if (prompt.isEmpty()) return

        _photoEditState.value = PhotoEditUiState.Loading
        viewModelScope.launch {
            try {
                val edited = aiService.editPhotoWithAnita(source, prompt)
                _photoEditState.value = PhotoEditUiState.Success(edited)
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Photo editing timed out", e)
                _photoEditState.value = PhotoEditUiState.Error("Photo editing timed out after 60s. Please retry.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Photo editing failed", e)
                _photoEditState.value = PhotoEditUiState.Error(
                    e.localizedMessage ?: "Photo editing failed."
                )
            }
        }
    }

    fun saveEditedPhoto(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            try {
                val msg = MediaEditUtils.saveBitmapToGallery(context, bitmap)
                _statusToast.value = msg
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Failed saving photo", e)
                _chatError.value = e.localizedMessage ?: "Could not save photo."
            }
        }
    }

    fun shareEditedPhoto(context: Context, bitmap: Bitmap) {
        viewModelScope.launch {
            try {
                MediaEditUtils.shareBitmap(context, bitmap)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Failed sharing photo", e)
                _chatError.value = e.localizedMessage ?: "Could not share photo."
            }
        }
    }

    // --- Studio: AI Video Editor & Director ---

    fun loadVideoForEditing(context: Context, uri: Uri) {
        _videoStudioState.value = VideoStudioState(sourceUri = uri, isLoadingVideo = true)
        viewModelScope.launch {
            try {
                val inspection = MediaEditUtils.extractVideoFramesAndDuration(context, uri)
                _videoStudioState.value = VideoStudioState(
                    sourceUri = uri,
                    durationMs = inspection.durationMs,
                    keyframes = inspection.keyframes,
                    selectedFilter = "Original",
                    trimStartMs = 0L,
                    trimEndMs = inspection.durationMs,
                    isLoadingVideo = false
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Failed to inspect video", e)
                _videoStudioState.value = VideoStudioState(
                    sourceUri = uri,
                    isLoadingVideo = false,
                    directorState = VideoDirectorUiState.Error(
                        e.localizedMessage ?: "Could not read video metadata."
                    )
                )
            }
        }
    }

    fun analyzeVideoWithAnita(userGoal: String) {
        val current = _videoStudioState.value
        if (current.keyframes.isEmpty()) return

        _videoStudioState.value = current.copy(directorState = VideoDirectorUiState.Loading)
        viewModelScope.launch {
            try {
                val profile = (profileState.value as? UiState.Success)?.data
                val language = profile?.preferredLanguage ?: "Hinglish"
                val durationSec = (current.durationMs / 1000f).coerceAtLeast(1f)
                val result = aiService.analyzeVideoWithAnita(
                    keyframes = current.keyframes,
                    durationSec = durationSec,
                    userGoal = userGoal,
                    preferredLanguage = language
                )
                val startMs = (result.suggestedStartSec * 1000L).toLong().coerceIn(0L, current.durationMs)
                val endMs = (result.suggestedEndSec * 1000L).toLong()
                    .coerceIn((startMs + 500L).coerceAtMost(current.durationMs), current.durationMs)

                _videoStudioState.value = _videoStudioState.value.copy(
                    selectedFilter = result.recommendedFilter,
                    trimStartMs = startMs,
                    trimEndMs = endMs,
                    directorState = VideoDirectorUiState.Success(result)
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(VM_TAG, "Video AI direction timed out", e)
                _videoStudioState.value = _videoStudioState.value.copy(
                    directorState = VideoDirectorUiState.Error("Video analysis timed out. Please try again.")
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Video AI direction failed", e)
                _videoStudioState.value = _videoStudioState.value.copy(
                    directorState = VideoDirectorUiState.Error(
                        e.localizedMessage ?: "Could not analyze video."
                    )
                )
            }
        }
    }

    fun updateVideoFilter(filter: String) {
        _videoStudioState.value = _videoStudioState.value.copy(selectedFilter = filter)
    }

    fun updateVideoTrimRange(startMs: Long, endMs: Long) {
        _videoStudioState.value = _videoStudioState.value.copy(
            trimStartMs = startMs,
            trimEndMs = endMs
        )
    }

    fun exportTrimmedVideo(context: Context) {
        val current = _videoStudioState.value
        val uri = current.sourceUri ?: return
        if (current.isTrimming) return

        _videoStudioState.value = current.copy(isTrimming = true)
        viewModelScope.launch {
            try {
                val outFile = MediaEditUtils.trimVideoToMp4(
                    context = context,
                    sourceUri = uri,
                    startMs = current.trimStartMs,
                    endMs = current.trimEndMs
                )
                val savedMsg = MediaEditUtils.saveVideoToGallery(context, outFile)
                _videoStudioState.value = _videoStudioState.value.copy(
                    isTrimming = false,
                    exportedFile = outFile
                )
                _statusToast.value = "Video trimmed! $savedMsg"
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(VM_TAG, "Video trim export failed", e)
                _videoStudioState.value = _videoStudioState.value.copy(isTrimming = false)
                _chatError.value = e.localizedMessage ?: "Could not export trimmed video."
            }
        }
    }

    fun shareExportedVideo(context: Context) {
        val file = _videoStudioState.value.exportedFile ?: return
        runCatching {
            MediaEditUtils.shareVideoFile(context, file)
        }.onFailure {
            _chatError.value = it.localizedMessage ?: "Could not share video."
        }
    }
}
