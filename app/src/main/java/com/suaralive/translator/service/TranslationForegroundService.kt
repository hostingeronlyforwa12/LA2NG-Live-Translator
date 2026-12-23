package com.suaralive.translator.service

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
import com.suaralive.translator.MainActivity
import com.suaralive.translator.audio.InternalAudioCaptureManager
import com.suaralive.translator.data.TranscriptHistoryStore
import com.suaralive.translator.model.AudioSourceMode
import com.suaralive.translator.model.TranscriptItem
import com.suaralive.translator.model.TranslationSettings
import com.suaralive.translator.network.GeminiLiveTranslateClient
import com.suaralive.translator.overlay.FloatingOverlayManager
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
        const val ACTION_SHOW_OVERLAY = "com.suaralive.translator.ACTION_SHOW_OVERLAY"
        const val ACTION_START_TRANSLATION = "com.suaralive.translator.ACTION_START_TRANSLATION"
        const val ACTION_STOP_TRANSLATION = "com.suaralive.translator.ACTION_STOP_TRANSLATION"
        const val ACTION_CLOSE_ALL = "com.suaralive.translator.ACTION_CLOSE_ALL"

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
    private var senderJob: Job? = null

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
                onSettingsChanged = { echo, op, fs, ff ->
                    val echoChanged = currentSettings.echoTargetLanguage != echo
                    currentSettings = currentSettings.copy(
                        echoTargetLanguage = echo,
                        overlayOpacity = op,
                        overlayFontSizeSp = fs,
                        overlayFontFamily = ff
                    )
                    getSharedPreferences("la2ng_prefs", Context.MODE_PRIVATE).edit()
                        .putBoolean("echo_target", echo)
                        .putFloat("opacity", op)
                        .putFloat("font_size", fs)
                        .putString("font_family", ff.name)
                        .apply()
                    if (echoChanged && userRequestedRunning) {
                        inBuffer.clear()
                        outBuffer.clear()
                        geminiClient?.disconnect()
                        connectGemini()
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
        activeSessionId = historyStore.startNewSession(currentSettings.targetLanguageCode)
        startSenderLoop()
        connectGemini()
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
            activeSessionId = historyStore.startNewSession(newCode)
            reconnectSoon()
        } else {
            _statusText.value = "Target: ${newCode.uppercase()} (Standby)"
            overlayManager?.updateStatus("Target ${newCode.uppercase()}")
        }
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
                appendPaged(inBuffer, chunk, MAX_PAGE_ORIG_CHARS, saveHistoryOnReset = false)
                overlayManager?.updateSubtitles(
                    tidySubtitle(inBuffer.toString()),
                    tidySubtitle(outBuffer.toString())
                )
            },
            onOutputTranscript = { chunk ->
                appendPaged(outBuffer, chunk, MAX_PAGE_TRANS_CHARS, saveHistoryOnReset = true)
                overlayManager?.updateSubtitles(
                    tidySubtitle(inBuffer.toString()),
                    tidySubtitle(outBuffer.toString())
                )
            },
            onTurnComplete = {
                val orig = inBuffer.toString().trim()
                val trans = outBuffer.toString().trim()
                if (orig.isNotEmpty() || trans.isNotEmpty()) {
                    val item = TranscriptItem(
                        timestamp = timeFmt.format(Date()),
                        originalText = orig.ifEmpty { "—" },
                        translatedText = trans.ifEmpty { "—" }
                    )
                    _transcripts.value = (_transcripts.value + item).takeLast(80)
                    val sid = activeSessionId ?: historyStore.startNewSession(currentSettings.targetLanguageCode).also { activeSessionId = it }
                    historyStore.appendItem(sid, item, currentSettings.targetLanguageCode)
                }
                inBuffer.clear()
                outBuffer.clear()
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
        inBuffer.clear()
        outBuffer.clear()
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

    private fun appendPaged(
        sb: StringBuilder,
        chunk: String,
        maxChars: Int,
        saveHistoryOnReset: Boolean
    ) {
        val cleanChunk = chunk.replace(Regex("\\s+"), " ")
        if (sb.isNotEmpty() && sb.length + cleanChunk.length > maxChars) {
            if (saveHistoryOnReset) {
                val orig = inBuffer.toString().trim()
                val trans = outBuffer.toString().trim()
                if (orig.isNotEmpty() || trans.isNotEmpty()) {
                    val item = TranscriptItem(
                        timestamp = timeFmt.format(Date()),
                        originalText = orig.ifEmpty { "—" },
                        translatedText = trans.ifEmpty { "—" }
                    )
                    _transcripts.value = (_transcripts.value + item).takeLast(80)
                }
                // Hapus kedua buffer agar langsung mulai halaman subtitle baru yang bersih
                inBuffer.clear()
                outBuffer.clear()
            } else {
                sb.clear()
            }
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
