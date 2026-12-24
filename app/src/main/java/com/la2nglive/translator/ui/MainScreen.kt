package com.la2nglive.translator.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.la2nglive.translator.R
import com.la2nglive.translator.data.TranscriptHistoryStore
import com.la2nglive.translator.data.TranscriptSession
import com.la2nglive.translator.model.AiProvider
import com.la2nglive.translator.model.AppThemeMode
import com.la2nglive.translator.model.AudioSourceMode
import com.la2nglive.translator.model.SubtitleFontFamily
import com.la2nglive.translator.model.SupportedOptions
import com.la2nglive.translator.model.TranscriptItem
import com.la2nglive.translator.audio.VoiceProfile
import com.la2nglive.translator.audio.VoiceProfileManager
import com.la2nglive.translator.model.TranslationSettings
import com.la2nglive.translator.model.UiLanguage
import com.la2nglive.translator.model.stringsFor
import com.la2nglive.translator.network.GeminiMediaClient
import com.la2nglive.translator.network.MultiAiMediaClient
import com.la2nglive.translator.network.ImageTranslationResult
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    isOverlayActive: Boolean,
    isTranslating: Boolean,
    statusText: String,
    transcripts: List<TranscriptItem>,
    currentTheme: AppThemeMode,
    onThemeChange: (AppThemeMode) -> Unit,
    onShowOverlayClick: (TranslationSettings) -> Unit,
    onCloseOverlayClick: () -> Unit,
    onClearTranscripts: () -> Unit
) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("la2ng_prefs", Context.MODE_PRIVATE) }
    val p = LocalLa2ngPalette.current
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val historyStore = remember { TranscriptHistoryStore(ctx) }
    var showHistoryDialog by remember { mutableStateOf(false) }
    var historySessions by remember { mutableStateOf<List<TranscriptSession>>(emptyList()) }
    var selectedSession by remember { mutableStateOf<TranscriptSession?>(null) }

    var rememberKey by remember { mutableStateOf(prefs.getBoolean("remember_key", true)) }
    var showApiKeyField by remember { mutableStateOf(prefs.getBoolean("show_api_key_field", true)) }
    val savedProviderName = prefs.getString("ai_provider", AiProvider.GEMINI.name)
    var aiProvider by remember {
        mutableStateOf(AiProvider.entries.firstOrNull { it.name == savedProviderName } ?: AiProvider.GEMINI)
    }
    var apiKey by remember { mutableStateOf(if (rememberKey) prefs.getString("api_key", "") ?: "" else "") }
    var openAiApiKey by remember { mutableStateOf(if (rememberKey) prefs.getString("openai_api_key", "") ?: "" else "") }
    var claudeApiKey by remember { mutableStateOf(if (rememberKey) prefs.getString("claude_api_key", "") ?: "" else "") }
    var targetLang by remember { mutableStateOf(prefs.getString("target_lang", "id") ?: "id") }
    var sourceMode by remember { mutableStateOf(AudioSourceMode.INTERNAL_AUDIO) }
    var showOriginal by remember { mutableStateOf(prefs.getBoolean("show_original", true)) }
    var echoTarget by remember { mutableStateOf(prefs.getBoolean("echo_target", false)) }
    var enArOnly by remember { mutableStateOf(prefs.getBoolean("en_ar_only", false)) }
    var notificationsEnabled by remember { mutableStateOf(prefs.getBoolean("notif_enabled", true)) }
    var overlayOpacity by remember { mutableStateOf(prefs.getFloat("opacity", 0.86f)) }
    var overlayFontSize by remember { mutableStateOf(prefs.getFloat("font_size", 15f)) }
    val savedFontName = prefs.getString("font_family", SubtitleFontFamily.SANS.name)
    var overlayFontFamily by remember {
        mutableStateOf(SubtitleFontFamily.entries.firstOrNull { it.name == savedFontName } ?: SubtitleFontFamily.SANS)
    }
    var fontExpanded by remember { mutableStateOf(false) }
    var langExpanded by remember { mutableStateOf(false) }
    var showGuideDialog by remember { mutableStateOf(false) }
    val savedUiLangCode = prefs.getString("ui_lang", UiLanguage.ID.code)
    var uiLanguage by remember {
        mutableStateOf(UiLanguage.entries.firstOrNull { it.code == savedUiLangCode } ?: UiLanguage.ID)
    }
    val tr = remember(uiLanguage) { stringsFor(uiLanguage) }
    var showImageDialog by remember { mutableStateOf(false) }
    var showVoiceTtsDialog by remember { mutableStateOf(false) }
    var showResetDialog by remember { mutableStateOf(false) }

    if (showHistoryDialog) {
        val viewing = selectedSession
        AlertDialog(
            onDismissRequest = { showHistoryDialog = false },
            containerColor = p.surface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (viewing != null) {
                        IconButton(onClick = { selectedSession = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "Kembali", tint = p.textPrimary, modifier = Modifier.size(18.dp))
                        }
                    } else {
                        Icon(Icons.Default.History, contentDescription = null, tint = p.accentAlt)
                    }
                    Text(
                        if (viewing != null) "${viewing.title} (${viewing.targetLangCode})" else tr.historyTitle,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = p.textPrimary
                    )
                }
            },
            text = {
                if (viewing != null) {
                    Column(
                        modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (viewing.items.isEmpty()) {
                            Text(tr.historyEmptySession, fontSize = 12.sp, color = p.textMuted)
                        } else {
                            viewing.items.forEach { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(p.surfaceHigh)
                                        .padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(item.timestamp, fontSize = 9.5.sp, color = p.accentAlt, fontWeight = FontWeight.Bold)
                                    Text("${tr.originalPrefix} ${item.originalText}", fontSize = 11.5.sp, color = p.textMuted)
                                    Text(item.translatedText, fontSize = 13.sp, color = p.textPrimary, fontWeight = FontWeight.Medium)
                                }
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (historySessions.isEmpty()) {
                            Text(tr.historyEmptyAll, fontSize = 12.sp, color = p.textMuted)
                        } else {
                            historySessions.forEach { s ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(p.surfaceHigh)
                                        .clickable { selectedSession = s }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(s.title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary)
                                        Text("Target: ${s.targetLangCode} • ${s.items.size} ${tr.linesUnit}", fontSize = 10.5.sp, color = p.textMuted)
                                    }
                                    IconButton(onClick = {
                                        historyStore.deleteSession(s.id)
                                        historySessions = historyStore.loadSessions()
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = Color(0xFFFCA5A5), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (viewing != null && viewing.items.isNotEmpty()) {
                    TextButton(onClick = {
                        val fullText = viewing.items.joinToString("\n\n") {
                            "[${it.timestamp}]\nAsli: ${it.originalText}\nTerjemahan: ${it.translatedText}"
                        }
                        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("LA2NG Transcript", fullText))
                        Toast.makeText(ctx, tr.copiedToast, Toast.LENGTH_SHORT).show()
                    }) { Text(tr.copyAll, color = p.accent, fontWeight = FontWeight.Bold) }
                } else {
                    TextButton(onClick = { showHistoryDialog = false }) {
                        Text(tr.close, color = p.accent, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                if (viewing == null && historySessions.isNotEmpty()) {
                    TextButton(onClick = {
                        historyStore.clearAll()
                        historySessions = emptyList()
                    }) { Text(tr.deleteAll, color = Color(0xFFFCA5A5)) }
                } else if (viewing != null) {
                    TextButton(onClick = { showHistoryDialog = false }) {
                        Text(tr.close, color = p.textMuted)
                    }
                }
            }
        )
    }

    if (showGuideDialog) {
        HowToUseDialog(tr = tr, onDismiss = { showGuideDialog = false })
    }

    if (showImageDialog) {
        val targetLabel = SupportedOptions.languages.firstOrNull { it.code == targetLang }?.label ?: targetLang
        ImageTranslateDialog(
            aiProvider = aiProvider,
            geminiKey = apiKey,
            openAiKey = openAiApiKey,
            claudeKey = claudeApiKey,
            targetLangLabel = targetLabel,
            tr = tr,
            onDismiss = { showImageDialog = false }
        )
    }

    if (showVoiceTtsDialog) {
        VoiceTtsDialog(
            aiProvider = aiProvider,
            geminiKey = apiKey,
            openAiKey = openAiApiKey,
            tr = tr,
            onDismiss = { showVoiceTtsDialog = false }
        )
    }

    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            containerColor = p.surface,
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.RestartAlt, contentDescription = null, tint = Color(0xFFFCA5A5))
                    Text(tr.resetConfirmTitle, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 17.sp)
                }
            },
            text = {
                Text(tr.resetConfirmBody, fontSize = 13.sp, color = p.textMuted, lineHeight = 18.sp)
            },
            confirmButton = {
                TextButton(onClick = {
                    val savedGemini = if (rememberKey) apiKey else ""
                    val savedOpenAi = if (rememberKey) openAiApiKey else ""
                    val savedClaude = if (rememberKey) claudeApiKey else ""
                    prefs.edit().clear().apply()
                    if (rememberKey) {
                        prefs.edit()
                            .putBoolean("remember_key", true)
                            .putString("api_key", savedGemini)
                            .putString("openai_api_key", savedOpenAi)
                            .putString("claude_api_key", savedClaude)
                            .apply()
                    }
                    aiProvider = AiProvider.GEMINI
                    uiLanguage = UiLanguage.ID
                    onThemeChange(AppThemeMode.MIDNIGHT_CYAN)
                    targetLang = "id"
                    sourceMode = AudioSourceMode.INTERNAL_AUDIO
                    showOriginal = true
                    echoTarget = false
                    enArOnly = false
                    notificationsEnabled = true
                    showApiKeyField = true
                    overlayOpacity = 0.86f
                    overlayFontSize = 15f
                    overlayFontFamily = SubtitleFontFamily.SANS
                    showResetDialog = false
                    scope.launch { drawerState.close() }
                    Toast.makeText(ctx, tr.resetDoneToast, Toast.LENGTH_SHORT).show()
                }) {
                    Text(tr.resetConfirmBtn, color = Color(0xFFFCA5A5), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) {
                    Text(tr.cancelBtn, color = p.textMuted)
                }
            }
        )
    }

    // Right-side Drawer (menu baris 3 di pojok kanan)
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            drawerContent = {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    ModalDrawerSheet(
                        drawerContainerColor = p.surface,
                        modifier = Modifier.width(300.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxHeight()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .verticalScroll(rememberScrollState())
                                .padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Image(
                                    painter = painterResource(id = R.drawable.la2ng_logo),
                                    contentDescription = "LA2NG Logo",
                                    modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tr.settingsTitle, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                                    Text("LA2NG Live v17.0", fontSize = 11.sp, color = p.textMuted)
                                }
                                IconButton(onClick = { scope.launch { drawerState.close() } }) {
                                    Icon(Icons.Default.Close, contentDescription = "Tutup", tint = p.textMuted)
                                }
                            }

                            HorizontalDivider(color = p.border)

                            // Bahasa Antarmuka
                            SectionLabel(Icons.Default.Language, tr.uiLangSection)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                UiLanguage.entries.forEach { lang ->
                                    val selected = uiLanguage == lang
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) p.accent.copy(alpha = 0.2f) else p.surfaceHigh)
                                            .border(1.dp, if (selected) p.accent else p.border, RoundedCornerShape(10.dp))
                                            .clickable {
                                                uiLanguage = lang
                                                prefs.edit().putString("ui_lang", lang.code).apply()
                                            }
                                            .padding(vertical = 9.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = lang.shortLabel,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (selected) p.accent else p.textPrimary
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = p.border)

                            // Tema Aplikasi
                            SectionLabel(Icons.Default.Palette, tr.themeSection)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                AppThemeMode.entries.forEach { mode ->
                                    val selected = currentTheme == mode
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(if (selected) p.accent.copy(alpha = 0.16f) else p.surfaceHigh)
                                            .border(1.dp, if (selected) p.accent else p.border, RoundedCornerShape(12.dp))
                                            .clickable {
                                                onThemeChange(mode)
                                                prefs.edit().putString("theme_mode", mode.name).apply()
                                            }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            mode.label,
                                            fontSize = 13.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = if (selected) p.accent else p.textPrimary
                                        )
                                        RadioButton(
                                            selected = selected,
                                            onClick = null
                                        )
                                    }
                                }
                            }

                            HorizontalDivider(color = p.border)

                            // Notifikasi & Preferensi
                            SectionLabel(Icons.Default.Notifications, tr.notifSection)
                            SettingSwitchRow(
                                icon = Icons.Default.Notifications,
                                title = tr.notifStatusTitle,
                                subtitle = tr.notifStatusSub,
                                checked = notificationsEnabled,
                                onCheckedChange = {
                                    notificationsEnabled = it
                                    prefs.edit().putBoolean("notif_enabled", it).apply()
                                }
                            )
                            SettingSwitchRow(
                                icon = Icons.Default.Key,
                                title = tr.saveApiKeyTitle,
                                subtitle = tr.saveApiKeySub,
                                checked = rememberKey,
                                onCheckedChange = {
                                    rememberKey = it
                                    prefs.edit().putBoolean("remember_key", it).apply()
                                    if (!it) prefs.edit().remove("api_key").remove("openai_api_key").remove("claude_api_key").apply()
                                    else prefs.edit().putString("api_key", apiKey).putString("openai_api_key", openAiApiKey).putString("claude_api_key", claudeApiKey).apply()
                                }
                            )
                            SettingSwitchRow(
                                icon = if (showApiKeyField) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                title = tr.showApiKeyFieldTitle,
                                subtitle = tr.showApiKeyFieldSub,
                                checked = showApiKeyField,
                                onCheckedChange = {
                                    showApiKeyField = it
                                    prefs.edit().putBoolean("show_api_key_field", it).apply()
                                }
                            )

                            HorizontalDivider(color = p.border)

                            // Reset Pengaturan
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.surfaceHigh)
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
                                    .clickable { showResetDialog = true }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.RestartAlt, contentDescription = null, tint = Color(0xFFFCA5A5), modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tr.resetSettingsTitle, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFCA5A5))
                                    Text(tr.resetSettingsSub, fontSize = 10.5.sp, color = p.textMuted, lineHeight = 13.sp)
                                }
                            }

                            // Donasi / Dukung Pengembang (tanpa menampilkan URL mentah)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.accent.copy(alpha = 0.14f))
                                    .border(1.dp, p.accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .clickable {
                                        runCatching {
                                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://saweria.co/la2ng"))
                                            ctx.startActivity(intent)
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = p.accentAlt, modifier = Modifier.size(20.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tr.donateTitle, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                                    Text(tr.donateSub, fontSize = 10.5.sp, color = p.textMuted, lineHeight = 13.sp)
                                }
                            }


                        }
                    }
                }
            }
        ) {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(colors = listOf(p.bgTop, p.bgBottom, p.bgBottom))
                        )
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Branded Top Bar (Logo left with weight(1f), Status + History + 3-bar Menu RIGHT)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.la2ng_logo),
                                contentDescription = "LA2NG Live Logo",
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "LA2NG Live",
                                    fontSize = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.textPrimary,
                                    letterSpacing = (-0.4).sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Low Latency Subtitle",
                                    fontSize = 10.5.sp,
                                    color = p.textMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(p.surfaceHigh)
                                    .border(1.dp, p.border, RoundedCornerShape(999.dp))
                                    .padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(
                                                when {
                                                    isTranslating -> p.liveGreen
                                                    isOverlayActive -> p.accent
                                                    else -> p.textMuted
                                                }
                                            )
                                    )
                                    Text(
                                        text = when {
                                            isTranslating -> "Live"
                                            isOverlayActive -> "Standby"
                                            else -> "Off"
                                        },
                                        fontSize = 10.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = p.textPrimary
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.surfaceHigh)
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
                                    .clickable {
                                        historySessions = historyStore.loadSessions()
                                        selectedSession = null
                                        showHistoryDialog = true
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = "Riwayat Transkrip",
                                    tint = p.accentAlt,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.surfaceHigh)
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
                                    .clickable { scope.launch { drawerState.open() } },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Menu,
                                    contentDescription = "Menu Pengaturan",
                                    tint = p.accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    // Feature Chips
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FeatureChip(Icons.Default.Bolt, tr.chipDelay)
                        FeatureChip(Icons.Default.GraphicEq, tr.chipInternal)
                        FeatureChip(Icons.Default.Subtitles, tr.chipFloating)
                        FeatureChip(Icons.Default.Translate, tr.chipLangs)
                    }

                    // Interactive Hint Banner
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(p.surfaceHigh)
                            .border(1.dp, p.accent.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
                            .clickable { showGuideDialog = true }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lightbulb,
                            contentDescription = null,
                            tint = p.accentAlt,
                            modifier = Modifier.size(18.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tr.hintTitle,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.accentAlt
                            )
                            Text(
                                text = tr.hintBody,
                                fontSize = 11.sp,
                                color = p.textMuted,
                                lineHeight = 14.sp
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.HelpOutline,
                            contentDescription = null,
                            tint = p.accent,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    // Primary CTA Button
                    Button(
                        onClick = {
                            if (isOverlayActive) {
                                onCloseOverlayClick()
                            } else {
                                if (rememberKey) prefs.edit().putString("api_key", apiKey).apply()
                                onShowOverlayClick(
                                    TranslationSettings(
                                        aiProvider = aiProvider,
                                        apiKey = apiKey,
                                        openAiApiKey = openAiApiKey,
                                        claudeApiKey = claudeApiKey,
                                        targetLanguageCode = targetLang,
                                        echoTargetLanguage = echoTarget,
                                        englishArabicOnly = enArOnly,
                                        audioSourceMode = sourceMode,
                                        showOriginalText = showOriginal,
                                        overlayOpacity = overlayOpacity,
                                        overlayFontSizeSp = overlayFontSize,
                                        overlayFontFamily = overlayFontFamily,
                                        notificationsEnabled = notificationsEnabled,
                                        themeMode = currentTheme
                                    )
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isOverlayActive) Color(0xFF7F1D1D) else p.accent,
                            contentColor = if (isOverlayActive) Color.White else p.onAccent
                        )
                    ) {
                        Icon(
                            imageVector = if (isOverlayActive) Icons.Default.Close else Icons.Default.Layers,
                            contentDescription = null,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (isOverlayActive) tr.closeOverlay else tr.showOverlay,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    }

                    // Quick Action Row: Image Translate & Voice / TTS
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showImageDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = p.surface,
                                contentColor = p.textPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.accent)
                            Spacer(Modifier.width(6.dp))
                            Text(tr.imgTranslateBtn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { showVoiceTtsDialog = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(14.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = p.surface,
                                contentColor = p.textPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(18.dp), tint = p.accent)
                            Spacer(Modifier.width(6.dp))
                            Text(tr.voiceTtsBtn, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }

                    if (statusText.isNotBlank() && statusText != "Siap") {
                        Text(
                            text = statusText,
                            fontSize = 12.sp,
                            color = p.accent,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    // Modern Settings Card
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(20.dp))
                            .background(p.surface)
                            .border(1.dp, p.border, RoundedCornerShape(20.dp))
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SectionLabel(Icons.Default.Key, tr.connSection)

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AiProvider.entries.forEach { prov ->
                                val selected = aiProvider == prov
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (selected) p.accent.copy(alpha = 0.2f) else p.surfaceHigh)
                                        .border(1.dp, if (selected) p.accent else p.border, RoundedCornerShape(10.dp))
                                        .clickable {
                                            aiProvider = prov
                                            prefs.edit().putString("ai_provider", prov.name).apply()
                                        }
                                        .padding(vertical = 8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = prov.shortLabel,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) p.accent else p.textPrimary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        if (showApiKeyField) {
                            OutlinedTextField(
                                value = apiKey,
                                onValueChange = {
                                    apiKey = it
                                    if (rememberKey) prefs.edit().putString("api_key", it).apply()
                                },
                                label = { Text("Gemini API Key" + if (aiProvider == AiProvider.GEMINI) " • Aktif" else "", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = if (aiProvider == AiProvider.GEMINI) p.accent else p.textMuted, modifier = Modifier.size(18.dp)) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = openAiApiKey,
                                onValueChange = {
                                    openAiApiKey = it
                                    if (rememberKey) prefs.edit().putString("openai_api_key", it).apply()
                                },
                                label = { Text("ChatGPT (OpenAI) API Key" + if (aiProvider == AiProvider.OPENAI) " • Aktif" else "", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = if (aiProvider == AiProvider.OPENAI) p.accent else p.textMuted, modifier = Modifier.size(18.dp)) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = claudeApiKey,
                                onValueChange = {
                                    claudeApiKey = it
                                    if (rememberKey) prefs.edit().putString("claude_api_key", it).apply()
                                },
                                label = { Text("Claude (Anthropic) API Key" + if (aiProvider == AiProvider.CLAUDE) " • Aktif" else "", fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = if (aiProvider == AiProvider.CLAUDE) p.accent else p.textMuted, modifier = Modifier.size(18.dp)) },
                                visualTransformation = PasswordVisualTransformation(),
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AudioSourceMode.entries.forEach { mode ->
                                val icon = if (mode == AudioSourceMode.INTERNAL_AUDIO) Icons.Default.GraphicEq else Icons.Default.Mic
                                FilterChip(
                                    selected = sourceMode == mode,
                                    onClick = { sourceMode = mode },
                                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    label = { Text(if (mode == AudioSourceMode.INTERNAL_AUDIO) tr.audioInternal else tr.audioMic, fontSize = 12.sp) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        ExposedDropdownMenuBox(
                            expanded = langExpanded,
                            onExpandedChange = { langExpanded = !langExpanded }
                        ) {
                            OutlinedTextField(
                                value = SupportedOptions.languages.firstOrNull { it.code == targetLang }?.label ?: targetLang,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(tr.targetLangLabel, fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.Translate, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = langExpanded) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = langExpanded, onDismissRequest = { langExpanded = false }) {
                                SupportedOptions.languages.forEach { lang ->
                                    DropdownMenuItem(
                                        text = { Text(lang.label) },
                                        onClick = {
                                            targetLang = lang.code
                                            prefs.edit().putString("target_lang", lang.code).apply()
                                            langExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        SettingSwitchRow(
                            icon = Icons.Default.Bolt,
                            title = tr.enArOnlyTitle,
                            subtitle = tr.enArOnlySub,
                            checked = enArOnly,
                            onCheckedChange = {
                                enArOnly = it
                                prefs.edit().putBoolean("en_ar_only", it).apply()
                            }
                        )

                        HorizontalDivider(color = p.border, thickness = 0.8.dp)
                        SectionLabel(Icons.Default.Subtitles, tr.subtitleSection)

                        SettingSwitchRow(
                            icon = Icons.Default.Subtitles,
                            title = tr.showOriginalTitle,
                            subtitle = tr.showOriginalSub,
                            checked = showOriginal,
                            onCheckedChange = {
                                showOriginal = it
                                prefs.edit().putBoolean("show_original", it).apply()
                            }
                        )

                        SettingSwitchRow(
                            icon = Icons.Default.Repeat,
                            title = tr.echoTargetTitle,
                            subtitle = tr.echoTargetSub,
                            checked = echoTarget,
                            onCheckedChange = {
                                echoTarget = it
                                prefs.edit().putBoolean("echo_target", it).apply()
                            }
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.Opacity, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(15.dp))
                                    Text(tr.opacityLabel, color = p.textMuted, fontSize = 12.sp)
                                }
                                Text("${(overlayOpacity * 100).toInt()}%", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Slider(
                                value = overlayOpacity,
                                onValueChange = {
                                    overlayOpacity = it
                                    prefs.edit().putFloat("opacity", it).apply()
                                },
                                valueRange = 0.4f..1f
                            )
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(Icons.Default.FormatSize, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(15.dp))
                                    Text(tr.fontSizeLabel, color = p.textMuted, fontSize = 12.sp)
                                }
                                Text("${overlayFontSize.toInt()} sp", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Slider(
                                value = overlayFontSize,
                                onValueChange = {
                                    overlayFontSize = it
                                    prefs.edit().putFloat("font_size", it).apply()
                                },
                                valueRange = 12f..22f
                            )
                        }

                        ExposedDropdownMenuBox(
                            expanded = fontExpanded,
                            onExpandedChange = { fontExpanded = !fontExpanded }
                        ) {
                            OutlinedTextField(
                                value = overlayFontFamily.label,
                                onValueChange = {},
                                readOnly = true,
                                label = { Text(tr.fontFamilyLabel, fontSize = 12.sp) },
                                leadingIcon = { Icon(Icons.Default.FormatSize, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp)) },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = fontExpanded) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = fontExpanded, onDismissRequest = { fontExpanded = false }) {
                                SubtitleFontFamily.entries.forEach { family ->
                                    DropdownMenuItem(
                                        text = { Text(family.label) },
                                        onClick = {
                                            overlayFontFamily = family
                                            prefs.edit().putString("font_family", family.name).apply()
                                            fontExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // Transcript History
                    if (transcripts.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Default.History, contentDescription = null, tint = p.accent, modifier = Modifier.size(17.dp))
                                Text(tr.miniHistoryTitle, fontWeight = FontWeight.SemiBold, color = p.textPrimary, fontSize = 14.sp)
                            }
                            TextButton(onClick = onClearTranscripts) { Text(tr.clearBtn, fontSize = 12.sp, color = p.accent) }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 260.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(transcripts.reversed()) { item ->
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(p.surface)
                                        .border(1.dp, p.border, RoundedCornerShape(14.dp))
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(item.timestamp, fontSize = 10.sp, color = p.accentAlt)
                                    if (item.originalText != "—") {
                                        Text(item.originalText, fontSize = 12.sp, color = p.textMuted)
                                    }
                                    Text(item.translatedText, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = p.textPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FeatureChip(icon: ImageVector, label: String) {
    val p = LocalLa2ngPalette.current
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(p.surface)
            .border(1.dp, p.border, RoundedCornerShape(999.dp))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(13.dp))
        Text(label, fontSize = 11.sp, color = p.textPrimary, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun SectionLabel(icon: ImageVector, text: String) {
    val p = LocalLa2ngPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(15.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = p.accentAlt)
    }
}

@Composable
private fun SettingSwitchRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val p = LocalLa2ngPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f).padding(end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = null, tint = p.textMuted, modifier = Modifier.size(18.dp))
            Column {
                Text(title, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Text(subtitle, color = p.textMuted, fontSize = 10.5.sp, lineHeight = 13.sp)
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun HowToUseDialog(tr: com.la2nglive.translator.model.UiStrings, onDismiss: () -> Unit) {
    val p = LocalLa2ngPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        titleContentColor = p.textPrimary,
        textContentColor = p.textMuted,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = p.accentAlt)
                Text(tr.guideTitle, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GuideStep(Icons.Default.Key, tr.guideStep1Title, tr.guideStep1Desc)
                GuideStep(Icons.Default.Layers, tr.guideStep2Title, tr.guideStep2Desc)
                GuideStep(Icons.Default.GraphicEq, tr.guideStep3Title, tr.guideStep3Desc)
                GuideStep(Icons.Default.Menu, tr.guideStep4Title, tr.guideStep4Desc)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(tr.guideConfirm, color = p.accent, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun GuideStep(icon: ImageVector, title: String, desc: String) {
    val p = LocalLa2ngPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(p.surfaceHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = p.accent, modifier = Modifier.size(15.dp))
        }
        Column {
            Text(title, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary)
            Text(desc, fontSize = 11.5.sp, color = p.textMuted, lineHeight = 15.sp)
        }
    }
}


@Composable
private fun ImageTranslateDialog(
    aiProvider: AiProvider,
    geminiKey: String,
    openAiKey: String,
    claudeKey: String,
    targetLangLabel: String,
    tr: com.la2nglive.translator.model.UiStrings,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val p = LocalLa2ngPalette.current
    val scope = rememberCoroutineScope()
    var pickedUri by remember { mutableStateOf<Uri?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<ImageTranslationResult?>(null) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            pickedUri = uri
            errorMsg = null
            result = null
            isLoading = true
            scope.launch {
                val res = MultiAiMediaClient.translateImage(ctx, aiProvider, geminiKey.trim(), openAiKey.trim(), claudeKey.trim(), uri, targetLangLabel)
                isLoading = false
                res.onSuccess { result = it }
                    .onFailure { errorMsg = it.message ?: tr.imgErrMsg }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Image, contentDescription = null, tint = p.accent)
                Text(tr.imgTranslateBtn, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${tr.imgDescPrefix} $targetLangLabel.",
                    fontSize = 12.sp,
                    color = p.textMuted
                )
                Button(
                    onClick = { imagePicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isLoading,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (pickedUri == null) tr.imgPick else tr.imgChange, fontWeight = FontWeight.Bold)
                }

                if (isLoading) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(vertical = 8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = p.accent)
                        Text(tr.imgLoading, fontSize = 12.sp, color = p.accent)
                    }
                }

                errorMsg?.let { err ->
                    Text(err, fontSize = 12.sp, color = Color(0xFFFCA5A5))
                }

                result?.let { r ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.surfaceHigh)
                            .border(1.dp, p.border, RoundedCornerShape(12.dp))
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(tr.imgOriginalHdr, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = p.textMuted)
                        Text(r.originalText, fontSize = 12.sp, color = p.textMuted)
                        HorizontalDivider(color = p.border)
                        Text(tr.imgTranslatedHdr, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = p.accent)
                        Text(r.translatedText, fontSize = 13.sp, color = p.textPrimary, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            if (result != null) {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("LA2NG Image Translation", result!!.translatedText))
                    Toast.makeText(ctx, tr.imgCopied, Toast.LENGTH_SHORT).show()
                }) {
                    Text(tr.copyAll, color = p.accent, fontWeight = FontWeight.Bold)
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text(tr.close, color = p.accent, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            if (result != null) {
                TextButton(onClick = onDismiss) {
                    Text(tr.close, color = p.textMuted)
                }
            }
        }
    )
}

@Composable
private fun VoiceTtsDialog(
    aiProvider: AiProvider,
    geminiKey: String,
    openAiKey: String,
    tr: com.la2nglive.translator.model.UiStrings,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val p = LocalLa2ngPalette.current
    val scope = rememberCoroutineScope()
    val voiceManager = remember { VoiceProfileManager(ctx) }

    DisposableEffect(Unit) {
        onDispose { voiceManager.release() }
    }

    var profiles by remember { mutableStateOf(voiceManager.loadProfiles()) }
    var selectedProfile by remember { mutableStateOf<VoiceProfile?>(profiles.firstOrNull()) }
    var profileName by remember { mutableStateOf("") }
    val availableVoices = if (aiProvider == AiProvider.OPENAI) MultiAiMediaClient.openAiVoices else GeminiMediaClient.geminiVoices
    var selectedVoice by remember(aiProvider) { mutableStateOf(availableVoices.first()) }
    var isRecording by remember { mutableStateOf(false) }
    var ttsText by remember { mutableStateOf("") }
    var isGenerating by remember { mutableStateOf(false) }
    var lastWavFile by remember { mutableStateOf<File?>(null) }
    var isPlayingTts by remember { mutableStateOf(false) }
    var isWavSaved by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val micPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceManager.startRecording()
                .onSuccess {
                    isRecording = true
                    statusMsg = tr.ttsRecordingMsg
                    errorMsg = null
                }
                .onFailure { errorMsg = it.message }
        } else {
            errorMsg = tr.ttsMicPermError
        }
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            voiceManager.importFromUri(uri, profileName.ifBlank { "Suara Impor" }, selectedVoice, "warm and natural")
                .onSuccess {
                    profiles = voiceManager.loadProfiles()
                    selectedProfile = it
                    profileName = ""
                    statusMsg = "Profil suara '${it.name}' disimpan."
                    errorMsg = null
                }
                .onFailure { errorMsg = it.message }
        }
    }

    AlertDialog(
        onDismissRequest = {
            voiceManager.release()
            onDismiss()
        },
        containerColor = p.surface,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = p.accent)
                Text(tr.voiceTtsBtn, fontWeight = FontWeight.Bold, color = p.textPrimary, fontSize = 17.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = tr.ttsNote,
                    fontSize = 11.sp,
                    color = p.textMuted
                )

                OutlinedTextField(
                    value = profileName,
                    onValueChange = { profileName = it },
                    label = { Text(tr.ttsProfileName, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Text(tr.ttsVoiceLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.textMuted)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    availableVoices.forEach { v ->
                        val active = selectedVoice == v
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) p.accent.copy(alpha = 0.2f) else p.surfaceHigh)
                                .border(1.dp, if (active) p.accent else p.border, RoundedCornerShape(8.dp))
                                .clickable { selectedVoice = v }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(v, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (active) p.accent else p.textPrimary)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            if (isRecording) {
                                voiceManager.stopRecordingAndSave(profileName.ifBlank { "Suara Saya" }, selectedVoice, "warm and natural")
                                    .onSuccess {
                                        profiles = voiceManager.loadProfiles()
                                        selectedProfile = it
                                        profileName = ""
                                        statusMsg = "Rekaman disimpan sebagai '${it.name}'."
                                        errorMsg = null
                                    }
                                    .onFailure { errorMsg = it.message }
                                isRecording = false
                            } else {
                                val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                if (granted) {
                                    voiceManager.startRecording()
                                        .onSuccess {
                                            isRecording = true
                                            statusMsg = tr.ttsRecordingMsg
                                            errorMsg = null
                                        }
                                        .onFailure { errorMsg = it.message }
                                } else {
                                    micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isRecording) Color(0xFFDC2626) else p.accent,
                            contentColor = if (isRecording) Color.White else p.onAccent
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            if (isRecording) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(if (isRecording) tr.ttsStop else tr.ttsRecord, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }

                    OutlinedButton(
                        onClick = { audioPicker.launch("audio/*") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        border = androidx.compose.foundation.BorderStroke(1.dp, p.border),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
                    ) {
                        Text(tr.ttsImport, fontSize = 12.sp, color = p.textPrimary)
                    }
                }

                if (profiles.isNotEmpty()) {
                    Text(tr.ttsSavedProfiles, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = p.textMuted)
                    profiles.forEach { prof ->
                        val active = selectedProfile?.id == prof.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) p.accent.copy(alpha = 0.14f) else p.surfaceHigh)
                                .border(1.dp, if (active) p.accent else p.border, RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedProfile = prof
                                    selectedVoice = prof.mappedGeminiVoice
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(prof.name, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = p.textPrimary)
                                Text("Voice: ${prof.mappedGeminiVoice}", fontSize = 10.sp, color = p.textMuted)
                            }
                            IconButton(
                                onClick = { voiceManager.playFile(prof.filePath) },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = "Putar", tint = p.accent, modifier = Modifier.size(18.dp))
                            }
                            IconButton(
                                onClick = {
                                    voiceManager.deleteProfile(prof)
                                    profiles = voiceManager.loadProfiles()
                                    if (selectedProfile?.id == prof.id) selectedProfile = profiles.firstOrNull()
                                },
                                modifier = Modifier.size(30.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Hapus", tint = Color(0xFFFCA5A5), modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }

                HorizontalDivider(color = p.border)

                OutlinedTextField(
                    value = ttsText,
                    onValueChange = { ttsText = it },
                    label = { Text(tr.ttsInputLabel, fontSize = 12.sp) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Button(
                    onClick = {
                        isGenerating = true
                        errorMsg = null
                        statusMsg = tr.ttsGeneratingMsg
                        scope.launch {
                            val res = MultiAiMediaClient.synthesizeTtsWav(
                                context = ctx,
                                provider = aiProvider,
                                geminiKey = geminiKey.trim(),
                                openAiKey = openAiKey.trim(),
                                text = ttsText,
                                voiceName = selectedVoice,
                                styleNote = selectedProfile?.styleHint.orEmpty()
                            )
                            isGenerating = false
                            res.onSuccess { wav ->
                                lastWavFile = wav
                                isWavSaved = false
                                isPlayingTts = false
                                statusMsg = tr.ttsReadyMsg
                            }.onFailure {
                                statusMsg = null
                                errorMsg = it.message ?: tr.ttsGenError
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isGenerating && ttsText.isNotBlank(),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent)
                ) {
                    if (isGenerating) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = p.onAccent)
                        Spacer(Modifier.width(8.dp))
                    }
                    Text(if (isGenerating) tr.ttsProcessing else tr.ttsGenerate, fontWeight = FontWeight.Bold)
                }

                lastWavFile?.let { wav ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isPlayingTts) {
                                    voiceManager.stopPlayback()
                                    isPlayingTts = false
                                } else {
                                    isPlayingTts = true
                                    voiceManager.playFile(wav.absolutePath) {
                                        isPlayingTts = false
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, if (isPlayingTts) Color(0xFFDC2626) else p.accent),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = if (isPlayingTts) Color(0xFFDC2626).copy(alpha = 0.16f) else Color.Transparent
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(
                                if (isPlayingTts) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (isPlayingTts) Color(0xFFFCA5A5) else p.accent
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (isPlayingTts) tr.ttsStopLabel else tr.ttsPlay,
                                fontSize = 12.sp,
                                maxLines = 1,
                                color = if (isPlayingTts) Color(0xFFFCA5A5) else p.accent
                            )
                        }
                        Button(
                            onClick = {
                                GeminiMediaClient.saveWavToMusic(ctx, wav)
                                    .onSuccess { path ->
                                        isWavSaved = true
                                        Toast.makeText(ctx, "${tr.ttsSavedTo} $path", Toast.LENGTH_LONG).show()
                                        statusMsg = "${tr.ttsSavedTo} $path"
                                    }
                                    .onFailure { errorMsg = it.message }
                            },
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isWavSaved) Color(0xFF047857) else Color(0xFF10B981),
                                contentColor = Color.White
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(
                                if (isWavSaved) Icons.Default.Check else Icons.Default.Download,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (isWavSaved) tr.ttsSavedBadge else tr.ttsDownloadWav,
                                fontSize = 11.5.sp,
                                maxLines = 1,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                statusMsg?.let { Text(it, fontSize = 11.sp, color = p.accent) }
                errorMsg?.let { Text(it, fontSize = 11.sp, color = Color(0xFFFCA5A5)) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                voiceManager.release()
                onDismiss()
            }) {
                Text(tr.close, color = p.accent, fontWeight = FontWeight.Bold)
            }
        }
    )
}
