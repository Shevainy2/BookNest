package com.booknest.app.ui.screens

import android.app.TimePickerDialog
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.CustomFont
import com.booknest.app.domain.model.PageThemePreset
import com.booknest.app.domain.model.PageTurnMode
import com.booknest.app.domain.model.ReaderSettings
import com.booknest.app.domain.model.TextAlignmentSetting
import com.booknest.app.domain.model.builtInPageThemes
import com.booknest.app.domain.model.contrastAdjustedText
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.domain.model.resolvePageTheme
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.reader.pageTurnModeLabel
import com.booknest.app.ui.reader.ReaderTextStyles
import com.booknest.app.ui.reader.readerFontFamily
import com.booknest.app.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private val CustomBackgroundColors = listOf(
    "#FFFFFF", "#F7F0E4", "#F2E6D0", "#EADDBF", "#E5CFA4", "#D8C3A0",
    "#ECEEF0", "#DFE7DF", "#DDE4EE", "#1D191D", "#171411", "#241B2E"
)
private val CustomTextColors = listOf(
    "#292321", "#352820", "#3B2A1D", "#322319", "#252B32", "#4B3A2E",
    "#D9CBBE", "#E8D8BF", "#C5AC8D", "#F5F0E6"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ReadingSettingsScreen(settingsVm: SettingsViewModel, onBack: () -> Unit) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val reader = settings.reader
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showSaveTheme by remember { mutableStateOf(false) }
    val fontLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = settingsVm.importFont(uri, displayName(context, uri)) != null
                android.widget.Toast.makeText(
                    context, context.getString(if (ok) R.string.font_imported else R.string.font_import_failed),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.reading_settings_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SettingsPreview(settings, Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 40.dp, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item("page") {
                    SettingsSection(stringResource(R.string.reading_page_section)) {
                        Text(stringResource(R.string.reading_theme), style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                            items(builtInPageThemes, key = { it.id }) { preset ->
                                ThemeSwatch(preset, reader.pageTheme == preset.id) {
                                    settingsVm.updateReader { it.copy(pageTheme = preset.id) }
                                }
                            }
                            items(settings.customThemes, key = { it.id }) { preset ->
                                ThemeSwatch(preset, reader.pageTheme == preset.id) {
                                    settingsVm.updateReader { it.copy(pageTheme = preset.id) }
                                }
                            }
                            item("custom") {
                                val custom = PageThemePreset("custom", stringResource(R.string.reading_custom_theme), reader.customBg, reader.customText, "custom", false)
                                ThemeSwatch(custom, reader.pageTheme == "custom") {
                                    settingsVm.updateReader { it.copy(pageTheme = "custom") }
                                }
                            }
                        }
                        if (settings.customThemes.isNotEmpty()) {
                            Text(stringResource(R.string.reading_my_themes), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                            settings.customThemes.forEach { theme ->
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(16.dp).clip(CircleShape).background(parseHexColor(theme.background, Color.White)).border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                                    Text(theme.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(start = 8.dp))
                                    TextButton(onClick = { settingsVm.deleteCustomTheme(theme.id) }) { Text(stringResource(R.string.delete)) }
                                }
                            }
                        }
                        if (reader.pageTheme == "custom" || reader.pageTheme.startsWith("custom_")) {
                            Text(stringResource(R.string.reading_custom_bg), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
                            ColorSwatches(CustomBackgroundColors, reader.customBg) { hex -> settingsVm.updateReader { it.copy(pageTheme = "custom", customBg = hex) } }
                            Text(stringResource(R.string.reading_custom_text_color), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 10.dp))
                            ColorSwatches(CustomTextColors, reader.customText) { hex -> settingsVm.updateReader { it.copy(pageTheme = "custom", customText = hex) } }
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 8.dp)) {
                                OutlinedButton(onClick = { showSaveTheme = true }) {
                                    Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.reading_save_theme))
                                }
                            }
                        }
                        if (reader.pageTheme.startsWith("custom_")) {
                            OutlinedButton(onClick = { showSaveTheme = true }, modifier = Modifier.padding(top = 8.dp)) {
                                Icon(Icons.Rounded.Add, null, Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text(stringResource(R.string.reading_save_theme))
                            }
                        }
                        SettingSlider(stringResource(R.string.reading_texture), "${(reader.textureIntensity * 100).roundToInt()}%", reader.textureIntensity, 0f..1f) { value ->
                            settingsVm.updateReader { it.copy(textureIntensity = value) }
                        }
                        SettingSlider(stringResource(R.string.reading_contrast), String.format(Locale.US, "%.2f", reader.contrast), reader.contrast, 0.8f..1.25f) { value ->
                            settingsVm.updateReader { it.copy(contrast = value) }
                        }
                    }
                }
                item("font") {
                    SettingsSection(stringResource(R.string.reading_font_section)) {
                        Text(stringResource(R.string.reading_font), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            listOf("serif" to stringResource(R.string.font_serif), "sans" to stringResource(R.string.font_sans), "mono" to stringResource(R.string.font_mono)).forEach { (key, label) ->
                                PillTag(label, selected = reader.fontFamily == key, onClick = {
                                    settingsVm.updateReader { it.copy(fontFamily = key, customFontId = null) }
                                })
                            }
                        }
                        settings.customFonts.forEach { font ->
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                                PillTag(font.displayName, selected = reader.fontFamily == "custom" && reader.customFontId == font.id, onClick = {
                                    settingsVm.updateReader { it.copy(fontFamily = "custom", customFontId = font.id) }
                                })
                                IconButton(onClick = { settingsVm.removeFont(font) }, modifier = Modifier.size(34.dp)) {
                                    Icon(Icons.Rounded.Close, stringResource(R.string.delete), modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        OutlinedButton(
                            onClick = { fontLauncher.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream")) },
                            modifier = Modifier.padding(top = 10.dp), shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Rounded.UploadFile, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.reading_import_font))
                        }
                        Text(stringResource(R.string.reading_import_font_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                        SettingSlider(stringResource(R.string.reading_font_size), "${reader.fontSize.roundToInt()} sp", reader.fontSize, 15f..28f) { value ->
                            settingsVm.updateReader { it.copy(fontSize = value) }
                        }
                        SettingSlider(stringResource(R.string.reading_font_weight), reader.fontWeight.toString(), reader.fontWeight.toFloat(), 300f..700f, steps = 3) { value ->
                            settingsVm.updateReader { it.copy(fontWeight = (value / 100f).roundToInt() * 100) }
                        }
                        SettingSlider(stringResource(R.string.reading_line_height), String.format(Locale.US, "%.2f", reader.lineHeight), reader.lineHeight, 1.2f..2.2f) { value ->
                            settingsVm.updateReader { it.copy(lineHeight = value) }
                        }
                        SettingSlider(stringResource(R.string.reading_letter_spacing), String.format(Locale.US, "%.2f sp", reader.letterSpacing), reader.letterSpacing, 0f..0.08f) { value ->
                            settingsVm.updateReader { it.copy(letterSpacing = value) }
                        }
                        Text(stringResource(R.string.reading_alignment), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            TextAlignmentSetting.entries.forEach { align ->
                                PillTag(alignmentLabel(align), selected = reader.textAlign == align.name.lowercase(), onClick = {
                                    settingsVm.updateReader { it.copy(textAlign = align.name.lowercase()) }
                                })
                            }
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(stringResource(R.string.reading_hyphenation), style = MaterialTheme.typography.labelLarge)
                                Text(
                                    stringResource(R.string.reading_hyphenation_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = reader.hyphenation,
                                onCheckedChange = { value -> settingsVm.updateReader { it.copy(hyphenation = value) } }
                            )
                        }
                        SettingSlider(stringResource(R.string.reading_paragraph_indent), "${reader.paragraphIndent.roundToInt()} sp", reader.paragraphIndent, 0f..48f) { value ->
                            settingsVm.updateReader { it.copy(paragraphIndent = value) }
                        }
                        SettingSlider(stringResource(R.string.reading_paragraph_spacing), "${reader.paragraphSpacing.roundToInt()} sp", reader.paragraphSpacing, 0f..24f) { value ->
                            settingsVm.updateReader { it.copy(paragraphSpacing = value) }
                        }
                        SettingSlider(stringResource(R.string.reading_margin), "${reader.margin.roundToInt()} dp", reader.margin, 12f..40f) { value ->
                            settingsVm.updateReader { it.copy(margin = value) }
                        }
                    }
                }
                item("turning") {
                    SettingsSection(stringResource(R.string.reading_turning_section)) {
                        Text(stringResource(R.string.reading_page_turn_mode), style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            PageTurnMode.entries.forEach { mode ->
                                PillTag(pageTurnModeLabel(mode), selected = reader.pageTurnMode == mode.name, onClick = {
                                    settingsVm.updateReader { it.copy(pageTurnMode = mode.name) }
                                })
                            }
                        }
                        SettingSlider(stringResource(R.string.reading_animation_speed), String.format(Locale.US, "×%.1f", reader.animationSpeed), reader.animationSpeed, 0.5f..2f) { value ->
                            settingsVm.updateReader { it.copy(animationSpeed = value) }
                        }
                        Text(stringResource(R.string.reading_tap_zones), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                            listOf("balanced" to R.string.tap_zones_balanced, "left_hand" to R.string.tap_zones_left, "right_hand" to R.string.tap_zones_right).forEach { (key, label) ->
                                PillTag(stringResource(label), selected = reader.tapZonePreset == key, onClick = { settingsVm.updateReader { it.copy(tapZonePreset = key) } })
                            }
                        }
                        Text(stringResource(R.string.reading_tap_zones_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
                        Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(stringResource(R.string.reading_keep_screen_on), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Switch(checked = reader.keepScreenOn, onCheckedChange = { checked -> settingsVm.updateReader { it.copy(keepScreenOn = checked) } })
                        }
                    }
                }
                item("night") {
                    SettingsSection(stringResource(R.string.reading_night_section)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(stringResource(R.string.reading_night_schedule), style = MaterialTheme.typography.bodyLarge)
                                Text(stringResource(R.string.reading_night_schedule_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Switch(checked = settings.nightScheduleEnabled, onCheckedChange = { checked -> settingsVm.update { it.copy(nightScheduleEnabled = checked) } })
                        }
                        Row(
                            Modifier.fillMaxWidth().padding(top = 10.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            NightTimeField(
                                label = stringResource(R.string.reading_night_from),
                                value = formatMinute(settings.nightStartMinute),
                                modifier = Modifier.weight(1f)
                            ) { showTimePicker(context, settings.nightStartMinute) { m -> settingsVm.update { it.copy(nightStartMinute = m) } } }
                            NightTimeField(
                                label = stringResource(R.string.reading_night_to),
                                value = formatMinute(settings.nightEndMinute),
                                modifier = Modifier.weight(1f)
                            ) { showTimePicker(context, settings.nightEndMinute) { m -> settingsVm.update { it.copy(nightEndMinute = m) } } }
                        }
                        SettingSlider(stringResource(R.string.reading_night_warmth), "${(settings.nightWarmth * 100).roundToInt()}%", settings.nightWarmth, 0f..1f) { value ->
                            settingsVm.update { it.copy(nightWarmth = value) }
                        }
                        Text(stringResource(R.string.reading_night_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        SettingSlider(stringResource(R.string.reading_brightness), "${(reader.brightness * 100).roundToInt()}%", reader.brightness, 0.4f..1f) { value ->
                            settingsVm.updateReader { it.copy(brightness = value) }
                        }
                    }
                }
                item("reset") {
                    OutlinedButton(
                        onClick = { settingsVm.update { it.copy(reader = ReaderSettings()) } },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
                    ) { Text(stringResource(R.string.reading_reset)) }
                }
            }
        }
    }
    if (showSaveTheme) {
        NameDialog(
            title = stringResource(R.string.reading_save_theme), initial = stringResource(R.string.reading_my_theme_default),
            hint = stringResource(R.string.collection_name), confirm = stringResource(R.string.save),
            onDismiss = { showSaveTheme = false },
            onConfirm = { name -> settingsVm.saveCustomTheme(name); showSaveTheme = false }
        )
    }
}

@Composable
private fun SettingsPreview(settings: AppSettings, modifier: Modifier = Modifier) {
    val reader = settings.reader
    val preset = resolvePageTheme(settings)
    val bg = parseHexColor(preset.background, Color(0xFFF7F0E4))
    val fg = contrastAdjustedText(parseHexColor(preset.foreground, Color(0xFF352820)), bg, reader.contrast)
    Box(
        modifier = modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(24.dp)).background(bg).padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.onboarding_preview_title), color = fg,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = readerFontFamily(settings), fontWeight = FontWeight.Bold)
            )
            Text(
                stringResource(R.string.onboarding_preview_text), color = fg,
                fontFamily = readerFontFamily(settings), fontSize = reader.fontSize.coerceAtMost(24f).sp,
                lineHeight = (reader.fontSize.coerceAtMost(24f) * reader.lineHeight).sp,
                letterSpacing = reader.letterSpacing.sp, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                "42%", color = fg.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.align(Alignment.End).padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        NestCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
        }
    }
}

@Composable
private fun ThemeSwatch(preset: PageThemePreset, selected: Boolean, onClick: () -> Unit) {
    val bg = parseHexColor(preset.background, Color.White)
    val fg = parseHexColor(preset.foreground, Color.Black)
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(74.dp).clickable(onClick = onClick)) {
        Box(
            Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)).background(bg)
                .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(15.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text("Aa", color = fg, style = MaterialTheme.typography.titleMedium)
            if (selected) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.align(Alignment.TopEnd).padding(3.dp).size(16.dp)) {
                    Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.padding(2.dp))
                }
            }
        }
        Text(preset.name, style = MaterialTheme.typography.labelSmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
private fun ColorSwatches(colors: List<String>, selectedHex: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
        items(colors) { hex ->
            val selected = selectedHex.equals(hex, true)
            Box(
                Modifier.size(34.dp).clip(CircleShape).background(parseHexColor(hex, Color.Gray))
                    .border(if (selected) 3.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, CircleShape)
                    .clickable { onSelect(hex) }
            )
        }
    }
}

@Composable
private fun NightTimeField(label: String, value: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier) {
        Text(
            label, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
        )
        OutlinedButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(horizontal = 10.dp)
        ) {
            Icon(
                Icons.Rounded.Schedule, contentDescription = null,
                tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                value, style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false
            )
        }
    }
}

@Composable
private fun SettingSlider(
    label: String, valueText: String, value: Float, range: ClosedFloatingPointRange<Float>,
    steps: Int = 0, onChange: (Float) -> Unit
) {
    Column(Modifier.padding(top = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange, valueRange = range, steps = steps,
            modifier = Modifier.fillMaxWidth().height(34.dp)
        )
    }
}

@Composable
private fun alignmentLabel(alignment: TextAlignmentSetting): String = when (alignment) {
    TextAlignmentSetting.START -> stringResource(R.string.alignment_start)
    TextAlignmentSetting.CENTER -> stringResource(R.string.alignment_center)
    TextAlignmentSetting.JUSTIFY -> stringResource(R.string.alignment_justify)
}

private fun displayName(context: Context, uri: Uri): String? {
    return runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}

private fun showTimePicker(context: Context, minuteOfDay: Int, onChange: (Int) -> Unit) {
    TimePickerDialog(context, { _, hour, minute -> onChange(hour * 60 + minute) }, minuteOfDay / 60, minuteOfDay % 60, true).show()
}

private fun formatMinute(minuteOfDay: Int): String = String.format(Locale.US, "%02d:%02d", minuteOfDay / 60, minuteOfDay % 60)
