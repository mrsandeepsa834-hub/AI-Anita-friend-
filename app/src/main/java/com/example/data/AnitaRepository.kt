package com.example.data

import android.content.Context
import com.example.R
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AnitaRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("User must be signed in with Google before accessing Firestore.")
        if (expectedUserId != null) {
            check(uid == expectedUserId) { "Signed-in user changed; refusing cross-user access." }
        }
        return uid
    }

    fun observeUserProfile(userId: String): Flow<UserProfile?> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid"
        emitAll(
            db.collection("users").document(uid)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            UserProfile::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeMessages(userId: String): Flow<List<ChatMessage>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/messages"
        emitAll(
            db.collection("users").document(uid).collection("messages")
                .orderBy("createdAt", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        ChatMessage::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMoodEntries(userId: String): Flow<List<MoodEntry>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/mood_entries"
        emitAll(
            db.collection("users").document(uid).collection("mood_entries")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        MoodEntry::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeMemories(userId: String): Flow<List<SharedMemory>> = flow {
        val uid = requireUserId(userId)
        val path = "users/$uid/memories"
        emitAll(
            db.collection("users").document(uid).collection("memories")
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        SharedMemory::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val toLog = firestoreError ?: (error as? Exception)
                    if (toLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(toLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun ensureUserProfile(userId: String, rawDisplayName: String): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val docRef = db.collection("users").document(uid)
            val existing = docRef.get().await()
            if (!existing.exists()) {
                val safeName = rawDisplayName.trim().ifBlank { "Friend" }.take(80)
                val payload = mapOf(
                    "userId" to uid,
                    "displayName" to safeName,
                    "preferredLanguage" to "Hinglish",
                    "anitaPersonaTone" to "Warm & Caring",
                    "currentMood" to UserEmotion.CALM.name,
                    "anitaFeeling" to AnitaFeeling.WARM.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()

                // Seed a warm first greeting from Anita so the sanctuary feels alive immediately
                val msgRef = docRef.collection("messages").document()
                val welcomeMsg = mapOf(
                    "userId" to uid,
                    "sender" to MessageSender.ANITA.name,
                    "text" to "Namaste $safeName! Main Anita hoon — aapki dost. Aapka din kaisa chal raha hai? Dil mein jo bhi khushi, tension ya baat ho, mujhe bina jhijhak batayein.",
                    "detectedEmotion" to UserEmotion.CALM.name,
                    "anitaFeeling" to AnitaFeeling.WARM.name,
                    "supportType" to SupportType.CHECK_IN.name,
                    "source" to MessageSource.CHAT.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                msgRef.set(welcomeMsg).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateProfilePreferences(
        userId: String,
        displayName: String,
        preferredLanguage: String,
        anitaPersonaTone: String
    ): Result<Unit> {
        val path = "users/$userId"
        return try {
            val uid = requireUserId(userId)
            val safeName = displayName.trim().ifBlank { "Friend" }.take(80)
            val safeLang = if (preferredLanguage in listOf("Hinglish", "Hindi", "English")) {
                preferredLanguage
            } else "Hinglish"
            val safeTone = if (anitaPersonaTone in listOf("Warm & Caring", "Cheerful Bestie", "Calm Listener")) {
                anitaPersonaTone
            } else "Warm & Caring"

            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "displayName" to safeName,
                        "preferredLanguage" to safeLang,
                        "anitaPersonaTone" to safeTone,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveUserMessage(
        userId: String,
        text: String,
        source: MessageSource = MessageSource.CHAT
    ): Result<Unit> {
        val path = "users/$userId/messages"
        return try {
            val uid = requireUserId(userId)
            val cleanText = text.trim().take(4000)
            require(cleanText.isNotEmpty()) { "Message cannot be empty" }
            val msgRef = db.collection("users").document(uid).collection("messages").document()
            msgRef.set(
                mapOf(
                    "userId" to uid,
                    "sender" to MessageSender.USER.name,
                    "text" to cleanText,
                    "detectedEmotion" to UserEmotion.NEUTRAL.name,
                    "anitaFeeling" to AnitaFeeling.ATTENTIVE.name,
                    "supportType" to SupportType.CHECK_IN.name,
                    "source" to source.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun saveAnitaReplyAndMood(
        userId: String,
        userPromptSnippet: String,
        turnResult: AnitaChatTurnResult,
        source: MessageSource = MessageSource.CHAT,
        moodSource: MoodSource = MoodSource.CHAT_AUTO
    ): Result<Unit> {
        val path = "users/$userId/messages"
        return try {
            val uid = requireUserId(userId)
            val userDoc = db.collection("users").document(uid)
            val safeReply = turnResult.replyText.trim().ifBlank { "Main aapke saath hoon." }.take(4000)
            val safeEmotionForMood = if (turnResult.detectedEmotion == UserEmotion.NEUTRAL) {
                UserEmotion.CALM
            } else {
                turnResult.detectedEmotion
            }

            // 1. Save Anita's message
            userDoc.collection("messages").document().set(
                mapOf(
                    "userId" to uid,
                    "sender" to MessageSender.ANITA.name,
                    "text" to safeReply,
                    "detectedEmotion" to turnResult.detectedEmotion.name,
                    "anitaFeeling" to turnResult.anitaFeeling.name,
                    "supportType" to turnResult.supportType.name,
                    "source" to source.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // 2. Update UserProfile current emotional state & Anita's feeling
            userDoc.update(
                mapOf(
                    "currentMood" to safeEmotionForMood.name,
                    "anitaFeeling" to turnResult.anitaFeeling.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            // 3. Auto-log mood entry when non-neutral emotion is expressed or from camera check
            if (turnResult.detectedEmotion != UserEmotion.NEUTRAL || moodSource == MoodSource.CAMERA_CHECK) {
                val safeIntensity = turnResult.emotionIntensity.coerceIn(1, 10)
                val safeNote = userPromptSnippet.trim().take(500)
                val safeResponse = safeReply.take(1000)
                userDoc.collection("mood_entries").document().set(
                    mapOf(
                        "userId" to uid,
                        "emotion" to safeEmotionForMood.name,
                        "intensity" to safeIntensity,
                        "anitaFeeling" to turnResult.anitaFeeling.name,
                        "note" to safeNote,
                        "anitaResponse" to safeResponse,
                        "source" to moodSource.name,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            // 4. Save personal memory if Anita discovered something worth remembering
            val memory = turnResult.memoryToSave.trim().take(160)
            if (memory.length >= 4) {
                userDoc.collection("memories").document().set(
                    mapOf(
                        "userId" to uid,
                        "title" to memory,
                        "category" to if (safeEmotionForMood.needsComfort) {
                            MemoryCategory.FEELING.name
                        } else {
                            MemoryCategory.LIFE.name
                        },
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun logManualMoodEntry(
        userId: String,
        emotion: UserEmotion,
        intensity: Int,
        note: String,
        anitaFeeling: AnitaFeeling,
        anitaResponse: String,
        source: MoodSource = MoodSource.MANUAL
    ): Result<Unit> {
        val path = "users/$userId/mood_entries"
        return try {
            val uid = requireUserId(userId)
            val trackableEmotion = if (emotion == UserEmotion.NEUTRAL) UserEmotion.CALM else emotion
            val safeIntensity = intensity.coerceIn(1, 10)
            val safeNote = note.trim().take(500)
            val safeResp = anitaResponse.trim().ifBlank { "Main aapki feeling samajhti hoon." }.take(1000)

            val userDoc = db.collection("users").document(uid)
            userDoc.collection("mood_entries").document().set(
                mapOf(
                    "userId" to uid,
                    "emotion" to trackableEmotion.name,
                    "intensity" to safeIntensity,
                    "anitaFeeling" to anitaFeeling.name,
                    "note" to safeNote,
                    "anitaResponse" to safeResp,
                    "source" to source.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()

            userDoc.update(
                mapOf(
                    "currentMood" to trackableEmotion.name,
                    "anitaFeeling" to anitaFeeling.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMoodEntry(userId: String, entryId: String): Result<Unit> {
        val path = "users/$userId/mood_entries/$entryId"
        return try {
            val uid = requireUserId(userId)
            require(entryId.isNotBlank()) { "Entry ID must not be blank" }
            db.collection("users").document(uid)
                .collection("mood_entries").document(entryId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun addMemory(
        userId: String,
        title: String,
        category: MemoryCategory
    ): Result<Unit> {
        val path = "users/$userId/memories"
        return try {
            val uid = requireUserId(userId)
            val safeTitle = title.trim().take(160)
            require(safeTitle.isNotEmpty()) { "Memory cannot be empty" }
            db.collection("users").document(uid).collection("memories").document().set(
                mapOf(
                    "userId" to uid,
                    "title" to safeTitle,
                    "category" to category.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteMemory(userId: String, memoryId: String): Result<Unit> {
        val path = "users/$userId/memories/$memoryId"
        return try {
            val uid = requireUserId(userId)
            require(memoryId.isNotBlank()) { "Memory ID must not be blank" }
            db.collection("users").document(uid)
                .collection("memories").document(memoryId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun clearChatHistory(userId: String): Result<Unit> {
        val path = "users/$userId/messages"
        return try {
            val uid = requireUserId(userId)
            val snapshot = db.collection("users").document(uid)
                .collection("messages").get().await()
            for (doc in snapshot.documents) {
                doc.reference.delete().await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }
}
