package com.example.data

import androidx.annotation.Keep
import androidx.compose.ui.graphics.Color
import com.example.ui.theme.EmotionCalmColor
import com.example.ui.theme.EmotionGratefulColor
import com.example.ui.theme.EmotionHappyColor
import com.example.ui.theme.EmotionSadColor
import com.example.ui.theme.EmotionStressedColor
import com.example.ui.theme.EmotionTiredColor
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserEmotion(
    val displayName: String,
    val emoji: String,
    val accentColor: Color,
    val needsComfort: Boolean,
    val celebratory: Boolean
) {
    HAPPY("Happy", "😊", EmotionHappyColor, needsComfort = false, celebratory = true),
    EXCITED("Excited", "🎉", EmotionHappyColor, needsComfort = false, celebratory = true),
    GRATEFUL("Grateful", "🙏", EmotionGratefulColor, needsComfort = false, celebratory = true),
    CALM("Calm", "🌿", EmotionCalmColor, needsComfort = false, celebratory = false),
    TIRED("Tired", "😴", EmotionTiredColor, needsComfort = true, celebratory = false),
    STRESSED("Stressed", "😣", EmotionStressedColor, needsComfort = true, celebratory = false),
    ANXIOUS("Anxious", "😟", EmotionStressedColor, needsComfort = true, celebratory = false),
    SAD("Sad", "😢", EmotionSadColor, needsComfort = true, celebratory = false),
    LONELY("Lonely", "🫂", EmotionSadColor, needsComfort = true, celebratory = false),
    NEUTRAL("Neutral", "✨", EmotionCalmColor, needsComfort = false, celebratory = false);

    companion object {
        fun fromRaw(raw: String?): UserEmotion =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CALM

        val trackableMoods: List<UserEmotion> = listOf(
            HAPPY, EXCITED, GRATEFUL, CALM, TIRED, STRESSED, ANXIOUS, SAD, LONELY
        )
    }
}

enum class AnitaFeeling(
    val label: String,
    val emoji: String,
    val statusPhrase: String,
    val accentColor: Color
) {
    WARM("Warm & Present", "🧡", "Dil se aapke saath hoon", EmotionStressedColor),
    CELEBRATING("Celebrating You", "🥳", "Aapki khushi mein bahut khush!", EmotionHappyColor),
    COMFORTING("Comforting", "🫂", "Main hoon na, sab theek hoga", EmotionSadColor),
    ATTENTIVE("Deeply Listening", "🌿", "Aapki har baat dhyan se sun rahi hoon", EmotionCalmColor),
    CHEERFUL("Cheerful", "☀️", "Positive energy bhej rahi hoon!", EmotionGratefulColor),
    GENTLE("Gentle & Caring", "🌙", "Thoda aaram aur sukoon bhej rahi hoon", EmotionTiredColor);

    companion object {
        fun fromRaw(raw: String?): AnitaFeeling =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: WARM
    }
}

enum class MessageSender {
    USER, ANITA;

    companion object {
        fun fromRaw(raw: String?): MessageSender =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: ANITA
    }
}

enum class SupportType {
    SUPPORTIVE, CELEBRATORY, REFLECTIVE, CHECK_IN;

    companion object {
        fun fromRaw(raw: String?): SupportType =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: REFLECTIVE
    }
}

enum class MessageSource {
    CHAT, CAMERA_CHECK, STUDIO;

    companion object {
        fun fromRaw(raw: String?): MessageSource =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: CHAT
    }
}

enum class MoodSource(val label: String) {
    CHAT_AUTO("From Chat"),
    CAMERA_CHECK("Camera Scan"),
    MANUAL("Mood Check-in");

    companion object {
        fun fromRaw(raw: String?): MoodSource =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

enum class MemoryCategory(val label: String, val emoji: String) {
    FEELING("Feelings", "💭"),
    LIFE("Life", "🏡"),
    GOAL("Dreams & Goals", "🌟"),
    FAVORITE("Favorites", "☕");

    companion object {
        fun fromRaw(raw: String?): MemoryCategory =
            entries.firstOrNull { it.name.equals(raw?.trim(), ignoreCase = true) } ?: LIFE
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "Friend",
    val preferredLanguage: String = "Hinglish",
    val anitaPersonaTone: String = "Warm & Caring",
    val currentMood: String = UserEmotion.CALM.name,
    val anitaFeeling: String = AnitaFeeling.WARM.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ChatMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val sender: String = MessageSender.ANITA.name,
    val text: String = "",
    val detectedEmotion: String = UserEmotion.NEUTRAL.name,
    val anitaFeeling: String = AnitaFeeling.WARM.name,
    val supportType: String = SupportType.CHECK_IN.name,
    val source: String = MessageSource.CHAT.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class MoodEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val emotion: String = UserEmotion.CALM.name,
    val intensity: Long = 5L,
    val anitaFeeling: String = AnitaFeeling.WARM.name,
    val note: String = "",
    val anitaResponse: String = "",
    val source: String = MoodSource.MANUAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class SharedMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val category: String = MemoryCategory.LIFE.name,
    @ServerTimestamp val createdAt: Timestamp? = null
)

data class AnitaChatTurnResult(
    val replyText: String,
    val detectedEmotion: UserEmotion,
    val emotionIntensity: Int,
    val anitaFeeling: AnitaFeeling,
    val supportType: SupportType,
    val suggestedAction: String,
    val memoryToSave: String
)

data class CameraEmotionResult(
    val detectedEmotion: UserEmotion,
    val tensionLevel: Int,
    val visualObservations: String,
    val anitaFeeling: AnitaFeeling,
    val anitaMessage: String,
    val careTip: String
)

data class VideoDirectorResult(
    val moodVibe: String,
    val anitaReaction: String,
    val suggestedStartSec: Float,
    val suggestedEndSec: Float,
    val recommendedFilter: String,
    val suggestedCaption: String,
    val editTips: List<String>
)
