package com.la2nglive.translator.service

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.la2nglive.translator.MainActivity
import com.la2nglive.translator.audio.InternalAudioCaptureManager
import com.la2nglive.translator.data.TranscriptHistoryStore
import com.la2nglive.translator.model.AudioSourceMode
import com.la2nglive.translator.model.TranscriptItem
import com.la2nglive.translator.model.TranslationSettings
import com.la2nglive.translator.model.AiProvider
import com.la2nglive.translator.network.GeminiLiveTranslateClient
import com.la2nglive.translator.network.MultiAiMediaClient
import com.la2nglive.translator.overlay.FloatingOverlayManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground Service LA2NG Live (Ultra-Low Latency):
 * - Memakai Channel(DROP_OLDEST) untuk audio keluar sehingga saat jaringan melambat,
 *   audio basi langsung dibuang dan subtitle TIDAK menumpuk delay!
 */
class TranslationForegroundService : Service() {

    companion object {
        const val ACTION_SHOW_OVERLAY = "com.la2nglive.translator.ACTION_SHOW_OVERLAY"
        const val ACTION_START_TRANSLATION = "com.la2nglive.translator.ACTION_START_TRANSLATION"
        const val ACTION_STOP_TRANSLATION = "com.la2nglive.translator.ACTION_STOP_TRANSLATION"
        const val ACTION_CLOSE_ALL = "com.la2nglive.translator.ACTION_CLOSE_ALL"

        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"
        const val EXTRA_SETTINGS = "extra_settings"

        private const val CHANNEL_ID = "la2ng_live_subtitle_channel"
        private const val NOTIFICATION_ID = 1001
        private const val MAX_PAGE_TRANS_CHARS = 120
        private const val MAX_PAGE_ORIG_CHARS = 85

        private val _isOverlayActive = MutableStateFlow(false)
        val isOverlayActive: StateFlow<Boolean> = _isOverlayActive.asStateFlow()

        private val _isTranslating = MutableStateFlow(false)
        val isTranslating: StateFlow<Boolean> = _isTranslating.asStateFlow()

        private val _statusText = MutableStateFlow("Siap")
        val statusText: StateFlow<String> = _statusText.asStateFlow()

        private val _transcripts = MutableStateFlow<List<TranscriptItem>>(emptyList())
        val transcripts: StateFlow<List<TranscriptItem>> = _transcripts.asStateFlow()

        private val _activeTargetLang = MutableStateFlow("id")
        val activeTargetLang: StateFlow<String> = _activeTargetLang.asStateFlow()

        fun clearTranscripts() {
            _transcripts.value = emptyList()
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var mediaProjection: MediaProjection? = null
    private var audioCapture: InternalAudioCaptureManager? = null
    private var geminiClient: GeminiLiveTranslateClient? = null
    private var overlayManager: FloatingOverlayManager? = null
    private lateinit var historyStore: TranscriptHistoryStore
    private var activeSessionId: String? = null
    @Volatile private var blockedByFastFilter = false
    private var senderJob: Job? = null
    private var restPcmBuffer = java.io.ByteArrayOutputStream()

    // Buffer 25 * 80ms = 2 detik supaya jaringan goyang tidak membuang kata saat bicara cepat
    private val outboundAudio = Channel<ByteArray>(
        capacity = 25,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )

    private var currentSettings: TranslationSettings = TranslationSettings()
    private val inBuffer = StringBuilder()
    private val outBuffer = StringBuilder()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    @Volatile
    private var userRequestedRunning = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        historyStore = TranscriptHistoryStore(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CLOSE_ALL -> {
                closeEverything()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_STOP_TRANSLATION -> {
                pauseTranslation()
                return START_NOT_STICKY
            }
            ACTION_SHOW_OVERLAY, ACTION_START_TRANSLATION -> {
                @Suppress("DEPRECATION")
                val settings = (intent.getSerializableExtra(EXTRA_SETTINGS) as? TranslationSettings)
                    ?: currentSettings
                currentSettings = settings
                _activeTargetLang.value = settings.targetLanguageCode

                val notif = buildNotification(
                    if (settings.notificationsEnabled) "Overlay siap • Ketuk Start di layar"
                    else "Aktif"
                )
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                @Suppress("DEPRECATION")
                val resultData: Intent? = intent.getParcelableExtra(EXTRA_RESULT_DATA)
                val useMediaProjection =
                    settings.audioSourceMode == AudioSourceMode.INTERNAL_AUDIO && resultData != null

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val fgType = if (useMediaProjection) {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    } else {
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                    }
                    startForeground(NOTIFICATION_ID, notif, fgType)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && useMediaProjection) {
                    startForeground(
                        NOTIFICATION_ID,
                        notif,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notif)
                }

                if (useMediaProjection && mediaProjection == null) {
                    val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    mediaProjection = mpManager.getMediaProjection(resultCode, resultData!!)
                }

                ensureOverlayShown()
                if (intent.action == ACTION_START_TRANSLATION) {
                    beginTranslation()
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureOverlayShown() {
        if (overlayManager == null) {
            overlayManager = FloatingOverlayManager(
                context = this,
                onStartStopClicked = {
                    if (_isTranslating.value) pauseTranslation() else beginTranslation()
                },
                onTargetLanguageChanged = { newCode ->
                    switchTargetLanguage(newCode)
                },
                onSettingsChanged = { echo, enAr, op, fs, ff ->
                    val needsReconnect = (currentSettings.echoTargetLanguage != echo) ||
                        (currentSettings.englishArabicOnly != enAr)
                    currentSettings = currentSettings.copy(
                        echoTargetLanguage = echo,
                        englishArabicOnly = enAr,
                        overlayOpacity = op,
                        overlayFontSizeSp = fs,
                        overlayFontFamily = ff
                    )
                    getSharedPreferences("la2ng_prefs", Context.MODE_PRIVATE).edit()
                        .putBoolean("echo_target", echo)
                        .putBoolean("en_ar_only", enAr)
                        .putFloat("opacity", op)
                        .putFloat("font_size", fs)
                        .putString("font_family", ff.name)
                        .apply()
                    if (needsReconnect && userRequestedRunning) {
                        flushActiveBuffersToHistory()
                        reconnectSoon()
                    }
                },
                onCloseRequested = {
                    closeEverything()
                    stopSelf()
                }
            )
        }
        _isOverlayActive.value = true
        overlayManager?.show(
            opacity = currentSettings.overlayOpacity,
            fontSizeSp = currentSettings.overlayFontSizeSp,
            fontFamily = currentSettings.overlayFontFamily,
            showOriginal = currentSettings.showOriginalText,
            echoTarget = currentSettings.echoTargetLanguage,
            enArOnly = currentSettings.englishArabicOnly,
            langCode = currentSettings.targetLanguageCode,
            translating = _isTranslating.value
        )
    }

    private fun beginTranslation() {
        if (currentSettings.apiKey.isBlank()) {
            _statusText.value = "API key kosong"
            overlayManager?.updateStatus("API key kosong")
            return
        }
        userRequestedRunning = true
        _isTranslating.value = true
        _statusText.value = "Menghubungkan..."
        inBuffer.clear()
        outBuffer.clear()
        overlayManager?.setTranslatingState(true, "Menghubungkan...")
        if (currentSettings.notificationsEnabled) {
            updateNotification("Live subtitle aktif (${currentSettings.targetLanguageCode.uppercase()})")
        }
        activeSessionId = java.util.UUID.randomUUID().toString()
        if (currentSettings.aiProvider == AiProvider.GEMINI) {
            startSenderLoop()
            connectGemini()
        } else {
            startRestTranslationLoop()
        }
    }


    private fun switchTargetLanguage(newCode: String) {
        if (currentSettings.targetLanguageCode.equals(newCode, ignoreCase = true)) return
        currentSettings = currentSettings.copy(targetLanguageCode = newCode)
        _activeTargetLang.value = newCode
        getSharedPreferences("la2ng_prefs", Context.MODE_PRIVATE)
            .edit().putString("target_lang", newCode).apply()

        if (userRequestedRunning) {
            inBuffer.clear()
            outBuffer.clear()
            _statusText.value = "Ganti → ${newCode.uppercase()}"
            overlayManager?.updateStatus("→ ${newCode.uppercase()}")
            if (currentSettings.notificationsEnabled) {
                updateNotification("Live subtitle aktif (${newCode.uppercase()})")
            }
            flushActiveBuffersToHistory()
            if (currentSettings.aiProvider == AiProvider.GEMINI) reconnectSoon()
        } else {
            _statusText.value = "Target: ${newCode.uppercase()} (Standby)"
            overlayManager?.updateStatus("Target ${newCode.uppercase()}")
        }
    }

    private fun startRestTranslationLoop() {
        restPcmBuffer = java.io.ByteArrayOutputStream()
        senderJob?.cancel()
        _statusText.value = "Live • ${currentSettings.aiProvider.shortLabel}"
        overlayManager?.updateStatus("Live (${currentSettings.aiProvider.shortLabel})")
        startAudioCapture()

        val targetBytes = 16_000 * 2 * 2 // ~2.0 detik audio 16kHz 16-bit mono per segmen
        senderJob = serviceScope.launch {
            for (chunk in outboundAudio) {
                if (!userRequestedRunning) break
                restPcmBuffer.write(chunk)
                if (restPcmBuffer.size() >= targetBytes) {
                    val pcm = restPcmBuffer.toByteArray()
                    restPcmBuffer.reset()
                    if (isLowEnergySilence(pcm)) continue

                    val whisperRes = MultiAiMediaClient.transcribeWhisper16k(
                        openAiKey = currentSettings.openAiApiKey.trim(),
                        pcm16kBytes = pcm
                    )
                    val wErr = whisperRes.exceptionOrNull()
                    if (wErr != null) {
                        overlayManager?.updateStatus(wErr.message?.take(28) ?: "Error STT")
                        continue
                    }
                    val heard = whisperRes.getOrNull().orEmpty().trim()
                    if (heard.isEmpty()) continue
                    if (currentSettings.englishArabicOnly && containsDisallowedScript(heard)) continue

                    val transRes = MultiAiMediaClient.translateText(
                        provider = currentSettings.aiProvider,
                        openAiKey = currentSettings.openAiApiKey.trim(),
                        claudeKey = currentSettings.claudeApiKey.trim(),
                        sourceText = heard,
                        targetLangCode = currentSettings.targetLanguageCode,
                        enArOnly = currentSettings.englishArabicOnly
                    )
                    val tErr = transRes.exceptionOrNull()
                    if (tErr != null) {
                        overlayManager?.updateStatus(tErr.message?.take(28) ?: "Error AI")
                        continue
                    }
                    val translated = transRes.getOrNull().orEmpty().trim()
                    if (translated.isEmpty()) continue

                    inBuffer.clear()
                    outBuffer.clear()
                    inBuffer.append(heard)
                    outBuffer.append(translated)
                    overlayManager?.updateSubtitles(heard, translated)
                    flushActiveBuffersToHistory()
                }
            }
        }
    }

    private fun isLowEnergySilence(pcm: ByteArray): Boolean {
        var sumSq = 0.0
        var count = 0
        var i = 0
        while (i + 1 < pcm.size) {
            val lo = pcm[i].toInt() and 0xFF
            val hi = pcm[i + 1].toInt()
            val sample = ((hi shl 8) or lo).toShort().toDouble()
            sumSq += sample * sample
            count++
            i += 2
        }
        if (count == 0) return true
        val rms = kotlin.math.sqrt(sumSq / count)
        return rms < 280.0
    }

    private fun startSenderLoop() {
        senderJob?.cancel()
        senderJob = serviceScope.launch {
            for (chunk in outboundAudio) {
                if (userRequestedRunning) {
                    geminiClient?.sendPcmAudioChunk(chunk)
                }
            }
        }
    }

    private fun connectGemini() {
        geminiClient?.disconnect()
        geminiClient = GeminiLiveTranslateClient(
            settings = currentSettings,
            onConnected = {
                if (!userRequestedRunning) return@GeminiLiveTranslateClient
                _statusText.value = "Live • ${currentSettings.targetLanguageCode.uppercase()}"
                overlayManager?.updateStatus("Live")
                startAudioCapture()
            },
            onInputTranscript = { chunk ->
                if (currentSettings.englishArabicOnly && containsDisallowedScript(chunk)) {
                    blockedByFastFilter = true
                    inBuffer.clear()
                    outBuffer.clear()
                    overlayManager?.updateSubtitles("", "")
                    return@GeminiLiveTranslateClient
                }
                blockedByFastFilter = false
                appendSynced(inBuffer, chunk, MAX_PAGE_ORIG_CHARS, isInput = true)
                overlayManager?.updateSubtitles(
                    tidySubtitle(inBuffer.toString()),
                    tidySubtitle(outBuffer.toString())
                )
            },
            onOutputTranscript = { chunk ->
                if (currentSettings.englishArabicOnly && blockedByFastFilter) {
                    return@GeminiLiveTranslateClient
                }
                appendSynced(outBuffer, chunk, MAX_PAGE_TRANS_CHARS, isInput = false)
                overlayManager?.updateSubtitles(
                    tidySubtitle(inBuffer.toString()),
                    tidySubtitle(outBuffer.toString())
                )
            },
            onTurnComplete = {
                flushActiveBuffersToHistory()
            },
            onGoAway = {
                if (userRequestedRunning) {
                    overlayManager?.updateStatus("Reconnect...")
                    reconnectSoon()
                }
            },
            onDisconnected = { reason, shouldReconnect ->
                if (userRequestedRunning && shouldReconnect) {
                    _statusText.value = "Reconnect..."
                    overlayManager?.updateStatus("Reconnect...")
                    reconnectSoon()
                } else if (userRequestedRunning) {
                    _statusText.value = reason
                    pauseTranslation()
                    overlayManager?.updateStatus("Terputus")
                }
            }
        ).also { it.connect() }
    }

    private fun reconnectSoon() {
        audioCapture?.stop()
        serviceScope.launch {
            delay(350)
            if (userRequestedRunning) {
                inBuffer.clear()
                outBuffer.clear()
                connectGemini()
            }
        }
    }

    private fun startAudioCapture() {
        audioCapture?.stop()
        audioCapture = InternalAudioCaptureManager(
            onAudioChunk = { chunk ->
                outboundAudio.trySend(chunk)
            },
            onError = { err ->
                _statusText.value = err
                overlayManager?.updateStatus("Audio err")
            }
        )

        val mp = mediaProjection
        if (currentSettings.audioSourceMode == AudioSourceMode.INTERNAL_AUDIO && mp != null) {
            audioCapture?.startInternalCapture(serviceScope, mp)
        } else {
            audioCapture?.startMicCapture(serviceScope)
        }
    }

    private fun pauseTranslation() {
        userRequestedRunning = false
        _isTranslating.value = false
        _statusText.value = "Standby (Overlay aktif)"
        audioCapture?.stop()
        audioCapture = null
        senderJob?.cancel()
        senderJob = null
        geminiClient?.sendAudioStreamEnd()
        geminiClient?.disconnect()
        geminiClient = null
        flushActiveBuffersToHistory()
        activeSessionId = null
        overlayManager?.setTranslatingState(false, "Standby")
        if (currentSettings.notificationsEnabled) {
            updateNotification("Overlay standby • Ketuk Start di layar")
        }
    }

    private fun closeEverything() {
        pauseTranslation()
        _isOverlayActive.value = false
        _statusText.value = "Siap"
        overlayManager?.dismiss()
        overlayManager = null
        mediaProjection?.stop()
        mediaProjection = null
    }

    private fun containsDisallowedScript(text: String): Boolean {
        for (ch in text) {
            val block = Character.UnicodeBlock.of(ch) ?: continue
            val isAllowed = block == Character.UnicodeBlock.BASIC_LATIN ||
                block == Character.UnicodeBlock.LATIN_1_SUPPLEMENT ||
                block == Character.UnicodeBlock.GENERAL_PUNCTUATION ||
                block == Character.UnicodeBlock.ARABIC ||
                block == Character.UnicodeBlock.ARABIC_SUPPLEMENT ||
                block == Character.UnicodeBlock.ARABIC_EXTENDED_A ||
                block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_A ||
                block == Character.UnicodeBlock.ARABIC_PRESENTATION_FORMS_B ||
                ch.isWhitespace()
            if (!isAllowed && ch.isLetter()) {
                return true
            }
        }
        return false
    }

    private fun flushActiveBuffersToHistory() {
        if (currentSettings.englishArabicOnly && blockedByFastFilter) {
            inBuffer.clear()
            outBuffer.clear()
            blockedByFastFilter = false
            return
        }
        val orig = tidySubtitle(inBuffer.toString())
        val trans = tidySubtitle(outBuffer.toString())
        if (orig.isNotEmpty() || trans.isNotEmpty()) {
            val item = TranscriptItem(
                timestamp = timeFmt.format(Date()),
                originalText = orig.ifEmpty { "—" },
                translatedText = trans.ifEmpty { "—" }
            )
            _transcripts.value = (_transcripts.value + item).takeLast(80)
            val sid = activeSessionId ?: java.util.UUID.randomUUID().toString().also { activeSessionId = it }
            historyStore.appendItem(sid, item, currentSettings.targetLanguageCode)
        }
        inBuffer.clear()
        outBuffer.clear()
    }

    /**
     * Menjaga teks asli (inBuffer) dan teks terjemahan (outBuffer) SELALU sinkron:
     * tidak pernah menghapus salah satu buffer sendirian. Saat salah satu mencapai batas
     * halaman, keduanya di-flush ke riwayat dan direset bersamaan.
     */
    private fun appendSynced(
        sb: StringBuilder,
        chunk: String,
        maxChars: Int,
        isInput: Boolean
    ) {
        val cleanChunk = chunk.replace(Regex("\\s+"), " ")
        val exceedsLimit = sb.isNotEmpty() && (sb.length + cleanChunk.length > maxChars)
        val softSentenceBreak = sb.length > (maxChars * 0.72f).toInt() &&
            Regex("^[\\s]*[.?!]\\s*").containsMatchIn(cleanChunk)

        // Hanya reset KEDUA buffer bersamaan saat bahasa target (outBuffer) penuh
        if (!isInput && (exceedsLimit || softSentenceBreak)) {
            flushActiveBuffersToHistory()
        }
        if (sb.isEmpty()) {
            sb.append(cleanChunk.trimStart())
        } else {
            sb.append(cleanChunk)
        }
    }

    /**
     * Merapikan spasi ganda serta menambahkan spasi setelah tanda baca (. ? ! ,)
     * jika chunk dari server langsung menyambung ke huruf berikutnya.
     */
    private fun tidySubtitle(raw: String): String {
        return raw
            .replace(Regex("([.?!,])([A-Za-zÀ-ÿ])"), "$1 $2")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    override fun onDestroy() {
        closeEverything()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            "LA2NG Live Subtitle",
            NotificationManager.IMPORTANCE_LOW
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE
        )
        val closeIntent = PendingIntent.getService(
            this, 1,
            Intent(this, TranslationForegroundService::class.java).apply { action = ACTION_CLOSE_ALL },
            PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("LA2NG Live")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openIntent)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Tutup", closeIntent)
            .setOngoing(true)
            .build()
    }

    private fun updateNotification(text: String) {
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(text))
    }
}
