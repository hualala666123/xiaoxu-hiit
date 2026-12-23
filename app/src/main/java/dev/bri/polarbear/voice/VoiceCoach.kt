package dev.bri.polarbear.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import dev.bri.polarbear.util.Loc
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * Minimal voice reminders with the system TTS engine.
 *
 * Only short fixed lines are spoken: phase starts ("进入高强度，1 分钟"), pause / resume and
 * the end-of-workout line. Speech ducks (never pauses) music that is playing, uses the media
 * volume so it still works in silent mode, and silently degrades to nothing when the phone has
 * no Chinese TTS engine or the user switched voice off.
 */
class VoiceCoach(context: Context, private val isEnabled: () -> Boolean) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val main = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ready = false
    private var unavailable = false
    private var pendingText: String? = null
    private var pendingAt = 0L
    private var activeUtterance: String? = null
    private var focusRequest: AudioFocusRequest? = null
    private var hasFocus = false
    private var seq = 0

    /** Line currently being spoken (null when quiet) so the UI can show "正在播报". */
    private val _speaking = MutableStateFlow<String?>(null)
    val speaking: StateFlow<String?> = _speaking.asStateFlow()

    private val audioAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    init {
        try {
            tts = TextToSpeech(appContext) { status -> main.post { onInit(status) } }
        } catch (_: Throwable) {
            tts = null
            unavailable = true
        }
    }

    /** Speak [text] now, replacing anything that is still being said. */
    fun announce(text: String) {
        if (text.isBlank() || unavailable || !isEnabled()) return
        if (!ready) {
            // The engine is still starting up (first cue of the workout): keep the newest line.
            pendingText = text
            pendingAt = SystemClock.elapsedRealtime()
            return
        }
        speakNow(text)
    }

    /** Stop the current line immediately and drop anything pending. */
    fun stop() {
        pendingText = null
        activeUtterance = null
        _speaking.value = null
        try {
            tts?.stop()
        } catch (_: Throwable) {
        }
        abandonFocus()
    }

    private fun onInit(status: Int) {
        val engine = tts ?: return
        if (status != TextToSpeech.SUCCESS) {
            unavailable = true
            return
        }
        if (!applyChineseLanguage(engine)) {
            unavailable = true
            return
        }
        try {
            engine.setSpeechRate(1.05f)
            engine.setAudioAttributes(audioAttributes)
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    main.post { finishUtterance(utteranceId) }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    main.post { finishUtterance(utteranceId) }
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    main.post { finishUtterance(utteranceId) }
                }
            })
        } catch (_: Throwable) {
            unavailable = true
            return
        }
        ready = true
        val text = pendingText
        pendingText = null
        if (text != null && SystemClock.elapsedRealtime() - pendingAt <= PENDING_TTL_MS && isEnabled()) {
            speakNow(text)
        }
    }

    private fun applyChineseLanguage(engine: TextToSpeech): Boolean {
        // Follow the app language; fall back to English / Chinese engines when missing.
        val wanted = listOf(Loc.locale(), Locale.ENGLISH, Locale.SIMPLIFIED_CHINESE, Locale.CHINESE, Locale.CHINA)
        for (locale in wanted.distinct()) {
            val result = try {
                engine.setLanguage(locale)
            } catch (_: Throwable) {
                TextToSpeech.LANG_NOT_SUPPORTED
            }
            if (result != TextToSpeech.LANG_MISSING_DATA && result != TextToSpeech.LANG_NOT_SUPPORTED) {
                return true
            }
        }
        return false
    }

    private fun speakNow(text: String) {
        val engine = tts ?: return
        if (!isEnabled()) return
        requestFocus()
        seq += 1
        val utteranceId = "hiit_voice_$seq"
        activeUtterance = utteranceId
        val result = try {
            engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (_: Throwable) {
            TextToSpeech.ERROR
        }
        if (result != TextToSpeech.SUCCESS) {
            activeUtterance = null
            _speaking.value = null
            abandonFocus()
            return
        }
        _speaking.value = text
        // Safety net in case the engine never reports completion.
        val guardMs = 4000L + text.length * 450L
        main.postDelayed({
            if (activeUtterance == utteranceId) {
                activeUtterance = null
                _speaking.value = null
                abandonFocus()
            }
        }, guardMs)
    }

    private fun finishUtterance(utteranceId: String?) {
        if (utteranceId != null && utteranceId == activeUtterance) {
            activeUtterance = null
            _speaking.value = null
            abandonFocus()
        }
    }

    /** Ask the system to duck (not pause) any music while a line is being spoken. */
    private fun requestFocus() {
        val am = audioManager ?: return
        if (hasFocus) return
        try {
            val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(audioAttributes)
                .setAcceptsDelayedFocusGain(false)
                .setWillPauseWhenDucked(false)
                .setOnAudioFocusChangeListener { _ -> }
                .build()
            focusRequest = request
            hasFocus = am.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (_: Throwable) {
            hasFocus = false
        }
    }

    private fun abandonFocus() {
        val request = focusRequest ?: return
        focusRequest = null
        if (!hasFocus) return
        hasFocus = false
        try {
            audioManager?.abandonAudioFocusRequest(request)
        } catch (_: Throwable) {
        }
    }

    companion object {
        private const val PENDING_TTL_MS = 3000L
    }
}
