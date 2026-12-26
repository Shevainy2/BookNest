package com.booknest.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.domain.model.AppSettings
import com.booknest.app.domain.model.SeasonalTheme
import com.booknest.app.ui.components.CozyBanner
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.theme.effectiveDecorationIntensity
import com.booknest.app.ui.theme.effectiveSeason
import com.booknest.app.ui.viewmodel.SettingsViewModel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(settingsVm: SettingsViewModel, onBack: () -> Unit) {
    val settings by settingsVm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showGreetingEditor by remember { mutableStateOf(false) }
    val imageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = settingsVm.setHeroImage(uri)
                android.widget.Toast.makeText(
                    context, context.getString(if (ok) R.string.appearance_background_saved else R.string.appearance_background_failed),
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.appearance_title)) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item("preview") {
                CozyBanner(
                    season = effectiveSeason(settings), intensity = effectiveDecorationIntensity(settings),
                    heroImagePath = settings.libraryHeroImage,
                    modifier = Modifier.fillMaxWidth().height(196.dp).clip(RoundedCornerShape(26.dp))
                ) {
                    Column(Modifier.align(Alignment.TopStart).padding(horizontal = 18.dp, vertical = 12.dp)) {
                        Text(stringResource(R.string.appearance_preview), color = Color(0xFFFFF5E6), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.appearance_preview_subtitle), color = Color(0xFFF5E7D8).copy(alpha = 0.86f), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item("app_theme") {
                AppearanceSection(stringResource(R.string.settings_app_theme)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system" to R.string.theme_system, "light" to R.string.theme_light, "dark" to R.string.theme_dark).forEach { (mode, label) ->
                            PillTag(stringResource(label), selected = settings.themeMode == mode, onClick = {
                                settingsVm.update { it.copy(themeMode = mode) }
                            }, modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            item("seasonal") {
                AppearanceSection(stringResource(R.string.appearance_seasonal_title)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.appearance_seasonal_switch), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(R.string.appearance_seasonal_switch_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(checked = settings.seasonalEnabled, onCheckedChange = { checked -> settingsVm.update { it.copy(seasonalEnabled = checked) } })
                    }
                    Text(stringResource(R.string.appearance_theme_choice), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 14.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                        SeasonalTheme.entries.forEach { theme ->
                            PillTag(seasonLabel(theme), selected = settings.seasonalTheme == theme.storage, onClick = {
                                settingsVm.update {
                                    it.copy(
                                        seasonalTheme = theme.storage,
                                        seasonalEnabled = if (theme == SeasonalTheme.AUTO) true else true
                                    )
                                }
                            })
                        }
                    }
                    if (settings.seasonalTheme == SeasonalTheme.AUTO.storage) {
                        Text(
                            stringResource(R.string.appearance_auto_current, seasonLabel(effectiveSeason(settings))),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                    }
                }
            }
            item("intensity") {
                AppearanceSection(stringResource(R.string.appearance_decoration_intensity)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${(settings.decorationIntensity * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 10.dp)
                        )
                        Slider(
                            value = settings.decorationIntensity, onValueChange = { value -> settingsVm.update { it.copy(decorationIntensity = value) } },
                            valueRange = 0f..1f, modifier = Modifier.weight(1f)
                        )
                    }
                    Text(stringResource(R.string.appearance_intensity_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            item("background") {
                AppearanceSection(stringResource(R.string.appearance_custom_background)) {
                    Text(
                        stringResource(if (settings.libraryHeroImage != null) R.string.appearance_background_set else R.string.appearance_background_empty),
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { imageLauncher.launch(arrayOf("image/*")) }, shape = RoundedCornerShape(14.dp)) {
                            Icon(Icons.Rounded.Image, null, Modifier.size(18.dp))
                            Spacer(Modifier.padding(3.dp))
                            Text(stringResource(R.string.appearance_choose_background))
                        }
                        if (settings.libraryHeroImage != null) {
                            OutlinedButton(onClick = { settingsVm.clearHeroImage() }, shape = RoundedCornerShape(14.dp)) {
                                Icon(Icons.Rounded.DeleteOutline, null, Modifier.size(18.dp))
                                Spacer(Modifier.padding(3.dp))
                                Text(stringResource(R.string.delete))
                            }
                        }
                    }
                    Text(
                        stringResource(R.string.appearance_background_note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
            }
            item("greeting") {
                AppearanceSection(stringResource(R.string.appearance_greeting_title)) {
                    Text(
                        settings.libraryHeroGreeting?.takeIf { it.isNotBlank() } ?: stringResource(R.string.library_hero_greeting),
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        stringResource(R.string.appearance_greeting_note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    OutlinedButton(onClick = { showGreetingEditor = true }, shape = RoundedCornerShape(14.dp), modifier = Modifier.padding(top = 10.dp)) {
                        Text(stringResource(R.string.appearance_greeting_edit))
                    }
                }
            }
            item("note") {
                Text(
                    stringResource(R.string.appearance_extensible_note),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
        }
    }
    if (showGreetingEditor) {
        GreetingEditDialog(
            initialGreeting = settings.libraryHeroGreeting.orEmpty(),
            onDismiss = { showGreetingEditor = false },
            onSave = { value ->
                settingsVm.update { it.copy(libraryHeroGreeting = value) }
                showGreetingEditor = false
            }
        )
    }
}

@Composable
private fun GreetingEditDialog(initialGreeting: String, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var text by remember(initialGreeting) { mutableStateOf(initialGreeting) }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        // Pin the editor near the top and reserve the keyboard area. The old inline field at
        // the bottom of the scrolled settings list was hidden behind the IME on many devices.
        Box(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp, vertical = 24.dp), contentAlignment = Alignment.TopCenter) {
            Surface(
                shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp, modifier = Modifier.fillMaxWidth().padding(top = 24.dp)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.appearance_greeting_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        stringResource(R.string.appearance_greeting_note),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    OutlinedTextField(
                        value = text, onValueChange = { text = it.take(80) },
                        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                        label = { Text(stringResource(R.string.appearance_greeting_label)) },
                        placeholder = { Text(stringResource(R.string.library_hero_greeting)) },
                        singleLine = true, shape = RoundedCornerShape(14.dp)
                    )
                    if (text.isNotEmpty()) {
                        TextButton(onClick = { text = "" }) { Text(stringResource(R.string.appearance_greeting_reset)) }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 4.dp),
                        horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
                        Spacer(Modifier.width(6.dp))
                        Button(
                            onClick = { onSave(text.trim().take(80).ifBlank { null }) },
                        ) { Text(stringResource(R.string.save)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppearanceSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
        NestCard(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) { content() }
        }
    }
}

@Composable
private fun seasonLabel(theme: SeasonalTheme): String = theme.emoji + " " + when (theme) {
    SeasonalTheme.AUTO -> stringResource(R.string.season_auto)
    SeasonalTheme.SPRING -> stringResource(R.string.season_spring)
    SeasonalTheme.SUMMER -> stringResource(R.string.season_summer)
    SeasonalTheme.AUTUMN -> stringResource(R.string.season_autumn)
    SeasonalTheme.WINTER -> stringResource(R.string.season_winter)
    SeasonalTheme.NEW_YEAR -> stringResource(R.string.season_new_year)
    SeasonalTheme.CHRISTMAS -> stringResource(R.string.season_christmas)
    SeasonalTheme.VALENTINE -> stringResource(R.string.season_valentine)
    SeasonalTheme.HALLOWEEN -> stringResource(R.string.season_halloween)
}
