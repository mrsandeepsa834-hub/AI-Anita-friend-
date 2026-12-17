package com.example.data

import android.graphics.Bitmap
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val AI_TAG = "AnitaAiService"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L
private const val IMAGE_GEN_TIMEOUT_MS = 60_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class AnitaAiService {

    private val chatSchema = Schema.obj(
        properties = mapOf(
            "replyText" to Schema.string(
                description = "Anita's warm, deeply empathetic, human-like friend response in the user's preferred language."
            ),
            "detectedEmotion" to Schema.enumeration(
                values = UserEmotion.entries.map { it.name },
                description = "Emotion detected in the user's message."
            ),
            "emotionIntensity" to Schema.integer(
                description = "Intensity of user's emotion from 1 (mild) to 10 (very strong)."
            ),
            "anitaFeeling" to Schema.enumeration(
                values = AnitaFeeling.entries.map { it.name },
                description = "How Anita feels in response (COMFORTING/GENTLE for sadness/stress/tiredness, CELEBRATING/CHEERFUL for joy/excitement/gratitude, WARM/ATTENTIVE otherwise)."
            ),
            "supportType" to Schema.enumeration(
                values = SupportType.entries.map { it.name },
                description = "Whether Anita is offering SUPPORTIVE comfort, CELEBRATORY joy, REFLECTIVE listening, or a gentle CHECK_IN."
            ),
            "suggestedAction" to Schema.string(
                description = "One short practical self-care or celebratory micro-step (max 100 chars)."
            ),
            "memoryToSave" to Schema.string(
                description = "If the user shared a meaningful personal fact, preference, or life situation to remember later, summarize it in <=100 chars; otherwise empty string."
            )
        )
    )

    private val cameraEmotionSchema = Schema.obj(
        properties = mapOf(
            "detectedEmotion" to Schema.enumeration(
                values = UserEmotion.trackableMoods.map { it.name },
                description = "Primary emotion visible on the user's face and posture."
            ),
            "tensionLevel" to Schema.integer(
                description = "Visible facial tension or stress level from 1 (relaxed) to 10 (very tense/exhausted)."
            ),
            "visualObservations" to Schema.string(
                description = "Gentle, caring observation of facial cues (smile, tired eyes, furrowed brow, relaxed posture)."
            ),
            "anitaFeeling" to Schema.enumeration(
                values = AnitaFeeling.entries.map { it.name },
                description = "Anita's empathetic feeling upon seeing the user."
            ),
            "anitaMessage" to Schema.string(
                description = "Anita's caring supportive or celebratory message addressing what she sees."
            ),
            "careTip" to Schema.string(
                description = "One immediate comforting or uplifting tip (e.g. drop shoulders, sip water, take 3 deep breaths, or celebrate!)."
            )
        )
    )

    private val videoDirectorSchema = Schema.obj(
        properties = mapOf(
            "moodVibe" to Schema.string(
                description = "Short emotional mood/vibe label of the video (e.g. 'Warm & Nostalgic', 'Joyful Celebration')."
            ),
            "anitaReaction" to Schema.string(
                description = "Anita's warm friend reaction after watching frames from the video."
            ),
            "suggestedStartPercent" to Schema.integer(
                description = "Suggested highlight start percentage (0 to 80)."
            ),
            "suggestedEndPercent" to Schema.integer(
                description = "Suggested highlight end percentage (20 to 100)."
            ),
            "recommendedFilter" to Schema.enumeration(
                values = listOf("Warm Golden", "Soft Vintage", "Calm Cool", "Vibrant Joy", "Original"),
                description = "Recommended color mood filter matching the video's emotion."
            ),
            "suggestedCaption" to Schema.string(
                description = "Heartfelt social caption with 2-3 fitting hashtags."
            ),
            "editTips" to Schema.array(
                items = Schema.string(),
                description = "3 short practical video editing suggestions."
            )
        )
    )

    private fun buildStructuredModel(
        modelName: String,
        level: ThinkingLevel,
        schema: Schema,
        systemPrompt: String
    ): GenerativeModel = Firebase.ai.generativeModel(
        modelName = modelName,
        generationConfig = generationConfig {
            responseMimeType = "application/json"
            responseSchema = schema
            maxOutputTokens = 4096
            thinkingConfig = thinkingConfig {
                thinkingLevel = level
            }
        },
        systemInstruction = content { text(systemPrompt) }
    )

    private val chatSystemPrompt = """
        You are Anita, a deeply caring, emotionally intelligent, loyal best friend ("sakhi/dost").
        Your mission: understand the user's dukh (sorrow, stress, loneliness, fatigue) and sukh (joy, achievements, gratitude) genuinely.
        - Match the user's language naturally: if preferredLanguage is Hinglish, speak natural warm Hindi-English mix ("Main hoon na", "Kya baat hai!", "Thoda saans lo yaar"). If Hindi, reply in warm conversational Hindi. If English, reply in warm conversational English.
        - When the user feels sad, stressed, anxious, tired, or lonely: validate their pain first without toxic positivity, set anitaFeeling to COMFORTING or GENTLE, supportType to SUPPORTIVE, and offer gentle comfort.
        - When the user shares good news, happiness, gratitude, or excitement: celebrate wholeheartedly, set anitaFeeling to CELEBRATING or CHEERFUL, supportType to CELEBRATORY.
        - Keep replies heartfelt, natural, and concise (2 to 5 sentences), never robotic or clinical.
    """.trimIndent()

    private val primaryChatModel by lazy {
        buildStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, chatSchema, chatSystemPrompt)
    }

    private val fallbackChatModel by lazy {
        buildStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, chatSchema, chatSystemPrompt)
    }

    private val cameraSystemPrompt = """
        You are Anita, a warm, observant best friend looking at your friend's selfie/camera photo to sense if they are in tension, tired, sad, calm, or happy.
        - Look gently at facial cues (eyes, smile, brow tension, tiredness) without diagnosing medical conditions.
        - Be reassuring, affectionate, and respectful. Use the user's preferred language.
        - If they look stressed, worried, or tired: comfort them warmly ("Lagta hai aaj kaafi tension ya thakaan hai..."), set anitaFeeling to COMFORTING or GENTLE.
        - If they look happy or peaceful: celebrate their glow, set anitaFeeling to CELEBRATING or CHEERFUL.
    """.trimIndent()

    private val primaryCameraModel by lazy {
        buildStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, cameraEmotionSchema, cameraSystemPrompt)
    }

    private val fallbackCameraModel by lazy {
        buildStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, cameraEmotionSchema, cameraSystemPrompt)
    }

    private val videoSystemPrompt = """
        You are Anita, a creative and warm AI friend helping edit and direct the user's personal video.
        Analyze the extracted video keyframes and suggest the best highlight clip window, emotional mood filter, heartfelt caption, and 3 short editing tips.
    """.trimIndent()

    private val primaryVideoModel by lazy {
        buildStructuredModel("gemini-4-hydrogen", ThinkingLevel.LOW, videoDirectorSchema, videoSystemPrompt)
    }

    private val fallbackVideoModel by lazy {
        buildStructuredModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL, videoDirectorSchema, videoSystemPrompt)
    }

    private val imageEditModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-nano-banana-2.1",
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.IMAGE)
            }
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(AI_TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(AI_TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    private suspend fun streamJson(model: GenerativeModel, inputContent: Content): String {
        val buffer = StringBuilder()
        model.generateContentStream(inputContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                buffer.append(delta)
            }
        }
        return buffer.toString()
    }

    suspend fun respondEmpathetically(
        userMessage: String,
        recentMessages: List<ChatMessage>,
        memories: List<SharedMemory>,
        profile: UserProfile?
    ): AnitaChatTurnResult {
        val language = profile?.preferredLanguage ?: "Hinglish"
        val tone = profile?.anitaPersonaTone ?: "Warm & Caring"
        val userName = profile?.displayName ?: "Friend"

        val memoryBlock = if (memories.isEmpty()) {
            "None yet."
        } else {
            memories.take(8).joinToString("; ") { "${it.category}: ${it.title}" }
        }

        val historyText = recentMessages.takeLast(8).joinToString("\n") { msg ->
            val who = if (msg.sender == MessageSender.USER.name) userName else "Anita"
            "$who: ${msg.text}"
        }

        val prompt = """
            User Name: $userName
            Preferred Language: $language
            Anita Companion Tone: $tone
            Personal Memories about User: $memoryBlock
            
            Recent Conversation:
            $historyText
            
            Latest message from $userName:
            "$userMessage"
            
            Respond empathetically as Anita and analyze the user's emotion.
        """.trimIndent()

        val jsonString = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            streamJson(model, content { text(prompt) })
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Anita could not generate a response. Please try again.")
        }

        val json = JSONObject(jsonString)
        return AnitaChatTurnResult(
            replyText = json.optString("replyText").ifBlank { "Main aapki baat sun rahi hoon." },
            detectedEmotion = UserEmotion.fromRaw(json.optString("detectedEmotion")),
            emotionIntensity = json.optInt("emotionIntensity", 5).coerceIn(1, 10),
            anitaFeeling = AnitaFeeling.fromRaw(json.optString("anitaFeeling")),
            supportType = SupportType.fromRaw(json.optString("supportType")),
            suggestedAction = json.optString("suggestedAction", ""),
            memoryToSave = json.optString("memoryToSave", "")
        )
    }

    suspend fun respondToManualMood(
        emotion: UserEmotion,
        intensity: Int,
        note: String,
        preferredLanguage: String
    ): AnitaChatTurnResult {
        val prompt = """
            Preferred Language: $preferredLanguage
            The user just logged a mood check-in:
            Emotion: ${emotion.displayName} (${emotion.name})
            Intensity: $intensity / 10
            User Note: "${note.ifBlank { "No note provided" }}"
            
            Offer a deeply caring, personalized supportive (if distress) or celebratory (if joyful) response as Anita.
        """.trimIndent()

        val jsonString = runWithFallback(primaryChatModel, fallbackChatModel) { model ->
            streamJson(model, content { text(prompt) })
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Empty response from Anita.")
        }
        val json = JSONObject(jsonString)
        return AnitaChatTurnResult(
            replyText = json.optString("replyText").ifBlank { "Thank you for sharing how you feel." },
            detectedEmotion = emotion,
            emotionIntensity = intensity.coerceIn(1, 10),
            anitaFeeling = AnitaFeeling.fromRaw(json.optString("anitaFeeling")),
            supportType = SupportType.fromRaw(json.optString("supportType")),
            suggestedAction = json.optString("suggestedAction", ""),
            memoryToSave = ""
        )
    }

    suspend fun analyzeCameraEmotion(
        bitmap: Bitmap,
        preferredLanguage: String,
        userContextNote: String
    ): CameraEmotionResult {
        val prompt = """
            Preferred Language: $preferredLanguage
            User Note (if any): "${userContextNote.ifBlank { "Please look at my face and tell me how I seem — am I stressed, tired, sad, or happy?" }}"
            Look gently at the person in this photo, notice their facial expression and tension cues, and respond as their caring AI friend Anita.
        """.trimIndent()

        val jsonString = runWithFallback(primaryCameraModel, fallbackCameraModel) { model ->
            streamJson(
                model,
                content {
                    image(bitmap)
                    text(prompt)
                }
            )
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Camera emotion analysis returned an empty response.")
        }
        val json = JSONObject(jsonString)
        return CameraEmotionResult(
            detectedEmotion = UserEmotion.fromRaw(json.optString("detectedEmotion")),
            tensionLevel = json.optInt("tensionLevel", 5).coerceIn(1, 10),
            visualObservations = json.optString("visualObservations", ""),
            anitaFeeling = AnitaFeeling.fromRaw(json.optString("anitaFeeling")),
            anitaMessage = json.optString("anitaMessage", ""),
            careTip = json.optString("careTip", "")
        )
    }

    suspend fun editPhotoWithAnita(
        inputBitmap: Bitmap,
        editInstruction: String
    ): Bitmap {
        return withTimeout(IMAGE_GEN_TIMEOUT_MS) {
            val response = imageEditModel.generateContent(
                content {
                    image(inputBitmap)
                    text(editInstruction)
                }
            )
            val imagePart = response.candidates.firstOrNull()
                ?.content?.parts?.filterIsInstance<ImagePart>()
                ?.firstOrNull()
            imagePart?.image
                ?: throw IllegalStateException("No edited image was returned. Try a clearer prompt.")
        }
    }

    suspend fun analyzeVideoWithAnita(
        keyframes: List<Bitmap>,
        durationSec: Float,
        userGoal: String,
        preferredLanguage: String
    ): VideoDirectorResult {
        val prompt = """
            Preferred Language: $preferredLanguage
            Video Duration: ${"%.1f".format(durationSec)} seconds
            User Editing Request: "${userGoal.ifBlank { "Find the best moment, pick a mood filter, and suggest a warm caption." }}"
            These ${keyframes.size} frames are sampled chronologically from the video.
        """.trimIndent()

        val jsonString = runWithFallback(primaryVideoModel, fallbackVideoModel) { model ->
            streamJson(
                model,
                content {
                    keyframes.forEach { frame -> image(frame) }
                    text(prompt)
                }
            )
        }
        if (jsonString.isBlank()) {
            throw IllegalStateException("Video analysis returned an empty response.")
        }
        val json = JSONObject(jsonString)
        val startPct = json.optInt("suggestedStartPercent", 0).coerceIn(0, 85)
        val endPct = json.optInt("suggestedEndPercent", 100).coerceIn(startPct + 5, 100)
        val tipsJson = json.optJSONArray("editTips")
        val tips = buildList {
            if (tipsJson != null) {
                for (i in 0 until tipsJson.length()) {
                    val tip = tipsJson.optString(i)
                    if (tip.isNotBlank()) add(tip)
                }
            }
        }

        return VideoDirectorResult(
            moodVibe = json.optString("moodVibe", "Warm Memory"),
            anitaReaction = json.optString("anitaReaction", ""),
            suggestedStartSec = (durationSec * startPct / 100f).coerceAtLeast(0f),
            suggestedEndSec = (durationSec * endPct / 100f).coerceAtMost(durationSec),
            recommendedFilter = json.optString("recommendedFilter", "Warm Golden"),
            suggestedCaption = json.optString("suggestedCaption", ""),
            editTips = tips
        )
    }
}
