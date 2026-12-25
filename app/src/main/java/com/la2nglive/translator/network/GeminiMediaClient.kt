package com.la2nglive.translator.network

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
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

data class ImageTranslationResult(
    val originalText: String,
    val translatedText: String
)

object GeminiMediaClient {
    val geminiVoices = listOf("Kore", "Puck", "Aoede", "Charon", "Fenrir", "Leda", "Orus", "Zephyr")

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    suspend fun translateImage(
        context: Context,
        apiKey: String,
        imageUri: Uri,
        targetLangLabel: String
    ): Result<ImageTranslationResult> = withContext(Dispatchers.IO) {
        try {
            if (apiKey.isBlank()) {
                return@withContext Result.failure(Exception("API Key Gemini belum diisi."))
            }
            val jpegBytes = encodeUriToJpeg(context, imageUri)
                ?: return@withContext Result.failure(Exception("Gagal membaca file gambar."))
            val b64 = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

            val prompt = """
Extract all visible text in this image and translate it accurately and naturally into $targetLangLabel.
Respond strictly in this plain format:
ORIGINAL:
<extracted original text>
TRANSLATION:
<translated text>
""".trimIndent()

            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray()
                        .put(JSONObject().put("text", prompt))
                        .put(JSONObject().put("inlineData", JSONObject()
                            .put("mimeType", "image/jpeg")
                            .put("data", b64)
                        ))
                    )
                }))
            }

            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent?key=$apiKey"
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${res.code}: ${raw.take(180)}"))
                }
                val root = JSONObject(raw)
                val text = root
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
                    .trim()

                val orig = text.substringAfter("ORIGINAL:", "").substringBefore("TRANSLATION:", "").trim()
                val trans = text.substringAfter("TRANSLATION:", text).trim()
                Result.success(
                    ImageTranslationResult(
                        originalText = orig.ifEmpty { "—" },
                        translatedText = trans.ifEmpty { text.ifEmpty { "Tidak ada teks terdeteksi." } }
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun synthesizeTtsWav(
        context: Context,
        apiKey: String,
        text: String,
        voiceName: String,
        styleNote: String = ""
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            if (apiKey.isBlank()) {
                return@withContext Result.failure(Exception("API Key Gemini belum diisi."))
            }
            val cleanText = text.trim()
            if (cleanText.isEmpty()) {
                return@withContext Result.failure(Exception("Teks TTS tidak boleh kosong."))
            }

            val finalPrompt = if (styleNote.isNotBlank()) {
                "Read aloud naturally ($styleNote): $cleanText"
            } else {
                cleanText
            }

            val bodyJson = JSONObject().apply {
                put("contents", JSONArray().put(JSONObject().apply {
                    put("parts", JSONArray().put(JSONObject().put("text", finalPrompt)))
                }))
                put("generationConfig", JSONObject().apply {
                    put("responseModalities", JSONArray().put("AUDIO"))
                    put("temperature", 1.0)
                    put("speechConfig", JSONObject().put("voiceConfig", JSONObject().put(
                        "prebuiltVoiceConfig", JSONObject().put("voiceName", voiceName)
                    )))
                })
            }

            val url = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash-preview-tts:generateContent?key=$apiKey"
            val req = Request.Builder()
                .url(url)
                .post(bodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(req).execute().use { res ->
                val raw = res.body?.string().orEmpty()
                if (!res.isSuccessful) {
                    return@withContext Result.failure(Exception("HTTP ${res.code}: ${raw.take(180)}"))
                }
                val root = JSONObject(raw)
                val inlineData = root
                    .optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                    ?.optJSONObject(0)
                    ?.optJSONObject("inlineData")
                    ?: return@withContext Result.failure(Exception("Respons audio kosong dari server."))

                val pcmB64 = inlineData.optString("data", "")
                if (pcmB64.isEmpty()) {
                    return@withContext Result.failure(Exception("Data audio kosong."))
                }
                val pcmBytes = Base64.decode(pcmB64, Base64.DEFAULT)

                val outDir = File(context.cacheDir, "tts_out").apply { mkdirs() }
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val wavFile = File(outDir, "LA2NG_TTS_$ts.wav")
                writeWav24kMono(wavFile, pcmBytes)
                Result.success(wavFile)
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun saveWavToMusic(context: Context, wavFile: File): Result<String> {
        return try {
            val fileName = wavFile.name
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/LA2NG")
                    put(MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return Result.failure(Exception("Gagal membuat file di folder Music."))

            resolver.openOutputStream(uri)?.use { out ->
                wavFile.inputStream().use { inp -> inp.copyTo(out) }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Audio.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
            }
            Result.success("Music/LA2NG/$fileName")
        } catch (e: Exception) {
            Result.failure(e)
        }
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

    private fun writeWav24kMono(file: File, pcmData: ByteArray) {
        val sampleRate = 24_000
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
        FileOutputStream(file).use {
            it.write(header)
            it.write(pcmData)
        }
    }
}
