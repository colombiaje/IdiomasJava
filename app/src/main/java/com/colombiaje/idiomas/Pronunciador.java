package com.colombiaje.idiomas;

import android.speech.tts.TextToSpeech;
import android.widget.TextView;

import androidx.appcompat.app.AppCompatActivity;

import java.util.Locale;

/** Pronuncia una palabra suelta: voz humana si existe; si no, Azure (si está en uso) o Android. Dice cuál suena. */
final class Pronunciador {

    private final AppCompatActivity a;
    private final VozHumana humana;
    private final VozAzure azure;
    private TextToSpeech tts;
    private boolean liberado = false;

    Pronunciador(AppCompatActivity a) {
        this.a = a;
        humana = new VozHumana(a);
        azure = new VozAzure(a);
    }

    void decir(String palabra, TextView fuente) {
        if (liberado) return;
        humana.detener();
        azure.detener();
        if (tts != null) tts.stop();
        Runnable sintetica = () -> azure.palabra(a, palabra, 1f,
                () -> fuente.setText(a.getString(R.string.voz_az_suena, Azure.nombreVoz(Azure.voz(a)))),
                () -> { }, () -> android(palabra, fuente));
        String[] audio = Diccionario.listo() ? Diccionario.audioDe(palabra) : null;
        if (audio == null) {
            sintetica.run();
            return;
        }
        humana.reproducir(audio[1], 1f, ok -> {
            if (ok) fuente.setText(a.getString(R.string.audio_humano, audio[0]));
            else sintetica.run();
        });
    }

    private void android(String palabra, TextView fuente) {
        if (liberado) return;
        fuente.setText(R.string.audio_android_frase);
        if (tts != null) {
            tts.speak(palabra, TextToSpeech.QUEUE_FLUSH, null, "res");
            return;
        }
        tts = new TextToSpeech(a.getApplicationContext(), s -> a.runOnUiThread(() -> {
            if (liberado || tts == null || s != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.US);
            tts.setSpeechRate(0.85f);
            tts.speak(palabra, TextToSpeech.QUEUE_FLUSH, null, "res");
        }));
    }

    void liberar() {
        liberado = true;
        humana.detener();
        azure.liberar();
        if (tts != null) tts.shutdown();
        tts = null;
    }
}
