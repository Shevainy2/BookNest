package com.booknest.app.domain.model

const val STATUS_WANT = "WANT_TO_READ"
const val STATUS_READING = "READING"
const val STATUS_FINISHED = "FINISHED"

val ReadingStatuses = listOf(STATUS_WANT, STATUS_READING, STATUS_FINISHED)

enum class AppLanguage(val tag: String) {
    RU("ru"), UK("uk"), EN("en");

    companion object {
        fun fromTag(tag: String): AppLanguage = entries.firstOrNull { it.tag == tag } ?: RU
    }
}

enum class LibrarySort(val storage: String) {
    TITLE("title"),
    AUTHOR("author"),
    ADDED("added"),
    LAST_OPENED("lastOpened"),
    PROGRESS("progress"),
    FILE_SIZE("size"),
    SERIES("series"),
    RATING("rating")
}

enum class LibraryFilter(val storage: String) {
    ALL("all"),
    READING("reading"),
    UNSTARTED("unstarted"),
    FINISHED("finished"),
    FAVORITE("favorite"),
    WANT("want")
}

enum class LibraryMode { GRID, LIST }

enum class PageTurnMode { CURL, SLIDE, SCROLL, NONE }

enum class TextAlignmentSetting { START, CENTER, JUSTIFY }

enum class SeasonalTheme(val storage: String, val emoji: String) {
    AUTO("auto", "❄"), SPRING("spring", "🌱"), SUMMER("summer", "☀"),
    AUTUMN("autumn", "🍂"), WINTER("winter", "❄"), NEW_YEAR("new_year", "🎄"),
    CHRISTMAS("christmas", "✨"), VALENTINE("valentine", "♥"), HALLOWEEN("halloween", "🎃")
}

enum class ShelfStyle(val storage: String) {
    CLASSIC("classic"), LIGHT("light"), DARK("dark"), GLASS("glass"), MINIMAL("minimal")
}

data class ReaderSettings(
    val fontFamily: String = "serif",
    val customFontId: String? = null,
    val fontSize: Float = 19f,
    val fontWeight: Int = 400,
    val lineHeight: Float = 1.6f,
    val letterSpacing: Float = 0f,
    val paragraphSpacing: Float = 10f,
    val paragraphIndent: Float = 24f,
    val textAlign: String = "justify",
    val margin: Float = 22f,
    val pageTheme: String = "cream",
    val customBg: String = "#F7F0E4",
    val customText: String = "#33251D",
    val textureIntensity: Float = 0.3f,
    val contrast: Float = 1f,
    val pageTurnMode: String = PageTurnMode.CURL.name,
    val animationSpeed: Float = 1f,
    val tapZonePreset: String = "balanced",
    val brightness: Float = 1f,
    val keepScreenOn: Boolean = true,
    /** Enables automatic word hyphenation. Off by default: on some Android 14 builds
     * hyphenation conflicts with justified text and disables justification. */
    val hyphenation: Boolean = false
)

data class CustomFont(val id: String, val displayName: String, val path: String)

data class PageThemePreset(
    val id: String,
    val name: String,
    val background: String,
    val foreground: String,
    val texture: String = "paper",
    val builtIn: Boolean = false
)

data class AppSettings(
    val language: String = "ru",
    val onboardingDone: Boolean = false,
    val themeMode: String = "system",
    val seasonalEnabled: Boolean = true,
    val seasonalTheme: String = SeasonalTheme.AUTO.storage,
    val decorationIntensity: Float = 0.65f,
    val libraryHeroImage: String? = null,
    /** Custom greeting on the library banner; null/blank means the built-in text. */
    val libraryHeroGreeting: String? = null,
    val libraryMode: String = LibraryMode.GRID.name,
    val sort: String = LibrarySort.LAST_OPENED.storage,
    val filter: String = LibraryFilter.ALL.storage,
    val shelfStyle: String = ShelfStyle.CLASSIC.storage,
    val reader: ReaderSettings = ReaderSettings(),
    val nightMode: Boolean = false,
    val nightScheduleEnabled: Boolean = false,
    val nightStartMinute: Int = 22 * 60,
    val nightEndMinute: Int = 7 * 60,
    val nightWarmth: Float = 0.35f,
    val customFonts: List<CustomFont> = emptyList(),
    val customThemes: List<PageThemePreset> = emptyList(),
    val showReaderClock: Boolean = true,
    val showReaderBattery: Boolean = true,
    val showReaderChapter: Boolean = true,
    val ttsSpeed: Float = 1f,
    val ttsPitch: Float = 1f,
    /** Extra silence inserted between spoken paragraphs. 0 keeps engine gaps minimal. */
    val ttsParagraphPauseMs: Int = 0,
    val ttsVoice: String? = null,
    /** "right" — progress left, transport controls right; "left" — the opposite. */
    val ttsHandedness: String = "right",
    val autoBackupEnabled: Boolean = false,
    val lastBackupAt: Long = 0L,
    /** SAF tree for managed book files; null keeps the private app folder. */
    val libraryFolderUri: String? = null,
    val syncFolderUri: String? = null,
    val syncBookFiles: Boolean = false,
    val dailyReminderEnabled: Boolean = false,
    val dailyReminderHour: Int = 20,
    /** One-time migration marker for typography defaults (justified, hyphenated text). */
    val typographyV2: Boolean = false
)

data class SmartRules(
    val genre: String = "",
    val minRating: Int = 0,
    val status: String? = null,
    val favoriteOnly: Boolean = false,
    val author: String = ""
)

data class ImportProgress(
    val active: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val title: String = "",
    val stage: String = ""
)

enum class ImportError {
    CORRUPTED, UNSUPPORTED, EMPTY, IO, UNKNOWN
}

sealed interface ImportResult {
    data class Success(val bookId: String, val title: String, val status: String = STATUS_WANT) : ImportResult
    data class Duplicate(val bookId: String, val title: String) : ImportResult
    data class Failure(val fileName: String, val error: ImportError, val detail: String = "") : ImportResult
    data class Cancelled(val fileName: String) : ImportResult
}

data class SyncConflict(
    val bookId: String,
    val title: String,
    val localProgress: Float,
    val remoteProgress: Float,
    val localUpdatedAt: Long,
    val remoteUpdatedAt: Long
)

enum class SyncResolution { KEEP_LOCAL, TAKE_REMOTE }

data class SyncOutcome(
    val added: Int = 0,
    val updated: Int = 0,
    val skipped: Int = 0,
    val conflicts: List<SyncConflict> = emptyList()
)

data class ReaderAnchor(
    val chapterIndex: Int = 0,
    val blockIndex: Int = 0,
    val charOffset: Int = 0
)
