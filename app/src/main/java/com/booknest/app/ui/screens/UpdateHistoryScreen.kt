package com.booknest.app.ui.screens

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.booknest.app.BuildConfig
import com.booknest.app.R
import com.booknest.app.ui.components.NestCard

private data class ChangelogEntry(val version: String, val title: String, val body: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateHistoryScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val entries = remember { loadChangelog(context) }
    val currentVersion = BuildConfig.VERSION_NAME.substringBefore('-')
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("История обновлений") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("current") {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp)) {
                    Text("BookNest $currentVersion", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Установленная версия. История изменений собрана из CHANGELOG.md, вложенного в приложение.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
            }
            if (entries.isEmpty()) {
                item("empty") {
                    Text("История обновлений пока недоступна.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(entries, key = { it.version }) { entry ->
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                entry.version, style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f)
                            )
                            if (entry.version == currentVersion) {
                                Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(
                                        "Установлено", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        if (entry.title.isNotBlank()) {
                            Text(
                                entry.title, style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        if (entry.body.isNotBlank()) {
                            Text(
                                entry.body, style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Parses `## version — title` sections and bullets from the bundled CHANGELOG.md. */
private fun loadChangelog(context: Context): List<ChangelogEntry> {
    val raw = runCatching {
        context.assets.open("CHANGELOG.md").bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrDefault("")
    val entries = mutableListOf<ChangelogEntry>()
    var header: String? = null
    val body = mutableListOf<String>()

    fun flush() {
        val h = header ?: return
        val parts = h.split(" — ", limit = 2)
        entries += ChangelogEntry(
            version = parts[0].trim(),
            title = parts.getOrElse(1) { "" }.trim(),
            body = body.joinToString("\n")
        )
    }

    for (line in raw.lines()) {
        if (line.startsWith("## ")) {
            flush()
            header = line.removePrefix("## ").trim()
            body.clear()
            continue
        }
        if (header == null) continue
        val trimmed = line.trim()
        if (trimmed.isEmpty()) continue
        val text = trimmed
            .removePrefix("- ")
            .let { if (trimmed.startsWith("- ")) "• $it" else it }
            .replace("**", "")
            .replace("`", "")
            .replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
        body += text
    }
    flush()
    return entries
}
