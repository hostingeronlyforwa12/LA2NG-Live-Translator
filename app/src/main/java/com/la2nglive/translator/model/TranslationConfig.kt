package com.la2nglive.translator.model

import java.io.Serializable

enum class AiProvider(val label: String, val shortLabel: String) {
    GEMINI("Gemini", "Gemini"),
    OPENAI("ChatGPT (OpenAI)", "ChatGPT"),
    CLAUDE("Claude (Anthropic)", "Claude")
}

enum class AudioSourceMode(val label: String) {
    INTERNAL_AUDIO("Audio Internal"),
    MICROPHONE("Mikrofon")
}

enum class AppThemeMode(val label: String) {
    MIDNIGHT_CYAN("Midnight Cyan"),
    ESPRESSO_GOLD("Espresso Gold"),
    CLEAN_LIGHT("Clean Light")
}

enum class SubtitleFontFamily(val label: String) {
    SANS("Modern Sans"),
    CONDENSED("Condensed"),
    SERIF("Editorial Serif"),
    MONOSPACE("Mono Tech"),
    SYSTEM("System Default")
}

data class LanguageOption(
    val code: String,
    val label: String,
    val shortLabel: String
)

object SupportedOptions {
    val languages = listOf(
        LanguageOption("id", "Bahasa Indonesia", "ID"),
        LanguageOption("id-slang", "Indonesian Slang (Gaul)", "SLANG"),
        LanguageOption("en", "English", "EN"),
        LanguageOption("ja", "日本語 (Japanese)", "JA"),
        LanguageOption("ko", "한국어 (Korean)", "KO"),
        LanguageOption("zh", "中文 (Mandarin)", "ZH"),
        LanguageOption("es", "Español (Spanish)", "ES"),
        LanguageOption("ar", "العربية (Arabic)", "AR"),
        LanguageOption("fr", "Français (French)", "FR"),
        LanguageOption("tl", "Tagalog (Filipino)", "TL"),
        LanguageOption("th", "ไทย (Thai)", "TH"),
        LanguageOption("it", "Italiano (Italian)", "IT"),
        LanguageOption("ru", "Русский (Russian)", "RU"),
        LanguageOption("de", "Deutsch (German)", "DE")
    )
}

data class TranslationSettings(
    val aiProvider: AiProvider = AiProvider.GEMINI,
    val apiKey: String = "",
    val openAiApiKey: String = "",
    val claudeApiKey: String = "",
    val targetLanguageCode: String = "id",
    val echoTargetLanguage: Boolean = false,
    val englishArabicOnly: Boolean = false,
    val systemInstruction: String = "Terjemahkan secepat, sesingkat, dan sealami mungkin untuk subtitle real-time.",
    val audioSourceMode: AudioSourceMode = AudioSourceMode.INTERNAL_AUDIO,
    val showOriginalText: Boolean = true,
    val overlayOpacity: Float = 0.86f,
    val overlayFontSizeSp: Float = 15f,
    val overlayFontFamily: SubtitleFontFamily = SubtitleFontFamily.SANS,
    val notificationsEnabled: Boolean = true,
    val themeMode: AppThemeMode = AppThemeMode.MIDNIGHT_CYAN
) : Serializable

data class TranscriptItem(
    val timestamp: String,
    val originalText: String,
    val translatedText: String
)
