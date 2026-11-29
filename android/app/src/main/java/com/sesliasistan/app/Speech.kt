package com.sesliasistan.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Türkçe seslendirme (TTS). Hazır olmadan gelen metinleri kuyruğa alır. */
class Speaker(ctx: Context) {
    private var ready = false
    private val pending = ArrayList<String>()
    private val tts: TextToSpeech = TextToSpeech(ctx.applicationContext, InitListener())

    private inner class InitListener : TextToSpeech.OnInitListener {
        override fun onInit(status: Int) {
            if (status == TextToSpeech.SUCCESS) {
                try { tts.language = Locale("tr", "TR") } catch (_: Exception) {}
                ready = true
                for (t in pending) say(t)
                pending.clear()
            }
        }
    }

    private fun say(text: String) {
        tts.speak(text, TextToSpeech.QUEUE_ADD, null, "u" + System.currentTimeMillis())
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        if (ready) say(text) else pending.add(text)
    }

    fun stop() { try { tts.stop() } catch (_: Exception) {} }
    fun shutdown() { try { tts.stop(); tts.shutdown() } catch (_: Exception) {} }
}

/**
 * SpeechRecognizer sarmalayıcı. once() tek seferlik dinler; continuous() sürekli dinler
 * (uyandırma kelimesi için) ve tanıyıcı durdukça yeniden başlatır.
 * Not: ana (main) iş parçacığında oluşturulmalıdır.
 */
class Recognizer(private val ctx: Context, private val lang: String = "tr-TR") {
    private var sr: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())
    private var continuous = false
    private var active = false

    var onResult: ((List<String>) -> Unit)? = null
    var onPartial: ((String) -> Unit)? = null
    var onError: ((Int) -> Unit)? = null
    /** Anlık ses seviyesi (rms dB, yaklaşık 0..10). */
    var onRms: ((Float) -> Unit)? = null
    /** Tanıma tamamen bittiğinde (sonuç ya da hata) bir kez çağrılır. */
    var onDone: (() -> Unit)? = null
    /** Konuşma bitişinden sonra kaç ms sessizlik beklenip cümle tamamlanmış sayılsın. */
    var completeSilenceMs: Long = 1200

    private fun intent(): Intent {
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
        i.putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 4)
        i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, completeSilenceMs)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, completeSilenceMs)
        i.putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 800L)
        return i
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) { onRms?.invoke(rmsdB) }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onPartialResults(partialResults: Bundle?) {
            val list = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!list.isNullOrEmpty()) onPartial?.invoke(list[0])
        }
        override fun onEvent(eventType: Int, params: Bundle?) {}
        override fun onResults(results: Bundle?) {
            val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            if (!list.isNullOrEmpty()) onResult?.invoke(list.toList())
            if (continuous && active) main.postDelayed({ startInternal() }, 300)
            else { active = false; onDone?.invoke() }
        }
        override fun onError(error: Int) {
            if (continuous && active) {
                main.postDelayed({ startInternal() }, 500)
            } else {
                active = false
                onError?.invoke(error)
                onDone?.invoke()
            }
        }
    }

    private fun ensure() {
        if (sr == null) {
            sr = SpeechRecognizer.createSpeechRecognizer(ctx)
            sr?.setRecognitionListener(listener)
        }
    }

    private fun startInternal() {
        if (!active) return
        try { ensure(); sr?.startListening(intent()) } catch (_: Exception) {}
    }

    fun once() { continuous = false; active = true; main.post { startInternal() } }
    fun continuous() { continuous = true; active = true; main.post { startInternal() } }

    fun stop() {
        active = false
        main.post { try { sr?.stopListening() } catch (_: Exception) {} }
    }

    fun destroy() {
        active = false
        main.post { try { sr?.destroy() } catch (_: Exception) {}; sr = null }
    }

    companion object {
        fun available(ctx: Context): Boolean = SpeechRecognizer.isRecognitionAvailable(ctx)
    }
}
