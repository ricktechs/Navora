package com.navora.core.platform

import android.content.Context
import androidx.core.content.edit
import com.navora.core.domain.Announcer
import com.navora.core.domain.Motion
import com.navora.core.domain.RoadView
import com.navora.core.domain.SpeechLanguage
import com.navora.core.domain.SpokenAlerts
import com.navora.core.domain.words
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

data class VoiceSettings(
    val on: Boolean = true,
    val language: SpeechLanguage = SpeechLanguage.ENGLISH,
    val alerts: SpokenAlerts = SpokenAlerts(),
)

/** Keeps the voice settings between drives. */
@Singleton
class VoicePreferences @Inject constructor(@ApplicationContext context: Context) {
    private val store = context.getSharedPreferences("voice", Context.MODE_PRIVATE)
    private val current = MutableStateFlow(
        VoiceSettings(
            on = store.getBoolean("on", true),
            language = SpeechLanguage.entries.find { it.code == store.getString("language", null) } ?: SpeechLanguage.ENGLISH,
            alerts = SpokenAlerts(store.getBoolean("cameras", true), store.getBoolean("limitChanges", true), store.getBoolean("overLimit", true)),
        ),
    )
    val settings: StateFlow<VoiceSettings> = current.asStateFlow()

    fun update(change: (VoiceSettings) -> VoiceSettings) {
        val new = current.updateAndGet(change)
        store.edit {
            putBoolean("on", new.on)
            putString("language", new.language.code)
            putBoolean("cameras", new.alerts.cameras)
            putBoolean("limitChanges", new.alerts.limitChanges)
            putBoolean("overLimit", new.alerts.overLimit)
        }
    }
}

/** The spoken side of one drive at a time, real or simulated. */
interface AlertVoice {
    fun start()

    /** Call once a second while driving. */
    fun onSecond(nowMillis: Long, motion: Motion, road: RoadView)
    fun end()
}

class DriveAlerts @Inject constructor(private val voice: Voice, private val preferences: VoicePreferences) : AlertVoice {
    private var announcer = Announcer()

    override fun start() {
        announcer = Announcer()
        voice.prepare()
    }

    override fun onSecond(nowMillis: Long, motion: Motion, road: RoadView) {
        val settings = preferences.settings.value
        if (!settings.on) return
        announcer.next(nowMillis, motion, road, settings.alerts, voice.free)?.let { voice.say(settings.language, it::words) }
    }

    override fun end() = voice.release()
}
