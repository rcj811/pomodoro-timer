package tw.rcj811.pomodoro

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * 負責發出聲音：把系統「鬧鐘音量」暫時調到使用者設定的大小，播完再調回原本的值。
 */
class Ringer(context: Context) {
    private val ctx = context.applicationContext
    private val am = ctx.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var savedVolume: Int? = null
    private var stopped = false

    private val alarmAttrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** speakText 不為 null 時，先念出文字再響鈴。 */
    fun start(s: Settings, speakText: String?) {
        stopped = false
        applyVolume(s.volume)
        if (s.vibrate) vibrate()
        if (s.volume <= 0) return
        if (speakText != null) speakThenRing(s, speakText) else playTone(s)
    }

    private fun applyVolume(volume: Int) {
        try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            if (savedVolume == null) savedVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, TimerEngine.volumeToIndex(volume, max), 0)
        } catch (_: Exception) { /* 勿擾模式等情況可能不允許 */ }
    }

    private fun resolveUri(s: Settings): Uri? {
        s.ringtoneUri?.let { return Uri.parse(it) }
        return RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
    }

    private fun playTone(s: Settings) {
        if (stopped) return
        val candidates = listOfNotNull(
            resolveUri(s),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
        ).distinct()
        for (uri in candidates) {
            try {
                val mp = MediaPlayer()
                mp.setAudioAttributes(alarmAttrs)
                mp.setDataSource(ctx, uri)
                mp.isLooping = true
                mp.prepare()
                mp.start()
                player = mp
                return
            } catch (_: Exception) { }
        }
    }

    private fun speakThenRing(s: Settings, text: String) {
        var done = false
        val fallback = Runnable { if (!done) { done = true; playTone(s) } }
        main.postDelayed(fallback, 8000)
        tts = TextToSpeech(ctx) { status ->
            val t = tts
            if (status != TextToSpeech.SUCCESS || t == null) { main.post(fallback); return@TextToSpeech }
            val r = t.setLanguage(Locale.TRADITIONAL_CHINESE)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                t.setLanguage(Locale.CHINESE)
            }
            t.setAudioAttributes(alarmAttrs)
            t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) {}
                override fun onDone(id: String?) { main.post(fallback) }
                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) { main.post(fallback) }
            })
            t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "pomodoro")
        }
    }

    private fun vibrate() {
        try {
            val v: Vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                ctx.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                ctx.getSystemService(Vibrator::class.java)
            }
            v.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 500, 300, 500, 300, 800), -1), alarmAttrs)
        } catch (_: Exception) { }
    }

    fun stop() {
        stopped = true
        main.removeCallbacksAndMessages(null)
        try { player?.stop() } catch (_: Exception) { }
        player?.release()
        player = null
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) { }
        tts = null
        savedVolume?.let {
            try { am.setStreamVolume(AudioManager.STREAM_ALARM, it, 0) } catch (_: Exception) { }
        }
        savedVolume = null
    }

    val isPlaying: Boolean get() = player != null || tts != null
}
