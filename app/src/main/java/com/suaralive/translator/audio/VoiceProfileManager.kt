package com.suaralive.translator.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class VoiceProfile(
    val id: String,
    val name: String,
    val filePath: String,
    val mappedGeminiVoice: String = "Kore",
    val styleHint: String = "warm and natural",
    val createdAt: Long = System.currentTimeMillis()
)

class VoiceProfileManager(private val context: Context) {
    private val dir = File(context.filesDir, "voice_profiles").apply { mkdirs() }
    private val metaFile = File(context.filesDir, "voice_profiles.json")
    private var recorder: MediaRecorder? = null
    private var player: MediaPlayer? = null
    private var currentRecordingFile: File? = null

    fun loadProfiles(): List<VoiceProfile> {
        if (!metaFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(metaFile.readText(Charsets.UTF_8))
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val path = o.optString("filePath")
                    if (File(path).exists()) {
                        add(
                            VoiceProfile(
                                id = o.optString("id"),
                                name = o.optString("name", "Suara Saya"),
                                filePath = path,
                                mappedGeminiVoice = o.optString("voice", "Kore"),
                                styleHint = o.optString("style", "warm and natural"),
                                createdAt = o.optLong("createdAt", 0L)
                            )
                        )
                    }
                }
            }.sortedByDescending { it.createdAt }
        }.getOrDefault(emptyList())
    }

    private fun saveProfiles(list: List<VoiceProfile>) {
        runCatching {
            val arr = JSONArray()
            list.forEach { p ->
                arr.put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("filePath", p.filePath)
                    put("voice", p.mappedGeminiVoice)
                    put("style", p.styleHint)
                    put("createdAt", p.createdAt)
                })
            }
            metaFile.writeText(arr.toString(), Charsets.UTF_8)
        }
    }

    fun startRecording(): Result<File> {
        return try {
            stopPlayback()
            val outFile = File(dir, "voice_${System.currentTimeMillis()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioSamplingRate(24_000)
            r.setAudioEncodingBitRate(96_000)
            r.setOutputFile(outFile.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            currentRecordingFile = outFile
            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun stopRecordingAndSave(name: String, mappedVoice: String, styleHint: String): Result<VoiceProfile> {
        val file = currentRecordingFile ?: return Result.failure(Exception("Tidak ada rekaman aktif."))
        return try {
            recorder?.stop()
            recorder?.release()
            recorder = null
            currentRecordingFile = null
            val profile = VoiceProfile(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "Suara Saya" },
                filePath = file.absolutePath,
                mappedGeminiVoice = mappedVoice,
                styleHint = styleHint
            )
            saveProfiles(listOf(profile) + loadProfiles())
            Result.success(profile)
        } catch (e: Exception) {
            try { recorder?.release() } catch (_: Exception) {}
            recorder = null
            currentRecordingFile = null
            Result.failure(e)
        }
    }

    fun importFromUri(uri: Uri, name: String, mappedVoice: String, styleHint: String): Result<VoiceProfile> {
        return try {
            val outFile = File(dir, "voice_imp_${System.currentTimeMillis()}.audio")
            val inp = context.contentResolver.openInputStream(uri)
                ?: return Result.failure(Exception("Gagal membaca file audio."))
            inp.use { src ->
                FileOutputStream(outFile).use { dst -> src.copyTo(dst) }
            }
            val profile = VoiceProfile(
                id = UUID.randomUUID().toString(),
                name = name.ifBlank { "Sampel Impor" },
                filePath = outFile.absolutePath,
                mappedGeminiVoice = mappedVoice,
                styleHint = styleHint
            )
            saveProfiles(listOf(profile) + loadProfiles())
            Result.success(profile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun playFile(filePath: String, onComplete: () -> Unit = {}) {
        stopPlayback()
        runCatching {
            player = MediaPlayer().apply {
                setDataSource(filePath)
                setOnCompletionListener {
                    stopPlayback()
                    onComplete()
                }
                prepare()
                start()
            }
        }
    }

    fun stopPlayback() {
        runCatching {
            player?.stop()
            player?.release()
        }
        player = null
    }

    fun deleteProfile(profile: VoiceProfile) {
        runCatching { File(profile.filePath).delete() }
        saveProfiles(loadProfiles().filterNot { it.id == profile.id })
    }

    fun release() {
        try { recorder?.stop(); recorder?.release() } catch (_: Exception) {}
        recorder = null
        stopPlayback()
    }
}
