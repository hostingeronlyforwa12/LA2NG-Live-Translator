package com.la2nglive.translator

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import com.la2nglive.translator.model.AiProvider
import com.la2nglive.translator.model.AppThemeMode
import com.la2nglive.translator.model.AudioSourceMode
import com.la2nglive.translator.model.TranslationSettings
import com.la2nglive.translator.service.TranslationForegroundService
import com.la2nglive.translator.ui.MainScreen
import com.la2nglive.translator.ui.SuaraLiveTheme

class MainActivity : ComponentActivity() {

    private var pendingSettings: TranslationSettings? = null

    private val audioPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioOk = results[Manifest.permission.RECORD_AUDIO] ?: false
        if (audioOk) {
            pendingSettings?.let { proceedAfterRuntimePermissions(it) }
        } else {
            Toast.makeText(this, "Izin audio diperlukan.", Toast.LENGTH_LONG).show()
        }
    }

    private val mediaProjectionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val settings = pendingSettings ?: return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK && result.data != null) {
            launchOverlayService(settings, result.resultCode, result.data)
        } else {
            Toast.makeText(this, "Izin capture dibatalkan.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences("la2ng_prefs", Context.MODE_PRIVATE)
        val savedThemeName = prefs.getString("theme_mode", AppThemeMode.MIDNIGHT_CYAN.name)
        val initialTheme = AppThemeMode.entries.firstOrNull { it.name == savedThemeName }
            ?: AppThemeMode.MIDNIGHT_CYAN

        setContent {
            var currentTheme by remember { mutableStateOf(initialTheme) }
            SuaraLiveTheme(themeMode = currentTheme) {
                val isOverlayActive by TranslationForegroundService.isOverlayActive.collectAsState()
                val isTranslating by TranslationForegroundService.isTranslating.collectAsState()
                val statusText by TranslationForegroundService.statusText.collectAsState()
                val transcripts by TranslationForegroundService.transcripts.collectAsState()

                MainScreen(
                    isOverlayActive = isOverlayActive,
                    isTranslating = isTranslating,
                    statusText = statusText,
                    transcripts = transcripts,
                    currentTheme = currentTheme,
                    onThemeChange = { currentTheme = it },
                    onShowOverlayClick = { settings -> handleLaunchOverlay(settings) },
                    onCloseOverlayClick = { closeOverlayService() },
                    onClearTranscripts = { TranslationForegroundService.clearTranscripts() }
                )
            }
        }
    }

    private fun handleLaunchOverlay(settings: TranslationSettings) {
        when (settings.aiProvider) {
            AiProvider.GEMINI -> if (settings.apiKey.isBlank()) {
                Toast.makeText(this, "Masukkan Gemini API Key dulu.", Toast.LENGTH_SHORT).show()
                return
            }
            AiProvider.OPENAI -> if (settings.openAiApiKey.isBlank()) {
                Toast.makeText(this, "Masukkan ChatGPT (OpenAI) API Key dulu.", Toast.LENGTH_SHORT).show()
                return
            }
            AiProvider.CLAUDE -> if (settings.claudeApiKey.isBlank() || settings.openAiApiKey.isBlank()) {
                Toast.makeText(
                    this,
                    "Mode Live Claude butuh Claude API Key + OpenAI Key (untuk Whisper STT), atau pilih Gemini / ChatGPT.",
                    Toast.LENGTH_LONG
                ).show()
                return
            }
        }
        pendingSettings = settings

        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Aktifkan izin 'Tampilkan di atas aplikasi lain'.", Toast.LENGTH_LONG).show()
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )
            return
        }

        val perms = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            perms += Manifest.permission.RECORD_AUDIO
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            perms += Manifest.permission.POST_NOTIFICATIONS
        }

        if (perms.isNotEmpty()) {
            audioPermissionLauncher.launch(perms.toTypedArray())
        } else {
            proceedAfterRuntimePermissions(settings)
        }
    }

    private fun proceedAfterRuntimePermissions(settings: TranslationSettings) {
        if (settings.audioSourceMode == AudioSourceMode.INTERNAL_AUDIO) {
            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            mediaProjectionLauncher.launch(mpManager.createScreenCaptureIntent())
        } else {
            launchOverlayService(settings, Activity.RESULT_CANCELED, null)
        }
    }

    private fun launchOverlayService(settings: TranslationSettings, resultCode: Int, resultData: Intent?) {
        val intent = Intent(this, TranslationForegroundService::class.java).apply {
            action = TranslationForegroundService.ACTION_SHOW_OVERLAY
            putExtra(TranslationForegroundService.EXTRA_SETTINGS, settings)
            putExtra(TranslationForegroundService.EXTRA_RESULT_CODE, resultCode)
            if (resultData != null) putExtra(TranslationForegroundService.EXTRA_RESULT_DATA, resultData)
        }
        ContextCompat.startForegroundService(this, intent)
    }

    private fun closeOverlayService() {
        val intent = Intent(this, TranslationForegroundService::class.java).apply {
            action = TranslationForegroundService.ACTION_CLOSE_ALL
        }
        startService(intent)
    }
}
