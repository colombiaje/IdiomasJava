package com.colombiaje.idiomas;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.MediaRecorder;

import java.io.File;

/**
 * Graba la lectura propia (micrófono) y la reproduce. Se guarda solo la última
 * grabación de cada frase o párrafo, en el equipo (no se sincroniza):
 * files/grabaciones/<documento>/<párrafo>_<inicio>_<fin>.m4a
 */
final class Grabadora {

    static final int MAX_MS = 120_000;

    private final Context ctx;
    private MediaRecorder grabador;
    private MediaPlayer reproductor;
    private File actual;      // archivo que se está grabando
    private File temporal;    // se graba aquí y se renombra al terminar bien

    Grabadora(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    File archivo(String doc, int parrafo, int ini, int fin) {
        File dir = new File(new File(ctx.getFilesDir(), "grabaciones"), doc);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        return new File(dir, parrafo + "_" + ini + "_" + fin + ".m4a");
    }

    /** Borra una sola vez las grabaciones de la build 29 (podían contener la voz de la app). */
    void limpiarAntiguas() {
        android.content.SharedPreferences sp = ctx.getSharedPreferences("grabaciones", Context.MODE_PRIVATE);
        if (sp.getInt("version", 1) >= 2) return;
        borrar(new File(ctx.getFilesDir(), "grabaciones"));
        sp.edit().putInt("version", 2).apply();
    }

    private static void borrar(File f) {
        File[] hijos = f.listFiles();
        if (hijos != null) for (File h : hijos) borrar(h);
        //noinspection ResultOfMethodCallIgnored
        f.delete();
    }

    boolean grabando() {
        return grabador != null;
    }

    private MediaRecorder preparado; // listo para arrancar sin espera al terminar la cuenta

    /** Deja el micrófono listo durante la cuenta regresiva; luego empezarPreparado() arranca de inmediato. */
    boolean preparar(File destino, Runnable alLimite) {
        detenerReproduccion();
        descartar();
        MediaRecorder r = null;
        try {
            actual = destino;
            temporal = new File(destino.getPath() + ".tmp");
            r = android.os.Build.VERSION.SDK_INT >= 31 ? new MediaRecorder(ctx) : new MediaRecorder();
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioSamplingRate(44100);
            r.setAudioEncodingBitRate(96000);
            r.setAudioChannels(1);
            r.setMaxDuration(MAX_MS);
            r.setOutputFile(temporal.getPath());
            r.setOnInfoListener((mr, what, extra) -> {
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED && alLimite != null) {
                    alLimite.run();
                }
            });
            r.prepare();
            preparado = r;
            return true;
        } catch (Exception e) {
            if (r != null) r.release();
            //noinspection ResultOfMethodCallIgnored
            if (temporal != null) temporal.delete();
            return false;
        }
    }

    boolean empezarPreparado() {
        MediaRecorder r = preparado;
        preparado = null;
        if (r == null) return false;
        try {
            r.start();
            grabador = r;
            return true;
        } catch (Exception e) {
            r.release();
            grabador = null;
            //noinspection ResultOfMethodCallIgnored
            temporal.delete();
            return false;
        }
    }

    /** Suelta lo preparado si la cuenta se canceló. */
    void descartar() {
        if (preparado == null) return;
        preparado.release();
        preparado = null;
        //noinspection ResultOfMethodCallIgnored
        temporal.delete();
    }

    /** Empieza a grabar; alLimite se llama si se alcanza el máximo de duración. */
    boolean empezar(File destino, Runnable alLimite) {
        return preparar(destino, alLimite) && empezarPreparado();
    }

    /** Volumen máximo (0-32767) desde la última consulta. */
    int nivel() {
        try {
            return grabador == null ? 0 : grabador.getMaxAmplitude();
        } catch (Exception e) {
            return 0;
        }
    }

    /** Termina la grabación; true si quedó guardada (reemplaza la anterior). */
    boolean parar() {
        if (grabador == null) return false;
        boolean ok = true;
        try {
            grabador.stop();
        } catch (Exception e) {
            ok = false; // grabación demasiado corta o fallida
        }
        grabador.release();
        grabador = null;
        if (ok && temporal.length() > 0) {
            //noinspection ResultOfMethodCallIgnored
            actual.delete();
            ok = temporal.renameTo(actual);
        } else {
            ok = false;
        }
        //noinspection ResultOfMethodCallIgnored
        temporal.delete();
        return ok;
    }

    /** Reproduce una grabación; alTerminar se llama al acabar (o si falla). */
    boolean reproducir(File f, Runnable alTerminar) {
        detenerReproduccion();
        if (f == null || !f.exists()) return false;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            mp.setOnCompletionListener(m -> {
                m.release();
                if (reproductor == m) reproductor = null;
                if (alTerminar != null) alTerminar.run();
            });
            reproductor = mp;
            mp.start();
            return true;
        } catch (Exception e) {
            reproductor = null;
            return false;
        }
    }

    void detenerReproduccion() {
        if (reproductor != null) {
            try {
                reproductor.stop();
            } catch (Exception ignored) { }
            reproductor.release();
            reproductor = null;
        }
    }

    /** Duración en segundos de una grabación (0 si no hay). */
    static int segundos(File f) {
        if (f == null || !f.exists()) return 0;
        android.media.MediaMetadataRetriever m = new android.media.MediaMetadataRetriever();
        try {
            m.setDataSource(f.getAbsolutePath());
            String d = m.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION);
            return d == null ? 0 : Math.max(1, Math.round(Long.parseLong(d) / 1000f));
        } catch (Exception e) {
            return 0;
        } finally {
            try {
                m.release();
            } catch (Exception ignored) { }
        }
    }

    void liberar() {
        descartar();
        if (grabando()) parar();
        detenerReproduccion();
    }
}
