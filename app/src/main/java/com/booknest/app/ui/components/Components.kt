package com.booknest.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.domain.model.ImportError
import com.booknest.app.domain.model.ImportProgress
import com.booknest.app.domain.model.ImportResult
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.domain.model.SeasonalTheme
import com.booknest.app.ui.theme.Cream
import com.booknest.app.ui.theme.Gold
import com.booknest.app.ui.theme.Plum
import com.booknest.app.ui.theme.PlumDeep
import com.booknest.app.ui.theme.seasonPalette
import java.io.File
import java.util.Locale
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun BookNestMark(modifier: Modifier = Modifier, tint: Color = Color.White, gold: Color = Gold) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawCircle(brush = Brush.radialGradient(listOf(tint.copy(alpha = 0.26f), Color.Transparent)), radius = size.minDimension * 0.58f)
            drawCircle(gold.copy(alpha = 0.85f), radius = size.minDimension * 0.085f, center = Offset(size.width * 0.72f, size.height * 0.26f))
        }
        Icon(
            imageVector = Icons.Rounded.AutoStories,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.fillMaxSize(0.62f)
        )
    }
}

@Composable
fun CozyBanner(
    season: SeasonalTheme,
    intensity: Float,
    modifier: Modifier = Modifier,
    heroImagePath: String? = null,
    content: @Composable BoxScope.() -> Unit = {}
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.4f
    val palette = seasonPalette(season, dark)
    val endColor = MaterialTheme.colorScheme.background
    Box(modifier = modifier) {
        if (heroImagePath != null && File(heroImagePath).exists()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(File(heroImagePath)).crossfade(true).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
            Box(Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to palette.skyTop.copy(alpha = 0.35f),
                    0.55f to Color.Transparent,
                    1f to endColor
                )
            ))
        } else {
            Canvas(Modifier.matchParentSize()) {
                drawRect(Brush.verticalGradient(listOf(palette.skyTop, palette.skyBottom)))
                if (intensity <= 0.001f) return@Canvas
                val seed = season.ordinal * 7919 + 17
                val random = Random(seed)
                // Soft lantern glow / moon.
                val moonCenter = Offset(size.width * 0.8f, size.height * 0.27f)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(palette.glow.copy(alpha = 0.34f * intensity), palette.glow.copy(alpha = 0.08f), Color.Transparent),
                        center = moonCenter, radius = size.minDimension * 0.36f
                    ),
                    radius = size.minDimension * 0.36f, center = moonCenter
                )
                drawCircle(palette.glow.copy(alpha = 0.88f), radius = size.minDimension * 0.047f, center = moonCenter)
                drawCircle(palette.skyTop.copy(alpha = 0.58f), radius = size.minDimension * 0.041f, center = Offset(moonCenter.x + 8f, moonCenter.y - 7f))

                if (season in listOf(SeasonalTheme.WINTER, SeasonalTheme.NEW_YEAR, SeasonalTheme.CHRISTMAS, SeasonalTheme.AUTO)) {
                    repeat((44 * intensity).toInt().coerceAtLeast(8)) {
                        val p = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height * 0.72f)
                        drawCircle(Color.White.copy(alpha = 0.25f + random.nextFloat() * 0.55f), radius = 1f + random.nextFloat() * 2.4f, center = p)
                    }
                } else if (season in listOf(SeasonalTheme.SPRING, SeasonalTheme.SUMMER)) {
                    repeat((36 * intensity).toInt().coerceAtLeast(8)) {
                        val p = Offset(random.nextFloat() * size.width, random.nextFloat() * size.height * 0.55f)
                        drawCircle(palette.ornament.copy(alpha = 0.2f + random.nextFloat() * 0.45f), radius = 1f + random.nextFloat() * 1.8f, center = p)
                    }
                }

                // Distant snowy / warm hills.
                val hillColor = when (season) {
                    SeasonalTheme.SPRING -> Color(0xFF4D5961)
                    SeasonalTheme.SUMMER -> Color(0xFF2F3D4B)
                    SeasonalTheme.AUTUMN -> Color(0xFF49353A)
                    else -> Color(0xFF27223F)
                }
                val hill = Path().apply {
                    moveTo(0f, size.height * 0.77f)
                    cubicTo(size.width * 0.2f, size.height * 0.68f, size.width * 0.35f, size.height * 0.79f, size.width * 0.55f, size.height * 0.74f)
                    cubicTo(size.width * 0.72f, size.height * 0.69f, size.width * 0.86f, size.height * 0.79f, size.width, size.height * 0.73f)
                    lineTo(size.width, size.height)
                    lineTo(0f, size.height)
                    close()
                }
                drawPath(hill, hillColor.copy(alpha = 0.92f))

                // Small cosy houses with warm windows and snow-laden roofs.
                val baseY = size.height * 0.86f
                drawCabin(Offset(size.width * 0.17f, baseY), size.height * 0.2f, palette, snow = season in listOf(SeasonalTheme.WINTER, SeasonalTheme.NEW_YEAR, SeasonalTheme.CHRISTMAS, SeasonalTheme.AUTO))
                drawCabin(Offset(size.width * 0.32f, baseY + 4f), size.height * 0.155f, palette, snow = season in listOf(SeasonalTheme.WINTER, SeasonalTheme.NEW_YEAR, SeasonalTheme.CHRISTMAS, SeasonalTheme.AUTO))
                drawCabin(Offset(size.width * 0.55f, baseY + 2f), size.height * 0.185f, palette, snow = season in listOf(SeasonalTheme.WINTER, SeasonalTheme.NEW_YEAR, SeasonalTheme.CHRISTMAS, SeasonalTheme.AUTO))
                drawCabin(Offset(size.width * 0.67f, baseY + 9f), size.height * 0.13f, palette, snow = false)

                // Fir silhouettes at the edges.
                drawPine(Offset(size.width * 0.06f, size.height * 0.92f), size.height * 0.28f, Color(0xFF141B2A), palette)
                drawPine(Offset(size.width * 0.94f, size.height * 0.93f), size.height * 0.32f, Color(0xFF131B29), palette)
                drawPine(Offset(size.width * 0.85f, size.height * 0.97f), size.height * 0.2f, Color(0xFF172031), palette)

                // String lights across the sky, very subtle.
                if (intensity > 0.25f) {
                    val count = 11
                    for (i in 0 until count) {
                        val t = i / (count - 1f)
                        val x = size.width * (0.04f + t * 0.92f)
                        val y = size.height * 0.12f + sin(t * Math.PI.toFloat() * 2.2f) * size.height * 0.045f + size.height * 0.035f
                        drawCircle(palette.glow.copy(alpha = 0.12f * intensity), radius = 7f, center = Offset(x, y))
                        drawCircle(palette.ornament.copy(alpha = 0.55f * intensity), radius = 2.1f, center = Offset(x, y))
                    }
                }
                when (season) {
                    SeasonalTheme.VALENTINE, SeasonalTheme.AUTUMN -> repeat((10 * intensity).toInt().coerceAtLeast(2)) {
                        val x = random.nextFloat() * size.width
                        val y = size.height * (0.2f + random.nextFloat() * 0.48f)
                        drawLeaf(Offset(x, y), palette.ornament.copy(alpha = 0.18f + random.nextFloat() * 0.3f), if (season == SeasonalTheme.VALENTINE) 5f else 7f)
                    }
                    SeasonalTheme.HALLOWEEN -> {
                        repeat(4) {
                            val x = size.width * (0.2f + random.nextFloat() * 0.65f)
                            val y = size.height * (0.18f + random.nextFloat() * 0.2f)
                            drawCircle(palette.glow.copy(alpha = 0.22f * intensity), 9f, Offset(x, y))
                        }
                    }
                    else -> {}
                }
                // Snow / sparkle drift near the bottom for winter.
                if (season in listOf(SeasonalTheme.WINTER, SeasonalTheme.NEW_YEAR, SeasonalTheme.CHRISTMAS, SeasonalTheme.AUTO)) {
                    repeat((24 * intensity).toInt().coerceAtLeast(6)) {
                        val x = random.nextFloat() * size.width
                        val y = size.height * (0.2f + random.nextFloat() * 0.67f)
                        drawCircle(Color.White.copy(alpha = 0.3f + random.nextFloat() * 0.5f), radius = 1.2f + random.nextFloat() * 2.2f, center = Offset(x, y))
                    }
                }
            }
            Box(Modifier.matchParentSize().background(
                Brush.verticalGradient(
                    0f to Color.Transparent,
                    0.68f to Color.Transparent,
                    0.9f to endColor.copy(alpha = 0.65f),
                    1f to endColor
                )
            ))
        }
        content()
    }
}

private fun DrawScope.drawCabin(base: Offset, height: Float, palette: com.booknest.app.ui.theme.SeasonPalette, snow: Boolean) {
    val w = height * 1.25f
    val bodyTop = base.y - height * 0.58f
    drawRoundRect(Color(0xFF3A2D3A), Offset(base.x, bodyTop), Size(w, height * 0.58f), CornerRadius(2f))
    val roof = Path().apply {
        moveTo(base.x - w * 0.12f, bodyTop)
        lineTo(base.x + w * 0.5f, base.y - height)
        lineTo(base.x + w * 1.12f, bodyTop)
        close()
    }
    drawPath(roof, Color(0xFF493544))
    if (snow) {
        val cap = Path().apply {
            moveTo(base.x - w * 0.08f, bodyTop)
            lineTo(base.x + w * 0.5f, base.y - height)
            lineTo(base.x + w * 1.08f, bodyTop)
            lineTo(base.x + w * 0.92f, bodyTop + height * 0.04f)
            lineTo(base.x + w * 0.5f, base.y - height * 0.88f)
            lineTo(base.x + w * 0.08f, bodyTop + height * 0.04f)
            close()
        }
        drawPath(cap, palette.ornament.copy(alpha = 0.8f))
    }
    val winSize = w * 0.22f
    val windowCenter = Offset(base.x + w * 0.5f, bodyTop + height * 0.25f)
    drawCircle(palette.glow.copy(alpha = 0.18f), radius = winSize * 1.4f, center = windowCenter)
    drawRoundRect(palette.glow, Offset(windowCenter.x - winSize / 2, windowCenter.y - winSize / 2), Size(winSize, winSize), CornerRadius(2f))
    drawLine(palette.skyTop.copy(alpha = 0.65f), Offset(windowCenter.x, windowCenter.y - winSize / 2), Offset(windowCenter.x, windowCenter.y + winSize / 2), 1.4f)
    drawLine(palette.skyTop.copy(alpha = 0.65f), Offset(windowCenter.x - winSize / 2, windowCenter.y), Offset(windowCenter.x + winSize / 2, windowCenter.y), 1.4f)
    // Chimney
    drawRect(Color(0xFF3A2D3A), Offset(base.x + w * 0.68f, base.y - height * 0.96f), Size(w * 0.13f, height * 0.27f))
}

private fun DrawScope.drawPine(base: Offset, height: Float, color: Color, palette: com.booknest.app.ui.theme.SeasonPalette) {
    val trunkW = height * 0.08f
    drawRect(Color(0xFF2C2225), Offset(base.x - trunkW / 2, base.y - height * 0.2f), Size(trunkW, height * 0.2f))
    for (tier in 0..3) {
        val topY = base.y - height + tier * height * 0.18f
        val bottomY = base.y - height * 0.16f - (3 - tier) * height * 0.055f
        val half = height * (0.13f + tier * 0.055f)
        val path = Path().apply {
            moveTo(base.x, topY)
            lineTo(base.x - half, bottomY)
            lineTo(base.x + half, bottomY)
            close()
        }
        drawPath(path, color)
        if (tier == 0) {
            val snow = Path().apply {
                moveTo(base.x, topY)
                lineTo(base.x - half * 0.38f, topY + (bottomY - topY) * 0.4f)
                lineTo(base.x, topY + (bottomY - topY) * 0.57f)
                lineTo(base.x + half * 0.38f, topY + (bottomY - topY) * 0.4f)
                close()
            }
            drawPath(snow, palette.ornament.copy(alpha = 0.72f))
        }
    }
}

private fun DrawScope.drawLeaf(center: Offset, color: Color, size: Float) {
    val path = Path().apply {
        moveTo(center.x, center.y - size)
        quadraticTo(center.x + size * 1.2f, center.y - size * 0.1f, center.x, center.y + size)
        quadraticTo(center.x - size * 1.2f, center.y - size * 0.1f, center.x, center.y - size)
        close()
    }
    drawPath(path, color)
}

private fun Color.luminance(): Float = (0.299f * red + 0.587f * green + 0.114f * blue)

@Composable
fun BookCoverImage(
    coverPath: String?,
    title: String,
    modifier: Modifier = Modifier,
    corner: Dp = 12.dp,
    contentScale: ContentScale = ContentScale.Crop
) {
    val context = LocalContext.current
    val shape = RoundedCornerShape(corner)
    Box(modifier = modifier.clip(shape).background(MaterialTheme.colorScheme.primaryContainer)) {
        val file = coverPath?.let { File(it) }
        if (file != null && file.exists()) {
            AsyncImage(
                model = ImageRequest.Builder(context).data(file).crossfade(180).build(),
                contentDescription = stringResource(R.string.book_cover_content_description, title),
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Box(
                Modifier.fillMaxSize().background(Brush.linearGradient(listOf(PlumDeep, Plum, Gold))),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(12.dp)) {
                    BookNestMark(Modifier.size(36.dp), tint = Color.White)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        title, color = Color.White, style = MaterialTheme.typography.titleSmall,
                        textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun RatingStars(
    rating: Int,
    modifier: Modifier = Modifier,
    starSize: Dp = 22.dp,
    onRatingChange: ((Int) -> Unit)? = null
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        for (index in 1..5) {
            val filled = index <= rating
            val tint = if (filled) Gold else MaterialTheme.colorScheme.outline
            if (onRatingChange != null) {
                IconButton(onClick = { onRatingChange(if (rating == index) 0 else index) }, modifier = Modifier.size(starSize + 18.dp)) {
                    Icon(
                        if (filled) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = stringResource(R.string.rating_star_description, index),
                        tint = tint, modifier = Modifier.size(starSize)
                    )
                }
            } else {
                Icon(
                    if (filled) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = null, tint = tint, modifier = Modifier.size(starSize)
                )
            }
        }
    }
}

@Composable
fun NestCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val shape = RoundedCornerShape(24.dp)
    Card(
        modifier = if (onClick != null) modifier.clickable(onClick = onClick) else modifier,
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) { content() }
}

@Composable
fun PillTag(
    text: String,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    leading: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = modifier.then(if (onClick != null) Modifier.clickable(role = Role.Tab, onClick = onClick) else Modifier)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (leading != null) Icon(leading, null, tint = fg, modifier = Modifier.size(16.dp))
            Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) {
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    secondaryText: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(78.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (actionText != null && onAction != null) {
            Spacer(Modifier.height(18.dp))
            Button(onClick = onAction) { Text(actionText) }
        }
        if (secondaryText != null && onSecondary != null) {
            TextButton(onClick = onSecondary) { Text(secondaryText) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BookNestTopBar(
    title: String,
    onMenu: (() -> Unit)? = null,
    navigationIcon: (@Composable () -> Unit)? = null,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (subtitle != null) {
                    Text(subtitle, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        },
        navigationIcon = {
            if (navigationIcon != null) navigationIcon()
            else if (onMenu != null) IconButton(onClick = onMenu) {
                Icon(Icons.Rounded.Menu, stringResource(R.string.menu_open))
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
    )
}

@Composable
fun statusLabel(status: String): String = when (status) {
    STATUS_READING -> stringResource(R.string.status_reading)
    STATUS_FINISHED -> stringResource(R.string.status_finished)
    else -> stringResource(R.string.status_want)
}

@Composable
fun ImportError.label(): String = when (this) {
    ImportError.CORRUPTED -> stringResource(R.string.import_error_corrupted)
    ImportError.UNSUPPORTED -> stringResource(R.string.import_error_unsupported)
    ImportError.EMPTY -> stringResource(R.string.import_error_empty)
    ImportError.IO -> stringResource(R.string.import_error_io)
    ImportError.UNKNOWN -> stringResource(R.string.import_error_unknown)
}

@Composable
fun ImportOverlay(
    progress: ImportProgress,
    onCancel: () -> Unit,
    resultsVisible: Boolean,
    results: List<ImportResult>,
    onDismissResults: () -> Unit,
    onOpenBook: ((String) -> Unit)? = null
) {
    if (progress.active) {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = { TextButton(onClick = onCancel) { Text(stringResource(R.string.cancel)) } },
            title = { Text(stringResource(R.string.import_in_progress)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (progress.total > 0) {
                        LinearProgressIndicator(
                            progress = { progress.current.toFloat() / progress.total },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(stringResource(R.string.import_count, progress.current, progress.total), style = MaterialTheme.typography.labelLarge)
                    } else CircularProgressIndicator(Modifier.size(32.dp))
                    if (progress.title.isNotBlank()) Text(progress.title, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        when (progress.stage) {
                            "copying" -> stringResource(R.string.import_stage_copying)
                            "parsing" -> stringResource(R.string.import_stage_parsing)
                            "saving" -> stringResource(R.string.import_stage_saving)
                            "scanning" -> stringResource(R.string.import_stage_scanning)
                            else -> stringResource(R.string.import_stage_waiting)
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        )
    }
    if (resultsVisible && results.isNotEmpty()) {
        val success = results.filterIsInstance<ImportResult.Success>()
        val duplicates = results.filterIsInstance<ImportResult.Duplicate>()
        val failures = results.filterIsInstance<ImportResult.Failure>()
        AlertDialog(
            onDismissRequest = onDismissResults,
            confirmButton = { Button(onClick = onDismissResults) { Text(stringResource(R.string.done)) } },
            title = { Text(stringResource(R.string.import_finished)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.import_summary, success.size, duplicates.size, failures.size), fontWeight = FontWeight.SemiBold)
                    if (success.isNotEmpty()) {
                        Text(stringResource(R.string.import_added), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        success.take(6).forEach { item ->
                            Text(
                                "• ${item.title} — ${stringResource(R.string.import_added_to_category, statusLabel(item.status))}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = if (onOpenBook != null) Modifier.clickable { onOpenBook(item.bookId) } else Modifier
                            )
                        }
                    }
                    if (duplicates.isNotEmpty()) {
                        Text(stringResource(R.string.import_duplicates), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.tertiary)
                        duplicates.take(4).forEach { item ->
                            Text("• ${item.title}", style = MaterialTheme.typography.bodyMedium,
                                modifier = if (onOpenBook != null) Modifier.clickable { onOpenBook(item.bookId) } else Modifier)
                        }
                    }
                    if (failures.isNotEmpty()) {
                        Text(stringResource(R.string.import_failed), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
                        failures.take(6).forEach { item ->
                            Text("• ${item.fileName.ifBlank { stringResource(R.string.unknown_file) }} — ${item.error.label()}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        )
    }
}

fun formatBytes(bytes: Long, locale: Locale = Locale.getDefault()): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(locale, "%.1f KB", kb)
    val mb = kb / 1024.0
    return String.format(locale, "%.1f MB", mb)
}

fun statusColor(status: String): Color = when (status) {
    STATUS_READING -> Plum
    STATUS_FINISHED -> Color(0xFF537A59)
    else -> Color(0xFF9A7736)
}
