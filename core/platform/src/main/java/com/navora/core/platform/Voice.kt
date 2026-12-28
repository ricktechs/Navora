package com.navora.core.platform

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.navora.core.domain.SpeechLanguage
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Speaks through the phone's own text-to-speech engine, with voices that work offline. Other audio is lowered while
 * it speaks and comes back afterwards. It stays silent when the phone refuses that, as during a call.
 */
@Singleton
class Voice @Inject constructor(@param:ApplicationContext private val context: Context) {
    private val main = Handler(Looper.getMainLooper())
    private val audio = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        .setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener { change -> if (change == AudioManager.AUDIOFOCUS_LOSS || change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) stop() }
        .build()

    private var engine: TextToSpeech? = null
    private var utterances = 0

    /** The utterance being spoken, and since when. */
    private var speaking: Pair<String, Long>? = null

    private val known = MutableStateFlow<Set<SpeechLanguage>?>(null)

    /** The languages this phone can speak offline, or null while that is not known yet. */
    val languages: StateFlow<Set<SpeechLanguage>?> = known.asStateFlow()

    /** Whether something can be said now. An engine that never reports the end is not waited for forever. */
    val free: Boolean
        @Synchronized get() = !known.value.isNullOrEmpty() && speaking.let { it == null || SystemClock.elapsedRealtime() - it.second > LONGEST_MILLIS }

    /** Starts the engine, which takes about a second. Does nothing if it is running. */
    @Synchronized
    fun prepare() {
        if (engine != null) return
        lateinit var created: TextToSpeech
        // The answer is handled later on the main thread, as an engine that fails may answer before this returns.
        created = TextToSpeech(context) { status -> main.post { onReady(created, status) } }
        engine = created
    }

    @Synchronized
    private fun onReady(ready: TextToSpeech, status: Int) {
        if (ready !== engine) return
        if (status != TextToSpeech.SUCCESS) {
            Log.w(TAG, "No speech engine")
            known.value = emptySet()
            return
        }
        ready.setAudioAttributes(attributes)
        ready.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String) = Unit
            override fun onDone(id: String) = finished(id)
            override fun onStop(id: String, interrupted: Boolean) = finished(id)
            override fun onError(id: String, code: Int) = finished(id)

            @Deprecated("Replaced by the version with a code, but still abstract")
            override fun onError(id: String) = finished(id)
        })
        known.value = SpeechLanguage.entries.filterTo(LinkedHashSet()) { ready.canSpeak(it) }
    }

    /** Says [words] in [wanted], or in English if the phone lacks that voice. Replaces what is being said. */
    @Synchronized
    fun say(wanted: SpeechLanguage, words: (SpeechLanguage) -> String) {
        val ready = engine ?: return
        val spoken = known.value.orEmpty()
        val language = listOf(wanted, SpeechLanguage.ENGLISH).firstOrNull { it in spoken } ?: return
        if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) return
        ready.choose(language)
        val id = "navora-${++utterances}"
        speaking = id to SystemClock.elapsedRealtime()
        if (ready.speak(words(language), TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) finished(id)
    }

    @Synchronized
    private fun finished(id: String) {
        // Something newer may already be speaking and still needs the quiet.
        if (speaking?.first != id) return
        speaking = null
        audio.abandonAudioFocusRequest(focus)
    }

    @Synchronized
    fun stop() {
        engine?.stop()
        speaking?.let { finished(it.first) }
    }

    /** Frees the engine until [prepare] is called again. */
    @Synchronized
    fun release() {
        stop()
        engine?.shutdown()
        engine = null
        known.value = null
    }

    private fun TextToSpeech.canSpeak(language: SpeechLanguage) =
        offlineVoice(language) != null || (allVoices().isEmpty() && isLanguageAvailable(Locale.forLanguageTag(language.code)) >= TextToSpeech.LANG_AVAILABLE)

    private fun TextToSpeech.choose(language: SpeechLanguage) {
        val best = offlineVoice(language)
        if (best != null) voice = best else setLanguage(Locale.forLanguageTag(language.code))
    }

    /** Kenyan if there is one, and otherwise the clearest. */
    private fun TextToSpeech.offlineVoice(language: SpeechLanguage) = allVoices()
        .filter {
            it.locale.language in setOf(language.code, language.longCode) &&
                !it.isNetworkConnectionRequired && TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED !in it.features.orEmpty()
        }
        .minWithOrNull(compareBy({ it.locale.country !in setOf("KE", "KEN") }, { it.locale.country !in setOf("GB", "GBR", "TZ", "TZA") }, { -it.quality }, { it.name }))

    /** Some engines fail here instead of returning nothing. */
    private fun TextToSpeech.allVoices() = runCatching { voices }.getOrNull().orEmpty()

    private companion object {
        const val TAG = "Voice"
        const val LONGEST_MILLIS = 12_000L
    }
}
