package com.la2nglive.translator.network

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import com.la2nglive.translator.model.AiProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

object MultiAiMediaClient {
    val openAiVoices = listOf("alloy", "nova", "shimmer", "echo", "fable", "onyx")

    private val client = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun translateImage(
        context: Context,
        provider: AiProvider,
        geminiKey: String,
        openAiKey: String,
        claudeKey: String,
        imageUri: Uri,
        targetLangLabel: String
    ): Result<ImageTranslationResult> {
        return when (provider) {
            AiProvider.GEMINI -> GeminiMediaClient.translateImage(context, geminiKey, imageUri, targetLangLabel)
            AiProvider.OPENAI -> translateImageOpenAi(context, openAiKey, imageUri, targetLangLabel)
            AiProvider.CLAUDE -> translateImageClaude(context, claudeKey, imageUri, targetLangLabel)
        }
    }

    suspend fun synthesizeTtsWav(
        context: Context,
        provider: AiProvider,
        geminiKey: String,
        openAiKey: String,
        text: String,
        voiceName: String,
        styleNote: String = ""
    ): Result<File> {
        return when (provider) {
            AiProvider.GEMINI -> GeminiMediaClient.synthesizeTtsWav(context, geminiKey, text, voiceName, styleNote)
            AiProvider.OPENAI -> synthesizeOpenAiTtsWav(context, openAiKey, text, voiceName)
            AiProvider.CLAUDE -> Result.failure(
                Exception("Claude API tidak menyediakan endpoint TTS audio. Pilih Gemini atau ChatGPT untuk fitur Suara & TTS.")
            )
        }
    }

    suspend fun transcribeWhisper16k(
        openAiKey: String,
        pcm16kBytes: ByteArray
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            if (openAiKey.isBlank()) {
                return@withContext Result.failure(Exception("ChatGPT (OpenAI) API Key belum diisi."))
            }
            val wavBytes = wrapPcmAsWavBytes(pcm16kBytes, sampleRate = 16_000)
            val body = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("model", "whisper-1")
                .addFormDataPart(
                    "file",
                    "audio.wav",
                    wavBytes.toRequestBody("audio/wav".toMediaType())
                )
                .build()

            val req = Request.Builder()
                .url("https://api.openai.com/v1/audio/transcriptions")
                .header("Authorization", "Bearer $openAiKey")
                .post(body)
                .build()

            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("Whisper HTTP ${res.code}: ${raw.take(160)}"))
                }
                val text = JSONObject(raw).optString("text", "").trim()
                Result.success(text)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun translateText(
        provider: AiProvider,
        openAiKey: String,
        claudeKey: String,
        sourceText: String,
        targetLangCode: String,
        enArOnly: Boolean
    ): Result<String> = withContext(Dispatchers.IO) {
        val clean = sourceText.trim()
        if (clean.isEmpty()) return@withContext Result.success("")

        val targetDesc = if (targetLangCode.equals("id-slang", ignoreCase = true)) {
            "casual everyday Indonesian slang (bahasa gaul Indonesia: gue/lo, banget, nggak, bikin, kayak, santai)"
        } else {
            "language code '$targetLangCode'"
        }
        val filterRule = if (enArOnly) {
            "STRICT: Translate ONLY if input is English or Arabic; otherwise return empty string."
        } else {
            ""
        }
        val sysPrompt = "Translate accurately and concisely for live subtitles into $targetDesc. Output ONLY the translation. $filterRule".trim()

        try {
            when (provider) {
                AiProvider.OPENAI -> {
                    val payload = JSONObject().apply {
                        put("model", "gpt-4o-mini")
                        put("temperature", 0.2)
                        put("messages", JSONArray()
                            .put(JSONObject().put("role", "system").put("content", sysPrompt))
                            .put(JSONObject().put("role", "user").put("content", clean))
                        )
                    }
                    val req = Request.Builder()
                        .url("https://api.openai.com/v1/chat/completions")
                        .header("Authorization", "Bearer $openAiKey")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().use { res ->
                        val raw = res.body?.string().orEmpty()
                        if (!res.isSuccessful) {
                            return@withContext Result.failure(Exception("OpenAI HTTP ${res.code}: ${raw.take(160)}"))
                        }
                        val out = JSONObject(raw)
                            .optJSONArray("choices")
                            ?.optJSONObject(0)
                            ?.optJSONObject("message")
                            ?.optString("content", "")
                            .orEmpty()
                            .trim()
                        Result.success(out)
                    }
                }
                AiProvider.CLAUDE -> {
                    val payload = JSONObject().apply {
                        put("model", "claude-sonnet-4-20250514")
                        put("max_tokens", 256)
                        put("system", sysPrompt)
                        put("messages", JSONArray().put(
                            JSONObject().put("role", "user").put("content", clean)
                        ))
                    }
                    val req = Request.Builder()
                        .url("https://api.anthropic.com/v1/messages")
                        .header("x-api-key", claudeKey)
                        .header("anthropic-version", "2023-06-01")
                        .post(payload.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    client.newCall(req).execute().use { res ->
                        val raw = res.body?.string().orEmpty()
                        if (!res.isSuccessful) {
                            return@withContext Result.failure(Exception("Claude HTTP ${res.code}: ${raw.take(160)}"))
                        }
                        val out = JSONObject(raw)
                            .optJSONArray("content")
                            ?.optJSONObject(0)
                            ?.optString("text", "")
                            .orEmpty()
                            .trim()
                        Result.success(out)
                    }
                }
                AiProvider.GEMINI -> Result.failure(Exception("Gunakan GeminiLiveTranslateClient untuk Gemini."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun translateImageOpenAi(
        context: Context,
        apiKey: String,
        imageUri: Uri,
        targetLangLabel: String
    ): Result<ImageTranslationResult> = withContext(Dispatchers.IO) {
        try {
            if (apiKey.isBlank()) {
                return@withContext Result.failure(Exception("ChatGPT (OpenAI) API Key belum diisi."))
            }
            val jpegBytes = encodeUriToJpeg(context, imageUri)
                ?: return@withContext Result.failure(Exception("Gagal membaca file gambar."))
            val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            val prompt = "Extract all visible text in this image and translate it accurately into $targetLangLabel.\nRespond strictly as:\nORIGINAL:\n<text>\nTRANSLATION:\n<translated>"
            val payload = JSONObject().apply {
                put("model", "gpt-4o-mini")
                put("messages", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("content", JSONArray()
                        .put(JSONObject().put("type", "text").put("text", prompt))
                        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject()
                            .put("url", "data:image/jpeg;base64,$b64")
                        ))
                    )
                }))
            }
            val req = Request.Builder()
                .url("https://api.openai.com/v1/chat/completions")
                .header("Authorization", "Bearer $apiKey")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("OpenAI HTTP ${res.code}: ${raw.take(180)}"))
                }
                val text = JSONObject(raw)
                    .optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content", "")
                    .orEmpty()
                    .trim()
                Result.success(parseOcrResponse(text))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun translateImageClaude(
        context: Context,
        apiKey: String,
        imageUri: Uri,
        targetLangLabel: String
    ): Result<ImageTranslationResult> = withContext(Dispatchers.IO) {
        try {
            if (apiKey.isBlank()) {
                return@withContext Result.failure(Exception("Claude (Anthropic) API Key belum diisi."))
            }
            val jpegBytes = encodeUriToJpeg(context, imageUri)
                ?: return@withContext Result.failure(Exception("Gagal membaca file gambar."))
            val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            val prompt = "Extract all visible text in this image and translate it accurately into $targetLangLabel.\nRespond strictly as:\nORIGINAL:\n<text>\nTRANSLATION:\n<translated>"
            val payload = JSONObject().apply {
                put("model", "claude-sonnet-4-20250514")
                put("max_tokens", 1024)
                put("messages", JSONArray().put(JSONObject().apply {
                    put("role", "user")
                    put("content", JSONArray()
                        .put(JSONObject().put("type", "image").put("source", JSONObject()
                            .put("type", "base64")
                            .put("media_type", "image/jpeg")
                            .put("data", b64)
                        ))
                        .put(JSONObject().put("type", "text").put("text", prompt))
                    )
                }))
            }
            val req = Request.Builder()
                .url("https://api.anthropic.com/v1/messages")
                .header("x-api-key", apiKey)
                .header("anthropic-version", "2023-06-01")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("Claude HTTP ${res.code}: ${raw.take(180)}"))
                }
                val text = JSONObject(raw)
                    .optJSONArray("content")
                    ?.optJSONObject(0)
                    ?.optString("text", "")
                    .orEmpty()
                    .trim()
                Result.success(parseOcrResponse(text))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private suspend fun synthesizeOpenAiTtsWav(
        context: Context,
        apiKey: String,
        text: String,
        voiceName: String
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (apiKey.isBlank()) {
                return@withContext Result.failure(Exception("ChatGPT (OpenAI) API Key belum diisi."))
            }
            val safeVoice = if (openAiVoices.contains(voiceName.lowercase())) voiceName.lowercase() else "alloy"
            val payload = JSONObject().apply {
                put("model", "tts-1")
                put("input", text.trim())
                put("voice", safeVoice)
                put("response_format", "wav")
            }
            val req = Request.Builder()
                .url("https://api.openai.com/v1/audio/speech")
                .header("Authorization", "Bearer $apiKey")
                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(req).execute().use { res ->
                if (!res.isSuccessful) {
                    val err = res.body?.string().orEmpty()
                    return@withContext Result.failure(Exception("OpenAI TTS HTTP ${res.code}: ${err.take(160)}"))
                }
                val wavBytes = res.body?.bytes()
                    ?: return@withContext Result.failure(Exception("Respons audio kosong."))
                val outDir = File(context.cacheDir, "tts_out").apply { mkdirs() }
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val wavFile = File(outDir, "LA2NG_OAI_TTS_$ts.wav")
                FileOutputStream(wavFile).use { it.write(wavBytes) }
                Result.success(wavFile)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun parseOcrResponse(text: String): ImageTranslationResult {
        val orig = text.substringAfter("ORIGINAL:", "").substringBefore("TRANSLATION:", "").trim()
        val trans = text.substringAfter("TRANSLATION:", text).trim()
        return ImageTranslationResult(
            originalText = orig.ifEmpty { "—" },
            translatedText = trans.ifEmpty { text.ifEmpty { "Tidak ada teks terdeteksi." } }
        )
    }

    private fun encodeUriToJpeg(context: Context, uri: Uri): ByteArray? {
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        val bmp = stream.use { BitmapFactory.decodeStream(it) } ?: return null
        val maxSide = 1600
        val scale = minOf(1f, maxSide.toFloat() / maxOf(bmp.width, bmp.height).toFloat())
        val resized = if (scale < 1f) {
            Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt(), (bmp.height * scale).toInt(), true)
        } else bmp
        val out = ByteArrayOutputStream()
        resized.compress(Bitmap.CompressFormat.JPEG, 88, out)
        return out.toByteArray()
    }

    private fun wrapPcmAsWavBytes(pcmData: ByteArray, sampleRate: Int): ByteArray {
        val totalDataLen = pcmData.size + 36
        val byteRate = sampleRate * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1.toShort())
            putShort(1.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(2.toShort())
            putShort(16.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmData.size)
        }.array()
        return header + pcmData
    }
}
