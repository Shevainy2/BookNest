package com.booknest.app.tts

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.booknest.app.MainActivity
import com.booknest.app.R
import com.booknest.app.data.repository.LibraryRepository
import com.booknest.app.domain.model.ReaderAnchor
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.sqrt

@AndroidEntryPoint
class TtsService : Service(), TextToSpeech.OnInitListener {
    @Inject lateinit var repository: LibraryRepository

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingStart = false
    private var foregroundStarted = false
    private var currentIndex = 0
    private var currentUtterance = ""
    /** Paragraphs already queued after the current one, in reading order. */
    private val queuedParagraphUtterances = mutableMapOf<Int, String>()
    private val validParagraphUtterances = mutableMapOf<String, Int>()
    private val utteranceStartTimes = mutableMapOf<String, Long>()
    private var lastQueuedParagraphIndex = -1
    private var pendingTransition: Runnable? = null
    private var shortRetryIndex = -1
    private var shortRetryCount = 0
    private var generation = 0
    private var pausedByFocus = false
    private var pendingVoice: String? = null
    private var languageWarning: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val progressMutex = Mutex()
    private val progressVersion = AtomicLong(0)
    private val persistedProgressVersion = AtomicLong(0)
    private var audioFocusRequest: AudioFocusRequest? = null
    private var sleepRunnable: Runnable? = null
    private var sleepSensorManager: SensorManager? = null
    private var sleepTotalMinutes = 0
    private var sleepGravity = FloatArray(3)
    private var sleepGravityReady = false
    private var sleepLastMotionResetAt = 0L
    private var sleepSensorListener: SensorEventListener? = null
    private var stallWatchdog: Runnable? = null
    private var activeVoiceFallbackTried = false
    private var noisyRegistered = false
    private var mediaSession: MediaSession? = null
    private var coverCachePath: String? = null
    private var coverCache: Bitmap? = null

    private val sleepMotionListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (sleepTotalMinutes <= 0) return
            val values = event.values
            if (!sleepGravityReady) {
                sleepGravity[0] = values[0]; sleepGravity[1] = values[1]; sleepGravity[2] = values[2]
                sleepGravityReady = true
                return
            }
            // Low-pass gravity, then look at linear acceleration. Tiny hand jitter is ignored;
            // picking the phone up / turning it over resets the countdown to the chosen time.
            val alpha = 0.8f
            sleepGravity[0] = alpha * sleepGravity[0] + (1f - alpha) * values[0]
            sleepGravity[1] = alpha * sleepGravity[1] + (1f - alpha) * values[1]
            sleepGravity[2] = alpha * sleepGravity[2] + (1f - alpha) * values[2]
            val lx = values[0] - sleepGravity[0]
            val ly = values[1] - sleepGravity[1]
            val lz = values[2] - sleepGravity[2]
            val linear = sqrt(lx * lx + ly * ly + lz * lz)
            val now = SystemClock.elapsedRealtime()
            if (linear > 1.4f && now - sleepLastMotionResetAt > 1500L) {
                sleepLastMotionResetAt = now
                resetSleepTimerAfterMovement()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY && TtsController.state.value.isPlaying) {
                pauseInternal(bySystem = true)
            }
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedByFocus = false
                if (TtsController.state.value.isPlaying) pauseInternal(bySystem = true)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                if (TtsController.state.value.isPlaying) {
                    pausedByFocus = true
                    pauseInternal(bySystem = true)
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (pausedByFocus) {
                    pausedByFocus = false
                    resumeInternal()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createChannel()
        mediaSession = MediaSession(this, "BookNestTts").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    if (TtsController.state.value.bookId != null) resumeInternal()
                }
                override fun onPause() {
                    val state = TtsController.state.value
                    if (state.isPlaying || state.isPreparing) pauseInternal(bySystem = false)
                }
                override fun onSkipToNext() = nextParagraph()
                override fun onSkipToPrevious() = previousParagraph()
                override fun onStop() {
                    if (TtsController.state.value.bookId != null) stopPlayback()
                }
            }, mainHandler)
        }
        initTts()
        ContextCompat.registerReceiver(
            this, noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        noisyRegistered = true
    }

    private fun initTts() {
        if (tts != null) return
        ttsReady = false
        tts = TextToSpeech(this, this)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onInit(status: Int) {
        if (status != TextToSpeech.SUCCESS) {
            ttsReady = false
            runCatching { tts?.shutdown() }
            tts = null
            fail(getString(R.string.tts_init_error))
            return
        }
        ttsReady = true
        val engine = tts ?: return
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                val startedAt = System.currentTimeMillis()
                mainHandler.post {
                    val index = utteranceId?.let { validParagraphUtterances[it] } ?: return@post
                    if (index !in currentParagraphs.indices) return@post
                    currentIndex = index
                    currentUtterance = utteranceId
                    utteranceStartTimes[utteranceId] = startedAt
                    queuedParagraphUtterances.remove(index)
                    val paragraph = currentParagraphs[index]
                    Log.d(TAG, "onStart $utteranceId index=$index voice=${TtsController.state.value.selectedVoice}")
                    TtsController.set {
                        it.copy(
                            paragraphIndex = index,
                            chapterIndex = paragraph.chapterIndex,
                            blockIndex = paragraph.blockIndex,
                            isPreparing = false, error = null
                        )
                    }
                    updateNotification()
                    scheduleStallWatchdog(utteranceId, index)
                    queueLookahead()
                }
            }

            override fun onDone(utteranceId: String?) {
                val doneAt = System.currentTimeMillis()
                mainHandler.post {
                    if (utteranceId == null || utteranceId != currentUtterance ||
                        !TtsController.state.value.isPlaying
                    ) return@post
                    val index = validParagraphUtterances.remove(utteranceId) ?: return@post
                    cancelStallWatchdog()
                    val playedMs = utteranceStartTimes.remove(utteranceId)
                        ?.let { doneAt - it } ?: Long.MAX_VALUE
                    Log.d(TAG, "onDone $utteranceId index=$index playedMs=$playedMs")
                    // Some voice packs report onStart and then onDone almost immediately for a
                    // very short first utterance, without producing audible speech. Retrying the
                    // same short fragment after a tiny pause restores it.
                    if (playedMs in 0 until SHORT_COMPLETION_THRESHOLD_MS &&
                        shortRetryIndex == index &&
                        shortRetryCount < MAX_SHORT_COMPLETION_RETRIES &&
                        TtsText.isSingleWordWithEllipsis(currentParagraphs.getOrNull(index)?.text.orEmpty())
                    ) {
                        shortRetryCount++
                        Log.d(TAG, "short completion index=$index playedMs=$playedMs retry=$shortRetryCount")
                        tts?.stop()
                        clearQueuedParagraphs()
                        scheduleSpeakCurrentAfter(SHORT_COMPLETION_RETRY_DELAY_MS)
                        return@post
                    }
                    shortRetryCount = 0
                    val next = index + 1
                    if (next >= currentParagraphs.size) {
                        persistProgressNow(index, progressOverride = 1f)
                        TtsController.set {
                            it.copy(
                                isPlaying = false, isPaused = false, isPreparing = false, sleepAt = null,
                                completionToken = it.completionToken + 1
                            )
                        }
                        cancelSleepTimer()
                        updateNotification()
                        return@post
                    }
                    val queuedId = queuedParagraphUtterances.remove(next)
                    if (queuedId != null) {
                        // The next paragraph (and an optional silent pause before it) was queued
                        // while this one was playing. Promote it now; its onStart will update the
                        // visible paragraph. No second speak() means no synthesis round-trip.
                        currentIndex = next
                        currentUtterance = queuedId
                        val paragraph = currentParagraphs[next]
                        TtsController.set {
                            it.copy(
                                paragraphIndex = next,
                                chapterIndex = paragraph.chapterIndex,
                                blockIndex = paragraph.blockIndex,
                                isPreparing = true, error = null
                            )
                        }
                        // Commit the completed paragraph before the next one starts. This write
                        // is synchronous so a crash right after a paragraph cannot roll the
                        // reading position back to the paragraph's beginning.
                        persistProgressNow(next)
                        updateNotification()
                        scheduleStartTimeout(queuedId)
                        queueLookahead()
                    } else {
                        currentIndex = next
                        persistProgressNow(next)
                        val delayMs = TtsController.state.value.paragraphPauseMs
                            .coerceIn(0, MAX_PARAGRAPH_PAUSE_MS).toLong()
                        if (delayMs > 0) scheduleSpeakCurrentAfter(delayMs)
                        else speakCurrent(persistPosition = false)
                    }
                }
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { onError(utteranceId, TextToSpeech.ERROR) }

            override fun onError(utteranceId: String?, errorCode: Int) {
                mainHandler.post {
                    if (utteranceId == null) return@post
                    if (utteranceId != currentUtterance && utteranceId !in validParagraphUtterances) return@post
                    Log.d(TAG, "onError $utteranceId code=$errorCode")
                    persistProgressNow(currentIndex)
                    TtsController.set { it.copy(isPlaying = false, isPaused = true, isPreparing = false, error = getString(R.string.tts_playback_error)) }
                    updateNotification()
                }
            }
        })
        configureForBook()
        if (pendingStart && TtsController.state.value.bookId != null && currentParagraphs.isNotEmpty()) {
            pendingStart = false
            speakCurrent()
        }
    }

    /**
     * Applies book-language, media audio routing and an installed voice. Without this the
     * engine keeps its previous/default language and may use accessibility routing, which on
     * some devices is inaudible even while onStart/onDone callbacks advance normally.
     */
    private fun configureForBook() {
        val engine = tts ?: return
        engine.setAudioAttributes(mediaSpeechAttributes())
        val locale = parseLocale(currentLanguageTag)
        val result = runCatching { engine.setLanguage(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        languageWarning = if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            getString(R.string.tts_language_unavailable, locale.getDisplayLanguage(Locale.getDefault()))
        } else null
        if (languageWarning != null && locale != Locale.getDefault()) {
            runCatching { engine.setLanguage(Locale.getDefault()) }
        }
        loadVoices()
        val requested = pendingVoice
        if (requested != null && selectVoice(requested, allowFallback = false)) {
            // The reader explicitly chose this voice.
        } else {
            // Trust the engine's own default voice for the book language. Picking an arbitrary
            // "offline" voice by name can select a voice pack that is listed but unusable on
            // this device; the engine default is the voice setLanguage() was tested with.
            val engineVoice = runCatching { engine.voice }.getOrNull()
            if (engineVoice != null && engineVoice.locale.language.equals(locale.language, ignoreCase = true) &&
                !isProblematicVoice(engineVoice.name)
            ) {
                TtsController.set { it.copy(selectedVoice = engineVoice.name) }
            } else {
                chooseDefaultVoice(locale)
            }
        }
        Log.d(TAG, "configure language=${locale.toLanguageTag()} result=$result selected=${TtsController.state.value.selectedVoice}")
    }

    private fun mediaSpeechAttributes(): AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private fun loadVoices() {
        val engine = tts ?: return
        val targetLanguage = parseLocale(currentLanguageTag).language
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
            .map { TtsVoiceInfo(it.name, it.locale.toLanguageTag()) }
            .sortedWith(
                compareBy<TtsVoiceInfo> { it.locale.substringBefore('-') != targetLanguage }
                    .thenBy { it.locale.substringBefore('-') != Locale.getDefault().language }
                    .thenBy { it.name }
            )
        TtsController.set { it.copy(voices = voices) }
    }

    private fun isProblematicVoice(name: String): Boolean {
        val lower = name.lowercase(Locale.ROOT)
        return lower.contains("embedded") || lower.contains("lstm")
    }

    private fun voiceRank(voice: Voice): Int {
        val name = voice.name.lowercase(Locale.ROOT)
        return when {
            // Server/network voices are the safest fallback on engines (notably Google TTS)
            // whose advertised local/embedded voices may exist as entries but lack a usable
            // on-device synthesizer.
            name.contains("server") || name.contains("network") -> 0
            name.contains("embedded") || name.contains("lstm") -> 3
            name.contains("local") -> 2
            else -> 1
        }
    }

    private fun chooseDefaultVoice(locale: Locale, excludeName: String? = null) {
        val engine = tts ?: return
        val voices = runCatching { engine.voices }.getOrNull().orEmpty()
        val matching = voices.filter {
            it.locale.language.equals(locale.language, ignoreCase = true) && it.name != excludeName
        }
        val candidates = (matching.ifEmpty { voices.filter { it.name != excludeName }.toList() })
        val best = candidates.sortedWith(compareBy<Voice> { voiceRank(it) }.thenByDescending { it.quality }).firstOrNull()
        if (best != null) {
            runCatching { engine.voice = best }
            TtsController.set { it.copy(selectedVoice = best.name) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action ?: return START_NOT_STICKY
        if (action == ACTION_STOP) {
            stopPlayback()
            return START_NOT_STICKY
        }
        ensureForeground()
        when (action) {
            ACTION_START -> {
                activeVoiceFallbackTried = false
                currentIndex = intent.getIntExtra(EXTRA_INDEX, 0).coerceIn(0, max(0, currentParagraphs.size - 1))
                pendingVoice = intent.getStringExtra(EXTRA_VOICE)
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1f)
                val pitch = intent.getFloatExtra(EXTRA_PITCH, 1f)
                val paragraphPause = intent.getIntExtra(
                    EXTRA_PARAGRAPH_PAUSE, TtsController.state.value.paragraphPauseMs
                ).coerceIn(0, MAX_PARAGRAPH_PAUSE_MS)
                TtsController.set {
                    it.copy(
                        isPlaying = true, isPaused = false, isPreparing = true,
                        speed = speed, pitch = pitch, paragraphPauseMs = paragraphPause, error = null
                    )
                }
                if (ttsReady) {
                    configureForBook()
                    speakCurrent()
                } else {
                    pendingStart = true
                    initTts()
                }
            }
            ACTION_PAUSE -> pauseInternal(bySystem = false)
            ACTION_RESUME -> resumeInternal()
            ACTION_NEXT -> nextParagraph()
            ACTION_PREV -> previousParagraph()
            ACTION_REFRESH -> updateNotification()
            ACTION_SET_VOICE -> {
                activeVoiceFallbackTried = false
                pendingVoice = intent.getStringExtra(EXTRA_VOICE)
                if (ttsReady) {
                    selectVoice(pendingVoice)
                    if (TtsController.state.value.isPlaying) speakCurrent()
                }
            }
            ACTION_SET_SPEED -> {
                val speed = intent.getFloatExtra(EXTRA_SPEED, 1f).coerceIn(0.5f, 2.5f)
                TtsController.set { it.copy(speed = speed) }
                if (TtsController.state.value.isPlaying) speakCurrent()
            }
            ACTION_SET_PITCH -> {
                val pitch = intent.getFloatExtra(EXTRA_PITCH, 1f).coerceIn(0.5f, 2f)
                TtsController.set { it.copy(pitch = pitch) }
                if (TtsController.state.value.isPlaying) speakCurrent()
            }
            ACTION_SET_PAUSE -> {
                val pauseMs = intent.getIntExtra(EXTRA_PARAGRAPH_PAUSE, 0)
                    .coerceIn(0, MAX_PARAGRAPH_PAUSE_MS)
                // Already queued paragraphs keep the pause they were queued with; newly
                // queued ones pick up the new value without restarting the current paragraph.
                TtsController.set { it.copy(paragraphPauseMs = pauseMs) }
            }
            ACTION_SLEEP -> {
                val minutes = intent.getIntExtra(EXTRA_MINUTES, 0)
                setSleepTimer(minutes)
            }
        }
        return START_NOT_STICKY
    }

    private fun nextParagraph() {
        if (currentIndex + 1 < currentParagraphs.size) {
            currentIndex += 1
            if (TtsController.state.value.isPlaying) speakCurrent() else updateIndexOnly()
        }
    }

    private fun previousParagraph() {
        if (currentIndex > 0) {
            currentIndex -= 1
            if (TtsController.state.value.isPlaying) speakCurrent() else updateIndexOnly()
        }
    }

    private fun ensureForeground() {
        updateMediaSessionState(TtsController.state.value)
        val notification = buildNotification()
        startForeground(NOTIFICATION_ID, notification)
        foregroundStarted = true
    }

    private fun speakCurrent(persistPosition: Boolean = true) {
        val engine = tts ?: return
        cancelStallWatchdog()
        val paragraph = currentParagraphs.getOrNull(currentIndex)
        if (paragraph == null) {
            stopPlayback()
            return
        }
        if (persistPosition || shortRetryIndex != currentIndex) {
            shortRetryIndex = currentIndex
            shortRetryCount = 0
        }
        // Only the engine receives the prepared text. The TTS list, reader and database keep
        // the author's text (including the dots shown in the UI and used for the anchor).
        val spokenText = TtsText.prepare(paragraph.text)
        if (spokenText.isEmpty()) {
            // Normally filtered out when the TTS list is built; this guard keeps older/other
            // callers from getting stuck on a paragraph that can never produce an utterance.
            if (currentIndex + 1 < currentParagraphs.size) {
                currentIndex += 1
                if (persistPosition) persistProgress(currentIndex)
                speakCurrent(persistPosition = false)
            } else {
                stopPlayback()
            }
            return
        }
        val audioManager = getSystemService(AudioManager::class.java)
        if (audioManager != null && audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) <= 0) {
            pauseWithError(getString(R.string.tts_volume_zero_error))
            return
        }
        if (!requestFocus()) {
            pauseWithError(getString(R.string.tts_audio_focus_error))
            return
        }
        engine.setAudioAttributes(mediaSpeechAttributes())
        val state = TtsController.state.value
        engine.setSpeechRate(state.speed.coerceIn(0.5f, 2.5f))
        engine.setPitch(state.pitch.coerceIn(0.5f, 2f))
        clearQueuedParagraphs()
        currentUtterance = "booknest_${currentIndex}_${++generation}"
        validParagraphUtterances[currentUtterance] = currentIndex
        lastQueuedParagraphIndex = currentIndex
        TtsController.set {
            it.copy(
                paragraphIndex = currentIndex, chapterIndex = paragraph.chapterIndex,
                blockIndex = paragraph.blockIndex, isPreparing = true, error = languageWarning
            )
        }
        // Persist as soon as an utterance is queued: some engines do not deliver onStart
        // reliably, and the old code only saved from that callback.
        if (persistPosition) persistProgress(currentIndex)
        // Route synthesis explicitly to the media stream at full volume. Without these
        // parameters some TTS engines/device builds use an accessibility route or a muted
        // legacy stream, advancing utterances with no audible speech.
        val result = engine.speak(spokenText, TextToSpeech.QUEUE_FLUSH, speechParams(), currentUtterance)
        Log.d(TAG, "speak index=$currentIndex len=${paragraph.text.length} prepared=${spokenText.length} voice=${state.selectedVoice} result=$result utterance=$currentUtterance")
        if (result != TextToSpeech.SUCCESS) {
            pauseWithError(getString(R.string.tts_playback_error))
            return
        }
        val utteranceAtStart = currentUtterance
        scheduleStartTimeout(utteranceAtStart)
        // Queue the next paragraphs (with the configured silent pause between them) before
        // the current one finishes. Synthesis then overlaps playback instead of creating an
        // uneven gap after every onDone.
        queueLookahead()
        updateNotification()
    }

    private fun speechParams(): Bundle = Bundle().apply {
        putInt(TextToSpeech.Engine.KEY_PARAM_STREAM, AudioManager.STREAM_MUSIC)
        putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, 1f)
    }

    private fun clearQueuedParagraphs() {
        cancelPendingTransition()
        queuedParagraphUtterances.clear()
        validParagraphUtterances.clear()
        utteranceStartTimes.clear()
        lastQueuedParagraphIndex = -1
    }

    private fun cancelPendingTransition() {
        pendingTransition?.let { mainHandler.removeCallbacks(it) }
        pendingTransition = null
    }

    private fun scheduleSpeakCurrentAfter(delayMs: Long) {
        cancelPendingTransition()
        val runnable = Runnable {
            pendingTransition = null
            if (TtsController.state.value.isPlaying) speakCurrent(persistPosition = false)
        }
        pendingTransition = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    /**
     * Keeps a small window of following paragraphs in the engine queue. The configured pause
     * is an explicit silent utterance between them, so the next paragraph can be synthesized
     * while the current one (and the pause) is playing. Without this lookahead every onDone
     * waited for a fresh synthesis, which produced the uneven gaps between paragraphs.
     */
    private fun queueLookahead() {
        val engine = tts ?: return
        val state = TtsController.state.value
        if (!state.isPlaying || currentParagraphs.isEmpty()) return
        val pauseMs = state.paragraphPauseMs.coerceIn(0, MAX_PARAGRAPH_PAUSE_MS)
        val target = (currentIndex + LOOKAHEAD_PARAGRAPHS).coerceAtMost(currentParagraphs.lastIndex)
        var index = (lastQueuedParagraphIndex + 1).coerceAtLeast(currentIndex + 1)
        while (index <= target) {
            if (validParagraphUtterances.containsValue(index)) {
                index++
                continue
            }
            // Very short trailing-off utterances are the ones some local voices drop when
            // they are appended to a queue. Speak them separately with QUEUE_FLUSH instead.
            if (TtsText.isSingleWordWithEllipsis(currentParagraphs[index].text)) break
            val text = TtsText.prepare(currentParagraphs[index].text)
            if (text.isEmpty()) {
                index++
                continue
            }
            if (pauseMs > 0) {
                val silenceId = "booknest_silence_${++generation}"
                val silenceResult = engine.playSilentUtterance(
                    pauseMs.toLong(), TextToSpeech.QUEUE_ADD, silenceId
                )
                if (silenceResult != TextToSpeech.SUCCESS) {
                    Log.w(TAG, "queue pause failed index=$index result=$silenceResult")
                }
            }
            val id = "booknest_${index}_${++generation}"
            val result = engine.speak(text, TextToSpeech.QUEUE_ADD, speechParams(), id)
            if (result != TextToSpeech.SUCCESS) {
                Log.w(TAG, "queue lookahead failed index=$index result=$result")
                break
            }
            validParagraphUtterances[id] = index
            queuedParagraphUtterances[index] = id
            lastQueuedParagraphIndex = index
            index++
        }
    }

    private fun scheduleStartTimeout(utteranceId: String) {
        mainHandler.postDelayed({
            if (currentUtterance == utteranceId &&
                TtsController.state.value.isPlaying &&
                TtsController.state.value.isPreparing
            ) {
                Log.d(TAG, "no-start timeout $utteranceId")
                recoverOrFail(getString(R.string.tts_playback_error))
            }
        }, 15_000L)
    }

    private fun scheduleStallWatchdog(utteranceId: String, index: Int) {
        cancelStallWatchdog()
        val textLength = currentParagraphs.getOrNull(index)?.text?.length ?: 0
        // Enough time for the paragraph at normal/fast speech rates, but not forever. Some
        // engines emit onStart and then never onDone when a selected voice pack is broken.
        val budget = (textLength * 90L + 6000L).coerceIn(9_000L, 90_000L)
        val watchdog = Runnable {
            if (currentUtterance == utteranceId && currentIndex == index && TtsController.state.value.isPlaying) {
                Log.d(TAG, "stall watchdog $utteranceId index=$index")
                recoverOrFail(getString(R.string.tts_playback_error))
            }
        }
        stallWatchdog = watchdog
        mainHandler.postDelayed(watchdog, budget)
    }

    private fun cancelStallWatchdog() {
        stallWatchdog?.let { mainHandler.removeCallbacks(it) }
        stallWatchdog = null
    }

    /** Retries once with the engine's default voice for the book language, then reports an error. */
    private fun recoverOrFail(message: String) {
        cancelStallWatchdog()
        tts?.stop()
        currentUtterance = ""
        Log.d(TAG, "recoverOrFail tried=$activeVoiceFallbackTried current=${TtsController.state.value.selectedVoice}")
        if (!activeVoiceFallbackTried) {
            activeVoiceFallbackTried = true
            val engine = tts
            val locale = parseLocale(currentLanguageTag)
            val currentName = TtsController.state.value.selectedVoice
            val backup = runCatching {
                engine?.voices.orEmpty()
                    .filter { it.locale.language.equals(locale.language, ignoreCase = true) && it.name != currentName }
                    .sortedWith(compareBy<Voice> { voiceRank(it) }.thenByDescending { it.quality })
                    .firstOrNull()
            }.getOrNull()
            if (engine != null && backup != null) {
                runCatching { engine.voice = backup }
                TtsController.set {
                    it.copy(
                        selectedVoice = backup.name, isPlaying = true, isPaused = false,
                        isPreparing = true, error = null
                    )
                }
                speakCurrent()
                return
            }
        }
        pauseWithError(message)
    }

    private fun selectVoice(name: String?, allowFallback: Boolean = true): Boolean {
        val engine = tts ?: return false
        val voice = runCatching { engine.voices }.getOrNull()?.firstOrNull { it.name == name } ?: return false
        val targetLanguage = parseLocale(currentLanguageTag).language
        if (targetLanguage.isNotEmpty() && !voice.locale.language.equals(targetLanguage, ignoreCase = true)) {
            // A voice remembered from a previous book/language must not silently make
            // narration use the wrong language.
            if (allowFallback) chooseDefaultVoice(parseLocale(currentLanguageTag))
            return false
        }
        runCatching { engine.voice = voice }
        TtsController.set { it.copy(selectedVoice = voice.name) }
        return true
    }

    private fun pauseInternal(bySystem: Boolean) {
        cancelStallWatchdog()
        persistProgressNow(currentIndex)
        tts?.stop()
        clearQueuedParagraphs()
        currentUtterance = ""
        TtsController.set { it.copy(isPlaying = false, isPaused = true, isPreparing = false) }
        updateNotification()
        if (!bySystem) cancelSleepTimer()
    }

    private fun resumeInternal() {
        if (TtsController.state.value.bookId == null || currentParagraphs.isEmpty()) return
        activeVoiceFallbackTried = false
        TtsController.set { it.copy(isPlaying = true, isPaused = false, isPreparing = true, error = null) }
        if (ttsReady) {
            speakCurrent()
        } else {
            pendingStart = true
            initTts()
        }
    }

    private fun updateIndexOnly() {
        val p = currentParagraphs.getOrNull(currentIndex)
        TtsController.set {
            it.copy(
                paragraphIndex = currentIndex, chapterIndex = p?.chapterIndex ?: 0,
                blockIndex = p?.blockIndex ?: 0, isPreparing = false
            )
        }
        persistProgress(currentIndex)
        updateNotification()
    }

    private fun progressForIndex(index: Int): Float {
        val total = currentParagraphs.size
        return if (total <= 0) 0f else index.coerceIn(0, total).toFloat() / total
    }

    private data class ProgressWrite(
        val version: Long,
        val bookId: String,
        val anchor: ReaderAnchor,
        val progress: Float,
        val pageNumber: Int?,
        val totalPages: Int?
    )

    private fun pendingProgress(index: Int, progressOverride: Float? = null): ProgressWrite? {
        val state = TtsController.state.value
        val bookId = state.bookId ?: return null
        val paragraph = currentParagraphs.getOrNull(index) ?: return null
        return ProgressWrite(
            version = progressVersion.incrementAndGet(),
            bookId = bookId,
            anchor = ReaderAnchor(paragraph.chapterIndex, paragraph.blockIndex, 0),
            progress = (progressOverride ?: progressForIndex(index)).coerceIn(0f, 1f),
            pageNumber = state.readerPage,
            totalPages = state.readerPageTotal
        )
    }

    private suspend fun writeProgress(write: ProgressWrite) {
        progressMutex.withLock {
            // Paragraphs can start faster than Room writes. Never let an older write
            // overwrite a newer position when coroutines finish out of order.
            if (write.version <= persistedProgressVersion.get()) return
            runCatching {
                repository.saveProgress(
                    write.bookId, write.anchor, write.progress,
                    pageNumber = write.pageNumber, totalPages = write.totalPages
                )
            }.onFailure { Log.w(TAG, "persistProgress failed", it) }
            persistedProgressVersion.set(write.version)
        }
    }

    private fun persistProgress(index: Int) {
        val write = pendingProgress(index) ?: return
        serviceScope.launch { writeProgress(write) }
    }

    /**
     * Blocking variant for pause/stop/sleep/destroy. The service may be torn down immediately
     * afterwards, and cancelling serviceScope must not drop the final reading position.
     */
    private fun persistProgressNow(index: Int, progressOverride: Float? = null) {
        val write = pendingProgress(index, progressOverride) ?: return
        runCatching {
            runBlocking(Dispatchers.IO) { writeProgress(write) }
        }.onFailure { Log.w(TAG, "persistProgressNow failed", it) }
    }

    private fun persistBeforeLeaving() {
        val state = TtsController.state.value
        // A naturally completed book has isPlaying=false and isPaused=false. Its 100%
        // progress was saved at the last onDone; don't replace it with the last paragraph's
        // start position when the notification/service is closed afterwards.
        if (state.bookId != null && (state.isPlaying || state.isPreparing || state.isPaused)) {
            persistProgressNow(currentIndex)
        }
    }

    private fun requestFocus(): Boolean {
        val audioManager = getSystemService(AudioManager::class.java) ?: return true
        val attributes = mediaSpeechAttributes()
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attributes)
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusListener, mainHandler)
            .build()
        audioFocusRequest = request
        return audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
    }

    private fun abandonFocus() {
        audioFocusRequest?.let { getSystemService(AudioManager::class.java)?.abandonAudioFocusRequest(it) }
        audioFocusRequest = null
    }

    private fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) {
            TtsController.set { it.copy(sleepAt = null, sleepTotalMinutes = 0) }
            updateNotification()
            return
        }
        sleepTotalMinutes = minutes.coerceIn(1, 240)
        TtsController.set {
            it.copy(
                sleepAt = System.currentTimeMillis() + sleepTotalMinutes * 60_000L,
                sleepTotalMinutes = sleepTotalMinutes
            )
        }
        scheduleSleepTimeout(sleepTotalMinutes * 60_000L)
        registerSleepSensor()
        updateNotification()
    }

    /** Posts the timeout runnable; called again whenever movement resets the countdown. */
    private fun scheduleSleepTimeout(delayMs: Long) {
        sleepRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            sleepRunnable = null
            unregisterSleepSensor()
            sleepTotalMinutes = 0
            TtsController.set { it.copy(sleepAt = null, sleepTotalMinutes = 0) }
            if (TtsController.state.value.isPlaying) pauseInternal(bySystem = true)
            updateNotification()
        }
        sleepRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    private fun registerSleepSensor() {
        val manager = getSystemService(SensorManager::class.java) ?: return
        val accelerometer = manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sleepGravity.fill(0f)
        sleepGravityReady = false
        sleepLastMotionResetAt = 0L
        runCatching {
            manager.registerListener(sleepMotionListener, accelerometer, SensorManager.SENSOR_DELAY_NORMAL, mainHandler)
            sleepSensorManager = manager
            sleepSensorListener = sleepMotionListener
        }
    }

    private fun unregisterSleepSensor() {
        sleepSensorManager?.let { manager ->
            sleepSensorListener?.let { runCatching { manager.unregisterListener(it) } }
        }
        sleepSensorManager = null
        sleepSensorListener = null
        sleepGravityReady = false
    }

    /** Phone moved while the timer is active: restart the countdown from the selected value. */
    private fun resetSleepTimerAfterMovement() {
        if (sleepTotalMinutes <= 0) return
        val delayMs = sleepTotalMinutes * 60_000L
        TtsController.set {
            it.copy(
                sleepAt = System.currentTimeMillis() + delayMs,
                sleepTotalMinutes = sleepTotalMinutes
            )
        }
        scheduleSleepTimeout(delayMs)
        updateNotification()
    }

    private fun cancelSleepTimer() {
        sleepRunnable?.let { mainHandler.removeCallbacks(it) }
        sleepRunnable = null
        unregisterSleepSensor()
        sleepTotalMinutes = 0
        if (TtsController.state.value.sleepAt != null || TtsController.state.value.sleepTotalMinutes != 0) {
            TtsController.set { it.copy(sleepAt = null, sleepTotalMinutes = 0) }
        }
    }

    private fun fail(message: String) {
        TtsController.set { it.copy(isPlaying = false, isPaused = true, isPreparing = false, error = message) }
        updateNotification()
    }

    /** Pauses at the current paragraph with a visible, actionable reason. Resume retries it. */
    private fun pauseWithError(message: String) {
        cancelStallWatchdog()
        persistProgressNow(currentIndex)
        tts?.stop()
        clearQueuedParagraphs()
        currentUtterance = ""
        Log.d(TAG, "pauseWithError $message")
        TtsController.set { it.copy(isPlaying = false, isPaused = true, isPreparing = false, error = message) }
        updateNotification()
    }

    private fun stopPlayback() {
        cancelStallWatchdog()
        persistBeforeLeaving()
        tts?.stop()
        clearQueuedParagraphs()
        currentUtterance = ""
        cancelSleepTimer()
        abandonFocus()
        TtsController.set { it.copy(isPlaying = false, isPaused = false, isPreparing = false, bookId = null, sleepAt = null) }
        updateMediaSessionState(TtsController.state.value)
        if (foregroundStarted) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            foregroundStarted = false
        }
        stopSelf()
    }

    private fun updateNotification() {
        val state = TtsController.state.value
        updateMediaSessionState(state)
        if (!foregroundStarted) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun pageTextFor(state: TtsUiState): String {
        val page = state.readerPage
        val total = state.readerPageTotal
        return when {
            page != null && total != null && total > 0 ->
                getString(R.string.reader_page_of, page.coerceAtLeast(1), total)
            state.isPreparing -> getString(R.string.tts_preparing)
            else -> getString(R.string.tts_page_loading)
        }
    }

    private fun artworkFor(state: TtsUiState): Bitmap? {
        val path = state.coverPath
        val cacheKey = path ?: "placeholder:${state.bookTitle}"
        if (cacheKey == coverCachePath) return coverCache
        coverCachePath = cacheKey
        val decoded = runCatching {
            when {
                path.isNullOrBlank() -> null
                path.startsWith("content:") -> contentResolver.openInputStream(Uri.parse(path))?.use { BitmapFactory.decodeStream(it) }
                else -> BitmapFactory.decodeFile(path)
            }
        }.getOrNull()
        coverCache = decoded ?: runCatching {
            val size = 384
            val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(78, 58, 110))
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = size * 0.42f
                typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
                textAlign = Paint.Align.CENTER
            }
            val letter = state.bookTitle.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "B"
            canvas.drawText(letter, size / 2f, size / 2f - (paint.ascent() + paint.descent()) / 2f, paint)
            bitmap
        }.getOrNull()
        return coverCache
    }

    private fun updateMediaSessionState(state: TtsUiState) {
        TtsWidgetProvider.update(this, state)
        val session = mediaSession ?: return
        val bookActive = state.bookId != null
        session.isActive = bookActive
        val actions = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_STOP
        val speed = state.speed.coerceAtLeast(0.1f)
        // System media controls draw a seek bar from PlaybackState.position + state and
        // MediaMetadata duration. TTS has no audio file duration, so use whole-book reader
        // pages (falling back to paragraphs) as a monotonic progress unit, 1 unit = 1 s.
        val totalUnits = state.readerPageTotal?.takeIf { it > 0 } ?: state.paragraphCount.coerceAtLeast(1)
        val currentUnit = if (state.readerPageTotal != null && state.readerPage != null) {
            (state.readerPage - 1).coerceIn(0, totalUnits)
        } else {
            state.paragraphIndex.coerceIn(0, totalUnits)
        }
        val durationMs = totalUnits.toLong() * 1000L
        val positionMs = currentUnit.toLong() * 1000L
        val playbackState = when {
            !bookActive -> PlaybackState.Builder()
                .setState(PlaybackState.STATE_STOPPED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0f).build()
            state.isPlaying || state.isPreparing -> PlaybackState.Builder()
                .setActions(actions)
                .setBufferedPosition(durationMs)
                .setState(
                    if (state.isPreparing) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PLAYING,
                    positionMs, speed
                ).build()
            state.isPaused -> PlaybackState.Builder()
                .setActions(actions)
                .setBufferedPosition(durationMs)
                .setState(PlaybackState.STATE_PAUSED, positionMs, speed).build()
            else -> PlaybackState.Builder()
                .setActions(actions)
                .setBufferedPosition(durationMs)
                .setState(PlaybackState.STATE_STOPPED, positionMs, speed).build()
        }
        session.setPlaybackState(playbackState)
        if (!bookActive) return
        val title = state.bookTitle.ifBlank { getString(R.string.tts_notification_title) }
        val pageText = pageTextFor(state)
        val metadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
            // Android's system media card shows TITLE and ARTIST only. Put the current
            // whole-book page into ARTIST so the page (not an abstract paragraph counter)
            // is visible in quick settings and on the lock screen; author stays in album.
            .putString(MediaMetadata.METADATA_KEY_ARTIST, pageText)
            .putString(MediaMetadata.METADATA_KEY_ALBUM, state.author.ifBlank { getString(R.string.tts_title) })
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE, title)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE, state.author)
            .putString(MediaMetadata.METADATA_KEY_DISPLAY_DESCRIPTION, state.author)
            .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs)
        val artwork = artworkFor(state)
        if (artwork != null) {
            metadata.putBitmap(MediaMetadata.METADATA_KEY_ART, artwork)
            metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
        }
        state.readerPage?.let { metadata.putLong(MediaMetadata.METADATA_KEY_TRACK_NUMBER, it.toLong()) }
        state.readerPageTotal?.let { metadata.putLong(MediaMetadata.METADATA_KEY_NUM_TRACKS, it.toLong()) }
        session.setMetadata(metadata.build())
    }

    private fun buildNotification(): Notification {
        val state = TtsController.state.value
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (state.bookId != null) putExtra(MainActivity.EXTRA_OPEN_TTS_BOOK, state.bookId)
        }
        val contentIntent = PendingIntent.getActivity(this, 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val mainAction = if (state.isPlaying || state.isPreparing) {
            Notification.Action.Builder(android.R.drawable.ic_media_pause, getString(R.string.tts_pause), commandIntent(ACTION_PAUSE, 2)).build()
        } else {
            Notification.Action.Builder(android.R.drawable.ic_media_play, getString(R.string.tts_resume), commandIntent(ACTION_RESUME, 3)).build()
        }
        val prev = Notification.Action.Builder(android.R.drawable.ic_media_previous, getString(R.string.tts_previous), commandIntent(ACTION_PREV, 1)).build()
        val next = Notification.Action.Builder(android.R.drawable.ic_media_next, getString(R.string.tts_next), commandIntent(ACTION_NEXT, 4)).build()
        val stop = Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, getString(R.string.tts_stop), commandIntent(ACTION_STOP, 5)).build()
        val title = state.bookTitle.ifBlank { getString(R.string.tts_notification_title) }
        val text = pageTextFor(state)
        val author = state.author.ifBlank { null }
        val artwork = artworkFor(state)
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_book)
            .setLargeIcon(artwork)
            .setContentTitle(title)
            .setContentText(text)
            .setSubText(author)
            .setContentIntent(contentIntent)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setOngoing(state.isPlaying || state.isPreparing)
            .addAction(prev)
            .addAction(mainAction)
            .addAction(next)
            .addAction(stop)
            .setDeleteIntent(commandIntent(ACTION_STOP, 6))
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .build()
    }

    private fun commandIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, TtsService::class.java).setAction(action)
        return PendingIntent.getService(this, requestCode, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun createChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(CHANNEL_ID, getString(R.string.tts_channel_name), NotificationManager.IMPORTANCE_LOW).apply {
                description = getString(R.string.tts_channel_description)
                setShowBadge(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            manager.createNotificationChannel(channel)
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistBeforeLeaving()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        persistBeforeLeaving()
        cancelSleepTimer()
        cancelStallWatchdog()
        abandonFocus()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        if (noisyRegistered) runCatching { unregisterReceiver(noisyReceiver) }
        tts?.stop()
        tts?.shutdown()
        tts = null
        serviceScope.cancel()
        TtsController.set { it.copy(isPlaying = false, isPreparing = false) }
        TtsWidgetProvider.update(this, TtsController.state.value)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "BookNestTts"
        private const val CHANNEL_ID = "booknest_tts"
        private const val NOTIFICATION_ID = 1411
        const val ACTION_START = "com.booknest.app.tts.START"
        const val ACTION_PAUSE = "com.booknest.app.tts.PAUSE"
        const val ACTION_RESUME = "com.booknest.app.tts.RESUME"
        const val ACTION_STOP = "com.booknest.app.tts.STOP"
        const val ACTION_REFRESH = "com.booknest.app.tts.REFRESH"
        const val ACTION_NEXT = "com.booknest.app.tts.NEXT"
        const val ACTION_PREV = "com.booknest.app.tts.PREV"
        const val ACTION_SET_VOICE = "com.booknest.app.tts.VOICE"
        const val ACTION_SET_SPEED = "com.booknest.app.tts.SPEED"
        const val ACTION_SET_PITCH = "com.booknest.app.tts.PITCH"
        const val ACTION_SET_PAUSE = "com.booknest.app.tts.PAUSE_BETWEEN_PARAGRAPHS"
        const val ACTION_SLEEP = "com.booknest.app.tts.SLEEP"
        const val MAX_PARAGRAPH_PAUSE_MS = 1_500
        private const val LOOKAHEAD_PARAGRAPHS = 2
        private const val SHORT_COMPLETION_THRESHOLD_MS = 80L
        private const val MAX_SHORT_COMPLETION_RETRIES = 2
        private const val SHORT_COMPLETION_RETRY_DELAY_MS = 100L
        private const val EXTRA_SPEED = "speed"
        private const val EXTRA_PITCH = "pitch"
        private const val EXTRA_INDEX = "index"
        private const val EXTRA_VOICE = "voice"
        private const val EXTRA_MINUTES = "minutes"
        private const val EXTRA_LANGUAGE = "language"
        private const val EXTRA_PARAGRAPH_PAUSE = "paragraphPauseMs"

        fun start(
            context: Context, bookId: String, title: String, author: String, coverPath: String?,
            paragraphs: List<TtsParagraph>, index: Int, speed: Float, pitch: Float, voice: String?,
            languageTag: String? = null, paragraphPauseMs: Int = 0
        ) {
            currentParagraphs = paragraphs
            currentLanguageTag = languageTag
            TtsController.resetBook(
                bookId, title, author, coverPath, paragraphs.size,
                index.coerceIn(0, max(0, paragraphs.size - 1)), speed, pitch,
                paragraphPauseMs.coerceIn(0, MAX_PARAGRAPH_PAUSE_MS)
            )
            val intent = Intent(context, TtsService::class.java).setAction(ACTION_START)
                .putExtra(EXTRA_INDEX, index).putExtra(EXTRA_SPEED, speed).putExtra(EXTRA_PITCH, pitch)
                .putExtra(EXTRA_VOICE, voice).putExtra(EXTRA_LANGUAGE, languageTag)
                .putExtra(EXTRA_PARAGRAPH_PAUSE, paragraphPauseMs.coerceIn(0, MAX_PARAGRAPH_PAUSE_MS))
            ContextCompat.startForegroundService(context, intent)
        }

        fun command(context: Context, action: String) {
            if (TtsController.state.value.bookId == null) return
            val intent = Intent(context, TtsService::class.java).setAction(action)
            context.startService(intent)
        }

        fun refresh(context: Context) {
            if (TtsController.state.value.bookId == null) return
            context.startService(Intent(context, TtsService::class.java).setAction(ACTION_REFRESH))
        }

        fun setVoice(context: Context, name: String) {
            if (TtsController.state.value.bookId == null) return
            context.startService(Intent(context, TtsService::class.java).setAction(ACTION_SET_VOICE).putExtra(EXTRA_VOICE, name))
        }

        fun setSpeed(context: Context, speed: Float) {
            if (TtsController.state.value.bookId == null) return
            context.startService(Intent(context, TtsService::class.java).setAction(ACTION_SET_SPEED).putExtra(EXTRA_SPEED, speed))
        }

        fun setPitch(context: Context, pitch: Float) {
            if (TtsController.state.value.bookId == null) return
            context.startService(Intent(context, TtsService::class.java).setAction(ACTION_SET_PITCH).putExtra(EXTRA_PITCH, pitch))
        }

        fun setParagraphPause(context: Context, pauseMs: Int) {
            if (TtsController.state.value.bookId == null) return
            context.startService(
                Intent(context, TtsService::class.java).setAction(ACTION_SET_PAUSE)
                    .putExtra(EXTRA_PARAGRAPH_PAUSE, pauseMs.coerceIn(0, MAX_PARAGRAPH_PAUSE_MS))
            )
        }

        fun setSleep(context: Context, minutes: Int) {
            if (TtsController.state.value.bookId == null) return
            context.startService(Intent(context, TtsService::class.java).setAction(ACTION_SLEEP).putExtra(EXTRA_MINUTES, minutes))
        }

        @Volatile
        var currentParagraphs: List<TtsParagraph> = emptyList()
            private set

        @Volatile
        private var currentLanguageTag: String? = null
    }
}

private fun parseLocale(tag: String?): Locale {
    val cleaned = tag?.trim()?.lowercase(Locale.ROOT)?.replace('_', '-')?.takeIf { it.isNotEmpty() }
        ?: return Locale.getDefault()
    val normalized = when (cleaned) {
        "ru", "rus", "russian", "ru-ru", "ru-rus" -> "ru-RU"
        "uk", "ukr", "ukrainian", "uk-ua", "uk-ukr" -> "uk-UA"
        "en", "eng", "english", "en-us", "en-gb" -> cleaned
        else -> cleaned
    }
    val locale = Locale.forLanguageTag(normalized)
    return if (locale.language.isBlank()) Locale.getDefault() else locale
}
