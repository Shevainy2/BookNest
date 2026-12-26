package com.booknest.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.booknest.app.R
import com.booknest.app.data.local.BookEntity
import com.booknest.app.data.local.ReadingSessionEntity
import com.booknest.app.data.authorList
import com.booknest.app.data.genreList
import com.booknest.app.domain.ActivityDay
import com.booknest.app.domain.SessionSlice
import com.booknest.app.domain.StatsPeriod
import com.booknest.app.domain.StatisticsCalculator
import com.booknest.app.domain.model.STATUS_FINISHED
import com.booknest.app.domain.model.STATUS_READING
import com.booknest.app.domain.model.STATUS_WANT
import com.booknest.app.ui.components.BookNestTopBar
import com.booknest.app.ui.components.NestCard
import com.booknest.app.ui.components.PillTag
import com.booknest.app.ui.viewmodel.LibraryViewModel
import com.booknest.app.ui.viewmodel.SettingsViewModel
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun StatisticsScreen(
    libraryVm: LibraryViewModel,
    settingsVm: SettingsViewModel,
    onMenu: () -> Unit
) {
    val books by libraryVm.books.collectAsStateWithLifecycle()
    val sessions by libraryVm.sessions.collectAsStateWithLifecycle()
    var periodName by rememberSaveable { mutableStateOf(StatsPeriod.MONTH.name) }
    val period = StatsPeriod.entries.firstOrNull { it.name == periodName } ?: StatsPeriod.MONTH
    val calculator = remember { StatisticsCalculator() }
    val now = System.currentTimeMillis()
    val slices = remember(sessions) { sessions.map { SessionSlice(it.startedAt, it.durationSeconds) } }
    val totals = remember(slices, period, now) { calculator.compute(slices, period, now) }
    val allTotals = remember(slices, now) { calculator.compute(slices, StatsPeriod.ALL, now) }
    val finishedInPeriod = remember(books, period, now) { calculator.finishedCount(books.map { it.finishedAt }, period, now) }
    val today = remember(now) { Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate() }
    val streak = remember(allTotals, today) { calculator.readingStreak(allTotals.days, today) }
    val readCount = books.count { it.status == STATUS_FINISHED }
    val readingCount = books.count { it.status == STATUS_READING }
    val wantCount = books.count { it.status == STATUS_WANT }
    val rated = books.filter { it.rating > 0 }
    val averageRating = if (rated.isEmpty()) 0f else rated.sumOf { it.rating }.toFloat() / rated.size
    val locale = Locale.getDefault()
    val topGenres = remember(books, sessions) { topGenres(books, sessions) }
    val topAuthors = remember(books, sessions) { topAuthors(books, sessions) }
    val monthlyFinished = remember(books, today) { finishedByMonth(books, today, 6) }
    val lastSeven = remember(allTotals, today) { (6 downTo 0).map { offset -> today.minusDays(offset.toLong()) to (allTotals.days[today.minusDays(offset.toLong())] ?: 0L) } }

    Scaffold(
        topBar = { BookNestTopBar(title = stringResource(R.string.stats_title), onMenu = onMenu) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item("periods") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(StatsPeriod.entries) { item ->
                        PillTag(periodLabel(item), selected = item == period, onClick = { periodName = item.name })
                    }
                }
            }
            item("metrics") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(Icons.Rounded.MenuBook, stringResource(R.string.stats_total_books), books.size.toString(), stringResource(R.string.stats_total_subtitle), Modifier.weight(1f))
                        MetricCard(Icons.Rounded.CheckCircle, stringResource(R.string.stats_finished_for_period), finishedInPeriod.toString(), periodLabel(period), Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        MetricCard(Icons.Rounded.Schedule, stringResource(R.string.stats_reading_time), durationLabel(totals.totalSeconds), stringResource(R.string.stats_sessions_count, totals.sessionCount), Modifier.weight(1f))
                        MetricCard(Icons.Rounded.LocalFireDepartment, stringResource(R.string.stats_streak), pluralStringResource(R.plurals.days_count, streak, streak), stringResource(R.string.stats_avg_session, durationLabel(totals.averageSessionSeconds)), Modifier.weight(1f))
                    }
                }
            }
            item("statuses") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusCounter(stringResource(R.string.status_finished), readCount, Modifier.weight(1f))
                    StatusCounter(stringResource(R.string.status_reading), readingCount, Modifier.weight(1f))
                    StatusCounter(stringResource(R.string.status_want), wantCount, Modifier.weight(1f))
                }
            }
            item("calendar") {
                ActivityCalendar(today, totals.days, locale)
            }
            item("genres") {
                AnalyticsCard(stringResource(R.string.stats_top_genres)) {
                    if (topGenres.isEmpty()) Text(stringResource(R.string.stats_no_data), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val max = topGenres.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                    topGenres.forEach { (name, count) ->
                        ProgressStat(name, count.toFloat() / max, pluralStringResource(R.plurals.books_count, count, count))
                    }
                }
            }
            item("authors") {
                AnalyticsCard(stringResource(R.string.stats_top_authors)) {
                    if (topAuthors.isEmpty()) Text(stringResource(R.string.stats_no_data), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val max = topAuthors.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
                    topAuthors.forEach { (name, seconds) ->
                        ProgressStat(name, seconds.toFloat() / max, durationLabel(seconds))
                    }
                }
            }
            item("rating") {
                NestCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.tertiaryContainer, modifier = Modifier.size(46.dp)) {
                            Box(contentAlignment = Alignment.Center) { Icon(Icons.Rounded.Star, null, tint = MaterialTheme.colorScheme.tertiary) }
                        }
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(stringResource(R.string.stats_average_rating), style = MaterialTheme.typography.titleMedium)
                            Text(stringResource(R.string.stats_rated_books, rated.size), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            if (rated.isEmpty()) "—" else String.format(Locale.US, "%.1f", averageRating),
                            style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
            item("months") {
                AnalyticsCard(stringResource(R.string.stats_finished_by_month)) {
                    val max = monthlyFinished.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1
                    Row(Modifier.fillMaxWidth().height(150.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                        monthlyFinished.forEach { (month, count) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                                Text(count.toString(), style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    Modifier.width(18.dp).height((76 * count / max).coerceAtLeast(if (count > 0) 5 else 2).dp)
                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                                        .background(if (count > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(month.month.getDisplayName(TextStyle.SHORT, locale), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item("dynamics") {
                AnalyticsCard(stringResource(R.string.stats_activity_last_7_days)) {
                    val max = lastSeven.maxOfOrNull { it.second }?.coerceAtLeast(1L) ?: 1L
                    Row(Modifier.fillMaxWidth().height(118.dp).padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                        lastSeven.forEach { (date, seconds) ->
                            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                                if (seconds > 0) Text((seconds / 60).coerceAtLeast(1).toString(), style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.height(3.dp))
                                Box(
                                    Modifier.width(16.dp).height((66L * seconds / max).coerceAtLeast(if (seconds > 0) 4L else 2L).toInt().dp)
                                        .clip(RoundedCornerShape(topStart = 5.dp, topEnd = 5.dp))
                                        .background(if (seconds > 0) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun periodLabel(period: StatsPeriod): String = when (period) {
    StatsPeriod.DAY -> stringResource(R.string.period_day)
    StatsPeriod.WEEK -> stringResource(R.string.period_week)
    StatsPeriod.MONTH -> stringResource(R.string.period_month)
    StatsPeriod.YEAR -> stringResource(R.string.period_year)
    StatsPeriod.ALL -> stringResource(R.string.period_all)
}

@Composable
private fun durationLabel(seconds: Long): String {
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 -> stringResource(R.string.duration_hours_minutes, hours, minutes)
        minutes > 0 -> stringResource(R.string.duration_minutes, minutes)
        seconds > 0 -> stringResource(R.string.duration_seconds, seconds)
        else -> stringResource(R.string.duration_zero)
    }
}

@Composable
private fun MetricCard(icon: ImageVector, title: String, value: String, subtitle: String, modifier: Modifier = Modifier) {
    NestCard(modifier) {
        Column(Modifier.fillMaxWidth().padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(34.dp)) {
                    Box(contentAlignment = Alignment.Center) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp)) }
                }
                Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(value, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp), maxLines = 1)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
private fun StatusCounter(label: String, count: Int, modifier: Modifier = Modifier) {
    Surface(modifier, shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(Modifier.padding(vertical = 10.dp, horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(count.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

@Composable
private fun ActivityCalendar(today: LocalDate, days: Map<LocalDate, Long>, locale: Locale) {
    val calculator = remember { StatisticsCalculator() }
    val cells = remember(today) { calculator.monthWeeks(today) }
    val monthName = remember(today, locale) {
        today.format(DateTimeFormatter.ofPattern("LLLL yyyy", locale)).replaceFirstChar { it.titlecase(locale) }
    }
    NestCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.BarChart, null, tint = MaterialTheme.colorScheme.primary)
                Text(stringResource(R.string.stats_activity), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 8.dp).weight(1f))
                Text(monthName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth()) {
                for (i in 0 until 7) {
                    val day = java.time.DayOfWeek.of(i + 1).getDisplayName(TextStyle.NARROW, locale)
                    Text(day, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(4.dp))
            cells.chunked(7).forEach { week ->
                Row(Modifier.fillMaxWidth()) {
                    week.forEach { date ->
                        val seconds = if (date != null) days[date] ?: 0L else null
                        val alpha = when {
                            seconds == null || seconds <= 0L -> 0f
                            seconds < 600 -> 0.22f
                            seconds < 1800 -> 0.42f
                            seconds < 3600 -> 0.66f
                            else -> 0.92f
                        }
                        val isToday = date == today
                        Box(Modifier.weight(1f).padding(2.dp).aspectRatio(1f), contentAlignment = Alignment.Center) {
                            Box(
                                Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp))
                                    .background(if (alpha == 0f) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f) else MaterialTheme.colorScheme.primary.copy(alpha = alpha))
                                    .then(if (isToday) Modifier.border(1.6.dp, MaterialTheme.colorScheme.tertiary, RoundedCornerShape(8.dp)) else Modifier),
                                contentAlignment = Alignment.Center
                            ) {
                                if (date != null) {
                                    Text(
                                        date.dayOfMonth.toString(), style = MaterialTheme.typography.labelSmall,
                                        color = if (alpha > 0.55f) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.stats_less), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(0f, 0.22f, 0.42f, 0.66f, 0.92f).forEach { alpha ->
                    Box(Modifier.padding(start = 4.dp).size(12.dp).clip(RoundedCornerShape(3.dp)).background(if (alpha == 0f) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.primary.copy(alpha = alpha)))
                }
                Text(stringResource(R.string.stats_more), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp))
            }
        }
    }
}

@Composable
private fun AnalyticsCard(title: String, content: @Composable () -> Unit) {
    NestCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            content()
        }
    }
}

@Composable
private fun ProgressStat(label: String, fraction: Float, value: String) {
    Column(Modifier.padding(vertical = 5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(value, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Box(Modifier.fillMaxWidth().padding(top = 5.dp).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant)) {
            Box(Modifier.fillMaxWidth(fraction.coerceIn(0.03f, 1f)).height(6.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
        }
    }
}

private fun topGenres(books: List<BookEntity>, sessions: List<ReadingSessionEntity>): List<Pair<String, Int>> {
    val counts = mutableMapOf<String, Int>()
    for (book in books) {
        if (book.status == STATUS_WANT && book.progress <= 0f) continue
        for (genre in book.genreList()) {
            val name = genre.replaceFirstChar { it.titlecase() }
            counts[name] = (counts[name] ?: 0) + 1
        }
    }
    return counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(5).map { it.key to it.value }
}

private fun topAuthors(books: List<BookEntity>, sessions: List<ReadingSessionEntity>): List<Pair<String, Long>> {
    val bookById = books.associateBy { it.id }
    val secondsByAuthor = mutableMapOf<String, Long>()
    for (session in sessions) {
        val book = bookById[session.bookId] ?: continue
        val authors = book.authorList().ifEmpty { listOf("—") }
        for (author in authors) secondsByAuthor[author] = (secondsByAuthor[author] ?: 0L) + session.durationSeconds
    }
    if (secondsByAuthor.isEmpty()) {
        for (book in books.filter { it.status == STATUS_FINISHED || it.progress > 0f }) {
            for (author in book.authorList()) secondsByAuthor[author] = (secondsByAuthor[author] ?: 0L) + 1800L
        }
    }
    return secondsByAuthor.entries.sortedWith(compareByDescending<Map.Entry<String, Long>> { it.value }.thenBy { it.key }).take(5).map { it.key to it.value }
}

private fun finishedByMonth(books: List<BookEntity>, today: LocalDate, months: Int): List<Pair<YearMonth, Int>> {
    val zone = ZoneId.systemDefault()
    val list = (months - 1 downTo 0).map { offset -> YearMonth.from(today.minusMonths(offset.toLong())) }
    val counts = list.associateWith { 0 }.toMutableMap()
    for (book in books) {
        val finished = book.finishedAt ?: continue
        val ym = YearMonth.from(Instant.ofEpochMilli(finished).atZone(zone))
        if (ym in counts) counts[ym] = (counts[ym] ?: 0) + 1
    }
    return list.map { it to (counts[it] ?: 0) }
}
