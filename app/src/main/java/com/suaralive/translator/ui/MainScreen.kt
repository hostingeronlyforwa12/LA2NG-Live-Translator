package com.suaralive.translator.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.material.icons.filled.Translate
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.suaralive.translator.R
import com.suaralive.translator.data.TranscriptHistoryStore
import com.suaralive.translator.data.TranscriptSession
import com.suaralive.translator.model.AppThemeMode
import com.suaralive.translator.model.AudioSourceMode
import com.suaralive.translator.model.SubtitleFontFamily
import com.suaralive.translator.model.SupportedOptions
import com.suaralive.translator.model.TranscriptItem
import com.suaralive.translator.model.TranslationSettings
import kotlinx.coroutines.launch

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
    var apiKey by remember { mutableStateOf(if (rememberKey) prefs.getString("api_key", "") ?: "" else "") }
    var targetLang by remember { mutableStateOf(prefs.getString("target_lang", "id") ?: "id") }
    var sourceMode by remember { mutableStateOf(AudioSourceMode.INTERNAL_AUDIO) }
    var showOriginal by remember { mutableStateOf(prefs.getBoolean("show_original", true)) }
    var echoTarget by remember { mutableStateOf(prefs.getBoolean("echo_target", false)) }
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
                        if (viewing != null) "${viewing.title} (${viewing.targetLangCode})" else "Riwayat Transkrip",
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
                            Text("Belum ada transkrip tersimpan di sesi ini.", fontSize = 12.sp, color = p.textMuted)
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
                                    Text("Asli: ${item.originalText}", fontSize = 11.5.sp, color = p.textMuted)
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
                            Text("Belum ada riwayat transkrip. Mulai terjemahkan dari overlay untuk menyimpan otomatis lengkap dengan bahasa aslinya.", fontSize = 12.sp, color = p.textMuted)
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
                                        Text("Target: ${s.targetLangCode} • ${s.items.size} baris", fontSize = 10.5.sp, color = p.textMuted)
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
                        Toast.makeText(ctx, "Transkrip disalin!", Toast.LENGTH_SHORT).show()
                    }) { Text("Salin Semua", color = p.accent, fontWeight = FontWeight.Bold) }
                } else {
                    TextButton(onClick = { showHistoryDialog = false }) {
                        Text("Tutup", color = p.accent, fontWeight = FontWeight.Bold)
                    }
                }
            },
            dismissButton = {
                if (viewing == null && historySessions.isNotEmpty()) {
                    TextButton(onClick = {
                        historyStore.clearAll()
                        historySessions = emptyList()
                    }) { Text("Hapus Semua", color = Color(0xFFFCA5A5)) }
                } else if (viewing != null) {
                    TextButton(onClick = { showHistoryDialog = false }) {
                        Text("Tutup", color = p.textMuted)
                    }
                }
            }
        )
    }

    if (showGuideDialog) {
        HowToUseDialog(onDismiss = { showGuideDialog = false })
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
                                    Text("Pengaturan", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = p.textPrimary)
                                    Text("LA2NG Live v4.0", fontSize = 11.sp, color = p.textMuted)
                                }
                                IconButton(onClick = { scope.launch { drawerState.close() } }) {
                                    Icon(Icons.Default.Close, contentDescription = "Tutup", tint = p.textMuted)
                                }
                            }

                            HorizontalDivider(color = p.border)

                            // Tema Aplikasi
                            SectionLabel(Icons.Default.Palette, "Tema Aplikasi")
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
                            SectionLabel(Icons.Default.Notifications, "Notifikasi & Privasi")
                            SettingSwitchRow(
                                icon = Icons.Default.Notifications,
                                title = "Notifikasi Status",
                                subtitle = "Tampilkan status live di bar notifikasi",
                                checked = notificationsEnabled,
                                onCheckedChange = {
                                    notificationsEnabled = it
                                    prefs.edit().putBoolean("notif_enabled", it).apply()
                                }
                            )
                            SettingSwitchRow(
                                icon = Icons.Default.Key,
                                title = "Simpan API Key",
                                subtitle = "Otomatis terisi saat aplikasi dibuka lagi",
                                checked = rememberKey,
                                onCheckedChange = {
                                    rememberKey = it
                                    prefs.edit().putBoolean("remember_key", it).apply()
                                    if (!it) prefs.edit().remove("api_key").apply()
                                    else prefs.edit().putString("api_key", apiKey).apply()
                                }
                            )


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
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Branded Top Bar (Logo left, Status + Help + 3-bar Menu RIGHT)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(11.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.la2ng_logo),
                                contentDescription = "LA2NG Live Logo",
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
                            )
                            Column {
                                Text(
                                    text = "LA2NG Live",
                                    fontSize = 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = p.textPrimary,
                                    letterSpacing = (-0.4).sp
                                )
                                Text(
                                    text = "Ultra-Low Latency Subtitle",
                                    fontSize = 11.sp,
                                    color = p.textMuted
                                )
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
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
                            IconButton(
                                onClick = {
                                    historySessions = historyStore.loadSessions()
                                    selectedSession = null
                                    showHistoryDialog = true
                                },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.surfaceHigh)
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
                            ) {
                                Icon(
                                    imageVector = Icons.Default.History,
                                    contentDescription = "Riwayat Transkrip",
                                    tint = p.accentAlt,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            IconButton(
                                onClick = { scope.launch { drawerState.open() } },
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.surfaceHigh)
                                    .border(1.dp, p.border, RoundedCornerShape(12.dp))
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
                        FeatureChip(Icons.Default.Bolt, "40ms Low Delay")
                        FeatureChip(Icons.Default.GraphicEq, "Internal Audio")
                        FeatureChip(Icons.Default.Subtitles, "Floating [CC]")
                        FeatureChip(Icons.Default.Translate, "70+ Bahasa")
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
                                text = "Hint • Cara Pakai",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = p.accentAlt
                            )
                            Text(
                                text = "Isi API Key → Tampilkan Overlay → Tekan ▶ Start langsung di layar. Ketuk untuk panduan.",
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
                                        apiKey = apiKey,
                                        targetLanguageCode = targetLang,
                                        echoTargetLanguage = echoTarget,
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
                            text = if (isOverlayActive) "Tutup Floating Overlay" else "Tampilkan Floating Overlay",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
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
                        SectionLabel(Icons.Default.Key, "Koneksi & Sumber Audio")

                        OutlinedTextField(
                            value = apiKey,
                            onValueChange = {
                                apiKey = it
                                if (rememberKey) prefs.edit().putString("api_key", it).apply()
                            },
                            label = { Text("Gemini API Key", fontSize = 12.sp) },
                            leadingIcon = { Icon(Icons.Default.Key, contentDescription = null, tint = p.accent, modifier = Modifier.size(18.dp)) },
                            visualTransformation = PasswordVisualTransformation(),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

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
                                    label = { Text(mode.label, fontSize = 12.sp) },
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
                                label = { Text("Bahasa Target", fontSize = 12.sp) },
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

                        HorizontalDivider(color = p.border, thickness = 0.8.dp)
                        SectionLabel(Icons.Default.Subtitles, "Tampilan Subtitle")

                        SettingSwitchRow(
                            icon = Icons.Default.Subtitles,
                            title = "Tampilkan Teks Asli",
                            subtitle = "Munculkan teks bahasa sumber di atas terjemahan",
                            checked = showOriginal,
                            onCheckedChange = {
                                showOriginal = it
                                prefs.edit().putBoolean("show_original", it).apply()
                            }
                        )

                        SettingSwitchRow(
                            icon = Icons.Default.Repeat,
                            title = "Echo Bahasa Target",
                            subtitle = "Tetap terjemahkan meski audio sudah berbahasa target",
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
                                    Text("Transparansi Overlay", color = p.textMuted, fontSize = 12.sp)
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
                                    Text("Ukuran Font Subtitle", color = p.textMuted, fontSize = 12.sp)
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
                                label = { Text("Jenis Font Subtitle", fontSize = 12.sp) },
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
                                Text("Riwayat Subtitle", fontWeight = FontWeight.SemiBold, color = p.textPrimary, fontSize = 14.sp)
                            }
                            TextButton(onClick = onClearTranscripts) { Text("Hapus", fontSize = 12.sp, color = p.accent) }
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
private fun HowToUseDialog(onDismiss: () -> Unit) {
    val p = LocalLa2ngPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = p.surface,
        titleContentColor = p.textPrimary,
        textContentColor = p.textMuted,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = p.accentAlt)
                Text("Cara Pakai LA2NG Live", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                GuideStep(Icons.Default.Key, "1. Masukkan API Key", "Tempel Gemini API Key dari Google AI Studio.")
                GuideStep(Icons.Default.Layers, "2. Tampilkan Overlay", "Izinkan overlay & tangkap audio saat diminta.")
                GuideStep(Icons.Default.GraphicEq, "3. Start / Stop dari Layar", "Ketuk ▶ Start langsung di overlay untuk mulai subtitle instan, dan ■ Stop kapan saja.")
                GuideStep(Icons.Default.Menu, "4. Menu Baris 3 (Pojok Kanan)", "Ketuk ikon ☰ untuk ganti tema, atur notifikasi, dan simpan API Key otomatis.")
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Mengerti", color = p.accent, fontWeight = FontWeight.Bold)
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
