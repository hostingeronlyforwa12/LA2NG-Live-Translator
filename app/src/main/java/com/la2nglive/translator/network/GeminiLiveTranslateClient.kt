package com.la2nglive.translator.network

import android.util.Base64
import com.la2nglive.translator.model.TranslationSettings
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * WebSocket client ringan & low-latency untuk Gemini 4 Live Translate.
 * Khusus mode subtitle-only: mengabaikan payload audio output (tidak di-decode/putar)
 * sehingga reader thread OkHttp tidak pernah tersumbat dan transkrip mengalir instan.
 */
class GeminiLiveTranslateClient(
    private val settings: TranslationSettings,
    private val onConnected: () -> Unit,
    private val onInputTranscript: (String) -> Unit,
    private val onOutputTranscript: (String) -> Unit,
    private val onTurnComplete: () -> Unit,
    private val onGoAway: (String) -> Unit,
    private val onDisconnected: (String, Boolean) -> Unit
) {
    private val httpClient = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(15, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var isSetupComplete = false
    @Volatile
    private var closedByUser = false

    fun connect() {
        closedByUser = false
        isSetupComplete = false
        val url = "wss://generativelanguage.googleapis.com/ws/" +
            "google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent" +
            "?key=${settings.apiKey.trim()}"

        val request = Request.Builder().url(url).build()
        webSocket = httpClient.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                webSocket.send(buildSetupJson().toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                handleServerMessage(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                handleServerMessage(bytes.utf8())
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                isSetupComplete = false
                if (!closedByUser) {
                    onDisconnected(t.message ?: response?.message ?: "Koneksi terputus", true)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                isSetupComplete = false
                val msg = if (reason.isNotBlank()) "Sesi ditutup ($code): $reason" else "Sesi ditutup ($code)"
                val shouldReconnect = !closedByUser && code != 1000
                onDisconnected(msg, shouldReconnect)
            }
        })
    }

    fun sendPcmAudioChunk(pcm16kMonoBytes: ByteArray) {
        if (!isSetupComplete) return
        val ws = webSocket ?: return
        val base64Audio = Base64.encodeToString(pcm16kMonoBytes, Base64.NO_WRAP)

        // Rakit JSON ringkas tanpa overhead objek berlebih
        val json = """{"realtimeInput":{"audio":{"data":"$base64Audio","mimeType":"audio/pcm;rate=16000"}}}"""
        ws.send(json)
    }

    fun sendAudioStreamEnd() {
        try {
            webSocket?.send("""{"realtimeInput":{"audioStreamEnd":true}}""")
        } catch (_: Exception) {
        }
    }

    fun disconnect() {
        closedByUser = true
        isSetupComplete = false
        try {
            webSocket?.close(1000, "User stopped")
        } catch (_: Exception) {
        }
        webSocket = null
    }

    private fun buildSetupJson(): JSONObject {
        val isSlang = settings.targetLanguageCode.equals("id-slang", ignoreCase = true)
        val apiTargetCode = if (isSlang) "id" else settings.targetLanguageCode

        val translationConfig = JSONObject()
            .put("targetLanguageCode", apiTargetCode)
            .put("echoTargetLanguage", settings.echoTargetLanguage)

        val generationConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("translationConfig", translationConfig)

        val setup = JSONObject()
            .put("model", "models/gemini-4-live-translate")
            .put("inputAudioTranscription", JSONObject())
            .put("outputAudioTranscription", JSONObject())
            .put("generationConfig", generationConfig)

        val instructionParts = mutableListOf<String>()
        if (settings.systemInstruction.isNotBlank()) {
            instructionParts.add(settings.systemInstruction.trim())
        }
        if (isSlang) {
            instructionParts.add(
                "Gunakan bahasa gaul Indonesia (Indonesian slang) yang santai, natural, dan kekinian seperti percakapan sehari-hari anak muda (contoh: gue/lo, banget, nggak, bikin, kayak, santai). Jangan kaku atau baku."
            )
        }
        if (settings.englishArabicOnly) {
            instructionParts.add(
                "STRICT FILTER: ONLY transcribe and translate spoken English or Arabic. If the speaker uses ANY other language (Indonesian, Japanese, Korean, Chinese, Spanish, French, Russian, Thai, etc.), output NOTHING and remain completely silent. Keep valid translations ultra-short for minimum latency."
            )
        }
        val finalInstruction = instructionParts.joinToString(" ")
        if (finalInstruction.isNotBlank()) {
            setup.put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put("text", finalInstruction)
                    )
                )
            )
        }

        return JSONObject().put("setup", setup)
    }

    private fun handleServerMessage(rawJson: String) {
        // Fast-path skip: jika hanya berisi chunk audio PCM base64 tanpa transkrip/turnComplete/error
        if (!rawJson.contains("Transcription") &&
            !rawJson.contains("setupComplete") &&
            !rawJson.contains("turnComplete") &&
            !rawJson.contains("goAway") &&
            !rawJson.contains("\"error\"")
        ) {
            return
        }

        try {
            val root = JSONObject(rawJson)

            if (root.has("setupComplete")) {
                isSetupComplete = true
                onConnected()
                return
            }

            if (root.has("goAway")) {
                val timeLeft = root.getJSONObject("goAway").optString("timeLeft", "")
                onGoAway(timeLeft)
            }

            if (root.has("error")) {
                val errMsg = root.optJSONObject("error")?.optString("message", "API error") ?: "API error"
                onDisconnected(errMsg, false)
                return
            }

            val serverContent = root.optJSONObject("serverContent") ?: return

            serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { txt ->
                if (txt.isNotEmpty()) onInputTranscript(txt)
            }

            serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { txt ->
                if (txt.isNotEmpty()) onOutputTranscript(txt)
            }

            if (serverContent.optBoolean("turnComplete", false)) {
                onTurnComplete()
            }
        } catch (_: Exception) {
        }
    }
}
