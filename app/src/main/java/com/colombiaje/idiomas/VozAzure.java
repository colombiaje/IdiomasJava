package com.colombiaje.idiomas;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Lee una serie de trozos con la voz neuronal de Azure. Cada audio se guarda en el equipo
 * (repetirlo no gasta) y solo se pide un trozo por adelantado: el plan F0 admite 20 por minuto
 * y así, si se detiene la lectura, no se gasta en lo que no se oyó.
 */
final class VozAzure {

    interface Oyente {
        void trozo(int i);

        void fin();

        /** No se pudo desde el trozo i: el llamador sigue con la voz de Android. */
        void fallo(int i, Azure.Fallo f);
    }

    private static final long MAX_BYTES = 300L * 1024 * 1024;

    private final Context ctx;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private final ExecutorService hilo = Executors.newSingleThreadExecutor();
    private final Map<Integer, Future<File>> pedidos = new HashMap<>();
    private MediaPlayer mp;
    private int turno = 0;
    private float ritmo = 1f; // velocidad del reproductor (no cambia el audio pedido a Azure)

    VozAzure(Context c) {
        ctx = c.getApplicationContext();
    }

    static File carpeta(Context c) {
        File d = new File(c.getNoBackupFilesDir(), "voz_azure");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    void leer(List<String> textos, String voz, int velocidad, int pausaMs, Oyente o) {
        leer(textos, voz, velocidad, pausaMs, 1f, o);
    }

    /** ritmo < 1: suena más lento sin cambiar el tono y sin gastar otra versión del audio. */
    void leer(List<String> textos, String voz, int velocidad, int pausaMs, float ritmo, Oyente o) {
        detener();
        this.ritmo = ritmo;
        paso(textos, voz, velocidad, pausaMs, o, 0, turno);
    }

    private long palabraDesde = 0; // tras un fallo no se insiste en cada toque

    /** Texto corto (Repaso y Canciones): Azure si está en uso; si no se puede, siFalla (voz de Android). */
    void palabra(android.app.Activity a, String w, float ritmo, Runnable alSonar, Runnable alTerminar, Runnable siFalla) {
        detener();
        if (!Azure.hablaAzure(a) || System.currentTimeMillis() < palabraDesde) {
            siFalla.run();
            return;
        }
        Limites.primeraVez(a, "voz_azure", () -> leer(java.util.Collections.singletonList(w), Azure.voz(a), 0, 0, ritmo,
                new Oyente() {
                    @Override
                    public void trozo(int i) {
                        alSonar.run();
                    }

                    @Override
                    public void fin() {
                        alTerminar.run();
                    }

                    @Override
                    public void fallo(int i, Azure.Fallo x) {
                        // Como en el lector: sin red, 1 minuto; cuota, clave u otro, 10 minutos
                        palabraDesde = System.currentTimeMillis()
                                + (x.texto == R.string.voz_az_sin_red ? 60_000 : 600_000);
                        String causa = x.detalle == null ? a.getString(x.texto) : a.getString(x.texto, x.detalle);
                        android.widget.Toast.makeText(a, a.getString(R.string.voz_az_respaldo, causa),
                                android.widget.Toast.LENGTH_SHORT).show();
                        siFalla.run();
                    }
                }));
    }

    private Future<File> pedir(String texto, String voz, int velocidad, int i) {
        Future<File> f = pedidos.get(i);
        if (f == null) pedidos.put(i, f = hilo.submit(() -> Azure.sintetizar(ctx, texto, voz, velocidad)));
        return f;
    }

    private void paso(List<String> textos, String voz, int velocidad, int pausaMs, Oyente o, int i, int t) {
        if (t != turno) return;
        if (i >= textos.size()) {
            pedidos.clear();
            o.fin();
            return;
        }
        Future<File> f = pedir(textos.get(i), voz, velocidad, i);
        new Thread(() -> {
            File audio = null;
            Azure.Fallo fallo = null;
            try {
                audio = f.get();
            } catch (java.util.concurrent.ExecutionException e) {
                fallo = e.getCause() instanceof Azure.Fallo ? (Azure.Fallo) e.getCause()
                        : new Azure.Fallo(R.string.voz_az_error, "audio");
            } catch (Exception e) {
                return; // cancelado
            }
            final File a = audio;
            final Azure.Fallo x = fallo;
            principal.post(() -> {
                if (t != turno) return;
                if (x != null || !sonar(a, () -> principal.postDelayed(
                        () -> paso(textos, voz, velocidad, pausaMs, o, i + 1, t),
                        i + 1 < textos.size() ? pausaMs : 0))) {
                    if (a != null) //noinspection ResultOfMethodCallIgnored
                        a.delete();
                    detener();
                    o.fallo(i, x != null ? x : new Azure.Fallo(R.string.voz_az_error, "audio"));
                    return;
                }
                o.trozo(i);
                if (i + 1 < textos.size()) pedir(textos.get(i + 1), voz, velocidad, i + 1);
            });
        }).start();
    }

    private boolean sonar(File f, Runnable alTerminar) {
        MediaPlayer m = new MediaPlayer();
        try {
            m.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            m.setDataSource(f.getAbsolutePath());
            m.prepare();
            if (ritmo != 1f) m.setPlaybackParams(new android.media.PlaybackParams().setSpeed(ritmo).setPitch(1f));
            m.setOnCompletionListener(x -> {
                x.release();
                if (mp == x) {
                    mp = null;
                    alTerminar.run();
                }
            });
            mp = m;
            m.start();
            if (ritmo != 1f) { // algunos equipos no avisan el final con la velocidad cambiada (como en VozHumana)
                principal.postDelayed(() -> {
                    if (mp != m) return;
                    mp = null;
                    m.release();
                    alTerminar.run();
                }, (long) (Math.max(300, m.getDuration()) / ritmo) + 1200);
            }
            //noinspection ResultOfMethodCallIgnored
            f.setLastModified(System.currentTimeMillis());
            return true;
        } catch (Exception e) {
            m.release();
            mp = null;
            return false;
        }
    }

    void detener() {
        turno++;
        for (Future<File> f : pedidos.values()) f.cancel(false); // lo ya pedido termina y queda guardado
        pedidos.clear();
        if (mp != null) {
            MediaPlayer m = mp;
            mp = null;
            try {
                m.stop();
            } catch (Exception ignored) { }
            m.release();
        }
    }

    void liberar() {
        detener();
        hilo.shutdown();
    }

    /** Borra los audios más antiguos si la carpeta pasa del máximo. */
    static void recortar(Context c) {
        File[] l = carpeta(c).listFiles();
        if (l == null) return;
        long total = 0;
        for (File f : l) total += f.length();
        if (total <= MAX_BYTES) return;
        long[] fecha = new long[l.length];
        Integer[] orden = new Integer[l.length];
        for (int i = 0; i < l.length; i++) {
            fecha[i] = l[i].lastModified();
            orden[i] = i;
        }
        Arrays.sort(orden, (a, b) -> Long.compare(fecha[a], fecha[b]));
        for (int i : orden) {
            if (total <= MAX_BYTES * 8 / 10) break;
            long n = l[i].length();
            if (l[i].delete()) total -= n;
        }
    }
}
