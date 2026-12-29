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
    private Runnable trasTts, alCallar;

    Pronunciador(AppCompatActivity a) {
        this.a = a;
        humana = new VozHumana(a);
        azure = new VozAzure(a);
    }

    void decir(String palabra, TextView fuente) {
        if (liberado) return;
        callar();
        Runnable sintetica = () -> azure.palabra(a, palabra, 1f,
                () -> fuente.setText(a.getString(R.string.voz_az_suena, Azure.nombreVoz(Azure.voz(a)))),
                () -> { }, () -> android(palabra, fuente, () -> { }));
        String[] audio = Azure.grabacion(a, palabra);
        if (audio == null) {
            sintetica.run();
            return;
        }
        humana.reproducir(audio[1], 1f, ok -> {
            if (ok) fuente.setText(a.getString(R.string.audio_humano, audio[0]));
            else sintetica.run();
        });
    }

    /** Toda la frase con la voz elegida (Azure, o Android); alTerminar cuando acaba o se detiene. */
    void frase(String texto, TextView fuente, Runnable alTerminar) {
        if (liberado) return;
        callar();
        alCallar = alTerminar;
        Runnable fin = () -> {
            if (alCallar != alTerminar) return;
            alCallar = null;
            alTerminar.run();
        };
        azure.palabra(a, texto, 1f,
                () -> fuente.setText(a.getString(R.string.voz_az_suena, Azure.nombreVoz(Azure.voz(a)))),
                fin, () -> android(texto, fuente, fin));
    }

    void callar() {
        humana.detener();
        azure.detener();
        trasTts = null;
        if (tts != null) tts.stop();
        Runnable r = alCallar;
        alCallar = null;
        if (r != null) r.run();
    }

    private void android(String palabra, TextView fuente, Runnable alTerminar) {
        if (liberado) return;
        trasTts = alTerminar;
        fuente.setText(R.string.audio_android_frase);
        if (tts != null) {
            tts.speak(palabra, TextToSpeech.QUEUE_FLUSH, null, "res");
            return;
        }
        tts = new TextToSpeech(a.getApplicationContext(), s -> a.runOnUiThread(() -> {
            if (liberado || tts == null || s != TextToSpeech.SUCCESS) return;
            tts.setLanguage(Locale.US);
            tts.setSpeechRate(0.85f);
            tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override
                public void onStart(String id) { }

                @Override
                public void onDone(String id) {
                    a.runOnUiThread(() -> {
                        Runnable r = trasTts;
                        trasTts = null;
                        if (r != null) r.run();
                    });
                }

                @Override
                public void onError(String id) {
                    onDone(id);
                }
            });
            tts.speak(palabra, TextToSpeech.QUEUE_FLUSH, null, "res");
        }));
    }

    void liberar() {
        liberado = true;
        trasTts = alCallar = null;
        humana.detener();
        azure.liberar();
        if (tts != null) tts.shutdown();
        tts = null;
    }
}
