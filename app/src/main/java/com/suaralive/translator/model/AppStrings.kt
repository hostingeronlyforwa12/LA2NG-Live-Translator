package com.suaralive.translator.model

enum class UiLanguage(val code: String, val label: String, val shortLabel: String) {
    ID("id", "Bahasa Indonesia", "ID"),
    EN("en", "English", "EN"),
    JA("ja", "日本語", "JA"),
    KO("ko", "한국어", "KO")
}

data class UiStrings(
    val settingsTitle: String,
    val uiLangSection: String,
    val themeSection: String,
    val notifSection: String,
    val showOverlay: String,
    val closeOverlay: String,
    val imgTranslateBtn: String,
    val voiceTtsBtn: String,
    val historyTitle: String,
    val howToUse: String,
    val saveApiKey: String,
    val copyAll: String,
    val deleteAll: String,
    val close: String
)

fun stringsFor(lang: UiLanguage): UiStrings = when (lang) {
    UiLanguage.ID -> UiStrings(
        settingsTitle = "Pengaturan",
        uiLangSection = "Bahasa Antarmuka",
        themeSection = "Tema Aplikasi",
        notifSection = "Notifikasi & Privasi",
        showOverlay = "Tampilkan Floating Overlay",
        closeOverlay = "Tutup Floating Overlay",
        imgTranslateBtn = "Terjemah Gambar",
        voiceTtsBtn = "Suara & TTS",
        historyTitle = "Riwayat Transkrip",
        howToUse = "Panduan",
        saveApiKey = "Simpan API Key",
        copyAll = "Salin Semua",
        deleteAll = "Hapus Semua",
        close = "Tutup"
    )
    UiLanguage.EN -> UiStrings(
        settingsTitle = "Settings",
        uiLangSection = "Interface Language",
        themeSection = "App Theme",
        notifSection = "Notifications & Privacy",
        showOverlay = "Show Floating Overlay",
        closeOverlay = "Close Floating Overlay",
        imgTranslateBtn = "Image Translate",
        voiceTtsBtn = "Voice & TTS",
        historyTitle = "Transcript History",
        howToUse = "Guide",
        saveApiKey = "Save API Key",
        copyAll = "Copy All",
        deleteAll = "Clear All",
        close = "Close"
    )
    UiLanguage.JA -> UiStrings(
        settingsTitle = "設定",
        uiLangSection = "表示言語",
        themeSection = "アプリテーマ",
        notifSection = "通知とプライバシー",
        showOverlay = "フローティング表示",
        closeOverlay = "オーバーレイを閉じる",
        imgTranslateBtn = "画像翻訳",
        voiceTtsBtn = "音声 & TTS",
        historyTitle = "翻訳履歴",
        howToUse = "ガイド",
        saveApiKey = "APIキー保存",
        copyAll = "すべてコピー",
        deleteAll = "すべて削除",
        close = "閉じる"
    )
    UiLanguage.KO -> UiStrings(
        settingsTitle = "설정",
        uiLangSection = "인터페이스 언어",
        themeSection = "앱 테마",
        notifSection = "알림 및 개인정보",
        showOverlay = "플로팅 오버레이 표시",
        closeOverlay = "오버레이 닫기",
        imgTranslateBtn = "이미지 번역",
        voiceTtsBtn = "음성 & TTS",
        historyTitle = "번역 기록",
        howToUse = "가이드",
        saveApiKey = "API 키 저장",
        copyAll = "전체 복사",
        deleteAll = "전체 삭제",
        close = "닫기"
    )
}
