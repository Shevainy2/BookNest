package com.booknest.app.ui.screens

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.SettingsBrightness
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.SeasonalTheme
import com.booknest.app.domain.model.builtInPageThemes
import com.booknest.app.domain.model.parseHexColor
import com.booknest.app.domain.model.resolvePageTheme
import com.booknest.app.ui.components.BookNestMark
import com.booknest.app.ui.components.CozyBanner
import com.booknest.app.ui.components.ImportOverlay
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.statusLabel
import com.booknest.app.ui.reader.readerFontFamily
import com.booknest.app.ui.theme.effectiveSeason
import com.booknest.app.ui.theme.effectiveDecorationIntensity
import com.booknest.app.ui.viewmodel.ImportViewModel
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel

@Composable
fun OnboardingScreen(
    settingsVm: SettingsViewModel,
    importVm: ImportViewModel,
    libraryVm: LibraryViewModel,
    onComplete: () -> Unit
) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val progress by importVm.progress.collectAsStateWithLifecycle()
    val results by importVm.results.collectAsStateWithLifecycle()
    val resultsVisible by importVm.resultsVisible.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    val view = LocalView.current
    val season = effectiveSeason(settings)

    val filesLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri -> runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
        importVm.importUris(uris)
    }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching { context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            importVm.importFromTree(uri)
        }
    }

    BackHandler(enabled = step > 0) { step-- }
    DisposableEffect(view) {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = false
        }
        onDispose {}
    }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        CozyBanner(
            season = season,
            intensity = effectiveDecorationIntensity(settings),
            modifier = Modifier.fillMaxWidth().height(312.dp).align(Alignment.TopCenter)
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().statusBarsPadding().padding(top = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                BookNestMark(Modifier.size(78.dp), tint = Color.White, gold = Color(0xFFF4D59C))
                Text(
                    stringResource(R.string.app_name), color = Color(0xFFFFF5E5),
                    style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold
                )
                Text(
                    stringResource(R.string.tagline), color = Color(0xFFF7E8D6).copy(alpha = 0.92f),
                    style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center
                )
            }
        }
        Surface(
            modifier = Modifier.fillMaxSize().padding(top = 280.dp),
            shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
            color = MaterialTheme.colorScheme.background,
            shadowElevation = 10.dp
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp).navigationBarsPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(4) { index ->
                        Box(
                            Modifier.padding(horizontal = 4.dp).height(6.dp).width(if (index == step) 28.dp else 10.dp)
                                .clip(CircleShape)
                                .background(if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.onboarding_step, step + 1, 4),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp)
                )
                AnimatedContent(targetState = step, label = "onboarding_step", modifier = Modifier.weight(1f).fillMaxWidth()) { current ->
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp)) {
                        when (current) {
                            0 -> LanguageStep(settings.language) { tag -> settingsVm.setLanguage(tag) }
                            1 -> ThemeStep(
                                settings,
                                onSelect = { mode -> settingsVm.update { it.copy(themeMode = mode) } },
                                onSeasonalChange = { enabled -> settingsVm.update { it.copy(seasonalEnabled = enabled) } }
                            )
                            2 -> AddBooksStep(
                                count = books.size,
                                onFiles = { filesLauncher.launch(BookMimeTypes) },
                                onFolder = { folderLauncher.launch(null) },
                                onSamples = { importVm.importSamples() }
                            )
                            else -> ReadingSetupStep(settings, settingsVm)
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (step > 0) {
                        TextButton(onClick = { step-- }, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.back))
                        }
                    } else Spacer(Modifier.weight(1f))
                    Button(
                        onClick = {
                            if (step == 3) {
                                settingsVm.update { it.copy(onboardingDone = true) }
                                onComplete()
                            } else step += 1
                        },
                        modifier = Modifier.weight(1.4f).height(52.dp),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Text(if (step == 3) stringResource(R.string.onboarding_start) else stringResource(R.string.next))
                        Spacer(Modifier.width(8.dp))
                        Icon(if (step == 3) Icons.Rounded.AutoStories else Icons.Rounded.ArrowForward, null, Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    ImportOverlay(progress, importVm::cancel, resultsVisible, results, importVm::dismissResults)
}

@Composable
private fun StepHeading(icon: ImageVector, title: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
        }
        Column(Modifier.padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
        }
    }
    Spacer(Modifier.height(10.dp))
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
}

@Composable
private fun LanguageStep(selected: String, onSelect: (String) -> Unit) {
    StepHeading(Icons.Rounded.Language, stringResource(R.string.onboarding_language_title), stringResource(R.string.onboarding_language_text))
    LanguageRow("ru", "RU", stringResource(R.string.language_russian), stringResource(R.string.language_russian_desc), selected, onSelect)
    LanguageRow("uk", "UK", stringResource(R.string.language_ukrainian), stringResource(R.string.language_ukrainian_desc), selected, onSelect)
    LanguageRow("en", "EN", stringResource(R.string.language_english), stringResource(R.string.language_english_desc), selected, onSelect)
    Text(
        stringResource(R.string.onboarding_language_later),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 10.dp, start = 4.dp)
    )
}

@Composable
private fun LanguageRow(tag: String, badge: String, name: String, description: String, selected: String, onSelect: (String) -> Unit) {
    val isSelected = selected == tag
    NestCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp).border(
            if (isSelected) 1.5.dp else 0.dp,
            if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
            RoundedCornerShape(24.dp)
        ),
        onClick = { onSelect(tag) }
    ) {
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(46.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Text(badge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(name, style = MaterialTheme.typography.titleMedium)
                Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            RadioButton(selected = isSelected, onClick = { onSelect(tag) })
        }
    }
}

@Composable
private fun ThemeStep(settings: AppSettings, onSelect: (String) -> Unit, onSeasonalChange: (Boolean) -> Unit) {
    StepHeading(Icons.Rounded.SettingsBrightness, stringResource(R.string.onboarding_theme_title), stringResource(R.string.onboarding_theme_text))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemePreview("system", stringResource(R.string.theme_system), Icons.Rounded.SettingsBrightness, settings.themeMode, onSelect, Modifier.weight(1f))
        ThemePreview("light", stringResource(R.string.theme_light), Icons.Rounded.LightMode, settings.themeMode, onSelect, Modifier.weight(1f))
        ThemePreview("dark", stringResource(R.string.theme_dark), Icons.Rounded.DarkMode, settings.themeMode, onSelect, Modifier.weight(1f))
    }
    Spacer(Modifier.height(18.dp))
    NestCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(stringResource(R.string.onboarding_seasonal_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(R.string.onboarding_seasonal_text),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 10.dp)) {
                Text(SeasonalTheme.AUTO.emoji + "  " + stringResource(R.string.season_auto), modifier = Modifier.weight(1f))
                androidx.compose.material3.Switch(
                    checked = settings.seasonalEnabled,
                    onCheckedChange = onSeasonalChange
                )
            }
        }
    }
}

@Composable
private fun ThemePreview(
    value: String, label: String, icon: ImageVector, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier
) {
    val isSelected = value == selected
    val bg = when (value) {
        "light" -> Color(0xFFFFF7EA)
        "dark" -> Color(0xFF211820)
        else -> Color(0xFFE8D9CC)
    }
    val fg = if (value == "dark") Color(0xFFF1E1D1) else Color(0xFF3E2D32)
    Column(
        modifier = modifier.clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(if (isSelected) 2.dp else 1.dp, if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            .clickable { onSelect(value) }.padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier.fillMaxWidth().height(86.dp).clip(RoundedCornerShape(14.dp)).background(bg).padding(10.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(icon, null, tint = fg.copy(alpha = 0.85f), modifier = Modifier.size(26.dp))
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth(0.64f).height(4.dp).clip(CircleShape).background(fg.copy(alpha = 0.33f)))
                Spacer(Modifier.height(5.dp))
                Box(Modifier.fillMaxWidth(0.46f).height(4.dp).clip(CircleShape).background(fg.copy(alpha = 0.2f)))
            }
        }
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
private fun AddBooksStep(count: Int, onFiles: () -> Unit, onFolder: () -> Unit, onSamples: () -> Unit) {
    StepHeading(Icons.Rounded.AutoStories, stringResource(R.string.onboarding_books_title), stringResource(R.string.onboarding_books_text))
    Button(onClick = onFiles, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(18.dp)) {
        Icon(Icons.Rounded.UploadFile, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.import_choose_files))
    }
    Spacer(Modifier.height(8.dp))
    OutlinedButton(onClick = onFolder, modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(18.dp)) {
        Icon(Icons.Rounded.FolderOpen, null, Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.import_choose_folder))
    }
    Spacer(Modifier.height(8.dp))
    TextButton(onClick = onSamples, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Rounded.AutoStories, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.import_samples))
    }
    if (count > 0) {
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.onboarding_books_added, count), modifier = Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
    Text(
        stringResource(R.string.onboarding_books_note),
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 12.dp, start = 4.dp, end = 4.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingSetupStep(settings: AppSettings, settingsVm: SettingsViewModel) {
    StepHeading(Icons.Rounded.AutoStories, stringResource(R.string.onboarding_reading_title), stringResource(R.string.onboarding_reading_text))
    val reader = settings.reader
    val theme = resolvePageTheme(settings)
    val bg = parseHexColor(theme.background, Color(0xFFF7F0E4))
    val fg = parseHexColor(theme.foreground, Color(0xFF352820))
    NestCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.background(bg).padding(22.dp)) {
            Text(
                stringResource(R.string.onboarding_preview_title),
                color = fg, style = MaterialTheme.typography.titleMedium.copy(fontFamily = readerFontFamily(settings))
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.onboarding_preview_text),
                color = fg, fontFamily = readerFontFamily(settings),
                fontSize = reader.fontSize.sp, lineHeight = (reader.fontSize * reader.lineHeight).sp
            )
            Text(stringResource(R.string.reader_page_number_sample), color = fg.copy(alpha = 0.55f), style = MaterialTheme.typography.labelSmall, modifier = Modifier.align(Alignment.End).padding(top = 12.dp))
        }
    }
    Text(stringResource(R.string.reading_font_size), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("A", style = MaterialTheme.typography.bodyLarge)
        Slider(
            value = reader.fontSize, onValueChange = { value -> settingsVm.updateReader { it.copy(fontSize = value) } },
            valueRange = 15f..28f, steps = 12, modifier = Modifier.weight(1f).padding(horizontal = 10.dp)
        )
        Text("A", style = MaterialTheme.typography.headlineSmall)
    }
    Text(stringResource(R.string.reading_font), style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val fontOptions = listOf("serif" to stringResource(R.string.font_serif), "sans" to stringResource(R.string.font_sans), "mono" to stringResource(R.string.font_mono))
        fontOptions.forEach { (key, label) ->
            com.booknest.app.ui.components.PillTag(label, selected = reader.fontFamily == key, onClick = {
                settingsVm.updateReader { it.copy(fontFamily = key, customFontId = null) }
            })
        }
    }
    Text(stringResource(R.string.reading_theme), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        builtInPageThemes.filter { it.id in listOf("white", "cream", "sepia", "dark") }.forEach { preset ->
            val selected = reader.pageTheme == preset.id
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable {
                settingsVm.updateReader { it.copy(pageTheme = preset.id) }
            }) {
                Box(
                    Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(parseHexColor(preset.background, Color.White))
                        .border(if (selected) 2.dp else 1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) Icon(Icons.Rounded.Check, null, tint = parseHexColor(preset.foreground, Color.Black))
                }
                Text(preset.name, style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}

private val BookMimeTypes = arrayOf(
    "application/epub+zip", "application/pdf", "text/plain", "text/html",
    "application/xml", "application/zip", "application/octet-stream",
    "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
)
