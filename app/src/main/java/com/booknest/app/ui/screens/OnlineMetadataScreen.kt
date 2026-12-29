@file:OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)

package com.booknest.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.metadata.MetadataDiff
import com.booknest.app.data.metadata.MetadataField
import com.booknest.app.data.metadata.RemoteBook
import com.booknest.app.data.metadata.SourceError
import com.booknest.app.data.metadata.SourceFailure
import com.booknest.app.data.metadata.SourceType
import com.booknest.app.ui.components.BookCoverImage
import com.booknest.app.ui.components.EmptyState
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.MetadataApplyResult
import com.booknest.app.ui.viewmodel.OnlineMetadataUiState
import com.booknest.app.ui.viewmodel.OnlineMetadataViewModel
import kotlinx.coroutines.launch

/**
 * Public-catalogue search and selective book-card update. Search results never change the
 * library by themselves; the user chooses which fields of a found card to apply.
 */
@Composable
fun OnlineMetadataScreen(
    bookId: String,
    libraryVm: LibraryViewModel,
    onBack: () -> Unit,
    onApplied: () -> Unit,
    viewModel: OnlineMetadataViewModel = hiltViewModel()
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val book = books.firstOrNull { it.id == bookId }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current

    val notice = state.noticeRes
    LaunchedEffect(notice) {
        if (notice != null) {
            Toast.makeText(context, context.getString(notice), Toast.LENGTH_LONG).show()
            viewModel.consumeNotice()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.metadata_online_title), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("search") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.metadata_online_subtitle),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            value = state.query,
                            onValueChange = viewModel::updateQuery,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text(stringResource(R.string.metadata_query_hint)) },
                            leadingIcon = { Icon(Icons.Rounded.Search, null) },
                            trailingIcon = if (state.query.isNotEmpty()) {
                                {
                                    IconButton(onClick = { viewModel.updateQuery("") }) {
                                        Icon(Icons.Rounded.Close, null)
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(onSearch = {
                                keyboard?.hide()
                                viewModel.search()
                            })
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                keyboard?.hide()
                                viewModel.search()
                            },
                            enabled = !state.loading,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(15.dp)
                        ) {
                            Icon(Icons.Rounded.Search, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.metadata_search_action))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            stringResource(R.string.metadata_public_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item("sources") {
                NestCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.metadata_sources), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SourceType.entries.forEach { source ->
                                FilterChip(
                                    selected = source in state.selectedSources,
                                    onClick = { viewModel.toggleSource(source) },
                                    enabled = !state.loading,
                                    label = { Text(source.displayName) }
                                )
                            }
                        }
                    }
                }
            }
            if (state.loading) {
                item("loading") {
                    Column(
                        Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        CircularProgressIndicator(Modifier.size(32.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(12.dp))
                        Text(
                            stringResource(R.string.metadata_searching),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (!state.loading && state.errors.isNotEmpty()) {
                item("errors") {
                    NestCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                stringResource(R.string.metadata_errors_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                            state.errors.forEach { error ->
                                Text(
                                    sourceErrorText(error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            if (!state.loading && !state.searched) {
                item("intro") {
                    EmptyState(
                        Icons.Rounded.Search,
                        stringResource(R.string.metadata_find_title),
                        stringResource(R.string.metadata_find_hint)
                    )
                }
            }
            if (!state.loading && state.searched && state.results.isEmpty()) {
                item("no_results") {
                    EmptyState(
                        Icons.Rounded.Public,
                        stringResource(R.string.metadata_no_results),
                        stringResource(R.string.metadata_no_results_hint)
                    )
                }
            }
            if (state.results.isNotEmpty()) {
                item("results_count") {
                    Text(
                        stringResource(R.string.metadata_results_count, state.results.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
                items(state.results, key = { it.sourceKey }) { remote ->
                    RemoteResultCard(
                        remote = remote,
                        loading = state.loadingDetailKey == remote.sourceKey,
                        onClick = { viewModel.selectResult(remote) }
                    )
                }
            }
        }
    }

    val preview = state.preview
    if (preview != null && book != null) {
        MetadataPreviewDialog(
            book = book,
            state = state,
            onToggle = viewModel::toggleField,
            onToggleAll = viewModel::toggleAllFields,
            onDismiss = viewModel::dismissPreview,
            onApply = {
                scope.launch {
                    when (val result = viewModel.applySelected()) {
                        is MetadataApplyResult.Success -> {
                            val messageRes = if (result.coverFailed) R.string.metadata_applied_cover_failed else R.string.metadata_applied
                            Toast.makeText(context, context.getString(messageRes), Toast.LENGTH_LONG).show()
                            onApplied()
                        }
                        is MetadataApplyResult.Error -> {
                            val message = result.messageRes?.let { context.getString(it) }
                                ?: result.detail?.takeIf { it.isNotBlank() }
                                ?: context.getString(R.string.metadata_apply_failed)
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun RemoteResultCard(remote: RemoteBook, loading: Boolean, onClick: () -> Unit) {
    NestCard(Modifier.fillMaxWidth(), onClick = { if (!loading) onClick() }) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.Top) {
            Box(Modifier.width(72.dp).height(104.dp)) {
                OnlineCoverImage(
                    remote.coverUrl,
                    remote.title,
                    Modifier.fillMaxSize(),
                    corner = 10.dp
                )
                if (loading) {
                    Box(
                        Modifier.matchParentSize().clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.38f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                    }
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    remote.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    remote.authorText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!remote.series.isNullOrBlank()) {
                    val number = remote.seriesNumber?.let { " #${it.formatNumber()}" }.orEmpty()
                    Text(
                        "${remote.series}$number",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                if (!remote.annotation.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        remote.annotation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.primaryContainer) {
                        Text(
                            remote.source.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    remote.publicationYear?.let { year ->
                        Text(
                            " · $year",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (loading) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.metadata_loading_details),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun MetadataPreviewDialog(
    book: BookEntity,
    state: OnlineMetadataUiState,
    onToggle: (MetadataField) -> Unit,
    onToggleAll: () -> Unit,
    onDismiss: () -> Unit,
    onApply: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.metadata_preview_title)) },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(
                    stringResource(R.string.metadata_preview_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.metadata_preview_selected, state.selectedFields.size, state.diffs.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onToggleAll, enabled = !state.applying) {
                        Text(
                            stringResource(
                                if (state.diffs.isNotEmpty() && state.selectedFields.size == state.diffs.size) R.string.metadata_preview_clear_all
                                else R.string.metadata_preview_select_all
                            )
                        )
                    }
                }
                state.diffs.forEach { diff ->
                    MetadataDiffRow(
                        book = book,
                        diff = diff,
                        selected = diff.field in state.selectedFields,
                        enabled = !state.applying,
                        onToggle = { onToggle(diff.field) }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onApply,
                enabled = state.selectedFields.isNotEmpty() && !state.applying
            ) {
                if (state.applying) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                }
                Text(stringResource(R.string.apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !state.applying) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun MetadataDiffRow(
    book: BookEntity,
    diff: MetadataDiff,
    selected: Boolean,
    enabled: Boolean,
    onToggle: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = selected, onCheckedChange = { onToggle() }, enabled = enabled)
                Text(
                    fieldLabel(diff.field),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (diff.field == MetadataField.COVER) {
                Row(
                    Modifier.padding(start = 48.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp)
                ) {
                    PreviewCover(
                        label = stringResource(R.string.metadata_preview_current),
                        modifier = Modifier
                    ) {
                        BookCoverImage(book.coverPath, book.title, Modifier.width(68.dp).height(96.dp), corner = 8.dp)
                    }
                    PreviewCover(
                        label = stringResource(R.string.metadata_preview_new),
                        modifier = Modifier
                    ) {
                        OnlineCoverImage(diff.remoteValue, book.title, Modifier.width(68.dp).height(96.dp), corner = 8.dp)
                    }
                }
            } else {
                Column(Modifier.padding(start = 48.dp)) {
                    val lines = if (diff.field == MetadataField.DESCRIPTION) 4 else 2
                    Text(
                        "${stringResource(R.string.metadata_preview_current)}: " +
                            (diff.currentValue ?: stringResource(R.string.metadata_preview_empty)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = lines,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${stringResource(R.string.metadata_preview_new)}: ${diff.remoteValue.orEmpty()}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = lines,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCover(label: String, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(4.dp))
        content()
    }
}

@Composable
private fun OnlineCoverImage(coverUrl: String?, title: String, modifier: Modifier, corner: Dp) {
    if (coverUrl.isNullOrBlank()) {
        BookCoverImage(null, title, modifier, corner)
        return
    }
    val context = LocalContext.current
    SubcomposeAsyncImage(
        model = ImageRequest.Builder(context).data(coverUrl).crossfade(true).build(),
        contentDescription = stringResource(R.string.book_cover_content_description, title),
        contentScale = ContentScale.Crop,
        modifier = modifier.clip(RoundedCornerShape(corner)),
        loading = { BookCoverImage(null, title, Modifier.fillMaxSize(), corner = 0.dp) },
        error = { BookCoverImage(null, title, Modifier.fillMaxSize(), corner = 0.dp) }
    )
}

@Composable
private fun fieldLabel(field: MetadataField): String = stringResource(
    when (field) {
        MetadataField.TITLE -> R.string.field_title
        MetadataField.AUTHOR -> R.string.field_author
        MetadataField.DESCRIPTION -> R.string.field_description
        MetadataField.GENRES -> R.string.field_genres
        MetadataField.SERIES -> R.string.field_series
        MetadataField.SERIES_INDEX -> R.string.field_series_index
        MetadataField.YEAR -> R.string.field_year
        MetadataField.PUBLISHER -> R.string.field_publisher
        MetadataField.ISBN -> R.string.metadata_field_isbn
        MetadataField.LANGUAGE -> R.string.field_language
        MetadataField.COVER -> R.string.metadata_field_cover
    }
)

@Composable
private fun sourceErrorText(error: SourceError): String {
    val prefix = error.source?.let { "${it.displayName}: " }.orEmpty()
    val detail = when (error.reason) {
        SourceFailure.OFFLINE -> stringResource(R.string.metadata_error_offline_detail)
        SourceFailure.TIMEOUT -> stringResource(R.string.metadata_error_timeout_detail)
        SourceFailure.RESTRICTED -> stringResource(
            R.string.metadata_error_restricted_detail,
            error.httpCode?.toString() ?: "403/429"
        )
        SourceFailure.NOT_FOUND -> stringResource(R.string.metadata_error_not_found_detail)
        SourceFailure.HTTP_ERROR -> stringResource(
            R.string.metadata_error_http_detail,
            error.httpCode?.toString() ?: "?"
        )
        SourceFailure.PARSE_ERROR -> stringResource(R.string.metadata_error_parse_detail)
        SourceFailure.UNSUPPORTED_URL -> stringResource(R.string.metadata_error_unsupported_detail)
        SourceFailure.DISABLED -> stringResource(R.string.metadata_error_disabled_detail)
        SourceFailure.NO_QUERY -> stringResource(R.string.metadata_error_no_query_detail)
    }
    return prefix + detail
}

private fun Float.formatNumber(): String =
    if (this == toLong().toFloat()) toLong().toString() else toString().trimEnd('0').trimEnd('.')
