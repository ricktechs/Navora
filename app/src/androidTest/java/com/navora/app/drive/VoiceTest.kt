package com.navora.app.drive

import android.content.Context
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.SystemClock
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.navora.core.domain.SpeechLanguage
import com.navora.core.platform.Voice
import java.util.Collections
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the phone's real speech engine, with this test in the part of a music player. */
@RunWith(AndroidJUnit4::class)
class VoiceTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val audio = context.getSystemService(AudioManager::class.java)
    private val heard: MutableList<Int> = Collections.synchronizedList(mutableListOf())
    private val music = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setWillPauseWhenDucked(true)
        .setOnAudioFocusChangeListener { heard += it }
        .build()
    private val voice = Voice(context)

    @Before
    fun play() {
        voice.prepare()
        assertTrue("The engine never answered", waitUntil(20_000) { voice.languages.value != null })
        assumeTrue("No offline voice on this device", !voice.languages.value.isNullOrEmpty())
        assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(music))
    }

    @After
    fun finish() {
        voice.release()
        audio.abandonAudioFocusRequest(music)
    }

    private fun waitUntil(millis: Long, check: () -> Boolean): Boolean {
        val end = SystemClock.elapsedRealtime() + millis
        while (SystemClock.elapsedRealtime() < end) {
            if (check()) return true
            SystemClock.sleep(50)
        }
        return check()
    }

    @Test
    fun musicIsLoweredWhileSpeakingAndThenRestored() {
        assertTrue(voice.free)
        voice.say(SpeechLanguage.ENGLISH) { "Speed camera in 400 metres. The limit is 80." }
        assertFalse(voice.free)
        assertTrue("$heard", waitUntil(3_000) { heard.toList() == listOf(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) })
        assertTrue("Still speaking", waitUntil(11_000) { voice.free })
        assertTrue("$heard", waitUntil(2_000) { heard.lastOrNull() == AudioManager.AUDIOFOCUS_GAIN && heard.size == 2 })
    }

    @Test
    fun stoppingRestoresTheMusicAtOnceAndSpeechWorksAgain() {
        voice.say(SpeechLanguage.ENGLISH) { "Speed camera in 400 metres. The limit is 80." }
        SystemClock.sleep(300)
        voice.stop()
        assertTrue(voice.free)
        assertTrue("$heard", waitUntil(2_000) { heard.lastOrNull() == AudioManager.AUDIOFOCUS_GAIN })
        voice.release()
        assertFalse(voice.free)
        voice.prepare()
        assertTrue(waitUntil(20_000) { voice.free })
    }

    @Test
    fun aLanguageThePhoneLacksIsNotReadWithTheWrongVoice() {
        var asked: SpeechLanguage? = null
        voice.say(SpeechLanguage.SWAHILI) { language -> "Mbele".also { asked = language } }
        val spoken = voice.languages.value.orEmpty()
        assertEquals(if (SpeechLanguage.SWAHILI in spoken) SpeechLanguage.SWAHILI else SpeechLanguage.ENGLISH, asked)
    }
}
