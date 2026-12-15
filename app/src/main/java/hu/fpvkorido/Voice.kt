package hu.fpvkorido

import android.content.Context
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import java.util.Locale

enum class Lang(val locale: Locale) { HU(Locale("hu", "HU")), EN(Locale.US) }

/** Race callouts with Android text-to-speech, plus start/finish tones. */
class Voice(ctx: Context) {
    var enabled = true
    var lang = Lang.HU
        set(v) { field = v; applyLang() }
    var ready = false
        private set
    var langMissing = false
        private set

    private val tones = try { ToneGenerator(AudioManager.STREAM_MUSIC, 90) } catch (_: Exception) { null }
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        if (ready) applyLang()
    }

    private fun applyLang() {
        if (!ready) return
        val r = tts.setLanguage(lang.locale)
        langMissing = r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED
    }

    fun say(text: String, flush: Boolean = false) {
        if (!enabled || !ready) return
        tts.speak(text, if (flush) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, null)
    }

    fun stopSpeaking() { if (ready) tts.stop() }

    fun beepShort() { tones?.startTone(ToneGenerator.TONE_PROP_BEEP, 150) }
    fun beepStart() { tones?.startTone(ToneGenerator.TONE_SUP_DIAL, 700) }
    fun beepEnd() { tones?.startTone(ToneGenerator.TONE_PROP_ACK, 600) }

    // ---- phrases ----

    private fun secs(ms: Long): String {
        val s = ms / 1000.0
        return if (lang == Lang.HU) "%.1f".format(Locale("hu", "HU"), s) else "%.1f".format(Locale.US, s)
    }

    fun staging() = say(if (lang == Lang.HU) "Felkészülni!" else "Arm your quads!", flush = true)
    fun lap(name: String, lapNo: Int, ms: Long) = say(
        if (lang == Lang.HU) "$name, $lapNo. kör, ${secs(ms)}" else "$name, lap $lapNo, ${secs(ms)}"
    )
    fun holeshot(name: String) = Unit  // silent: the start beep already said it
    fun remaining(sec: Int) = say(if (lang == Lang.HU) "Még $sec másodperc" else "$sec seconds left")
    fun timeUp() = say(if (lang == Lang.HU) "Lejárt az idő, utolsó kör!" else "Time's up, last lap!", flush = true)
    fun finished(name: String) = say(if (lang == Lang.HU) "$name célba ért" else "$name finished")
    fun winner(name: String) = say(if (lang == Lang.HU) "A futam győztese: $name" else "The winner is $name")
    fun raceOver() = say(if (lang == Lang.HU) "Vége a futamnak" else "Race over")
    fun test() = say(if (lang == Lang.HU) "Péter, 3. kör, 12,4" else "Peter, lap 3, 12.4", flush = true)

    fun shutdown() {
        try { tts.shutdown() } catch (_: Exception) { }
        tones?.release()
    }
}
