package com.colombiaje.idiomas;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.media.audiofx.LoudnessEnhancer;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;

/**
 * Reproduce grabaciones de voz humana (Wikimedia Commons, vía Wiktionary).
 * La primera vez descarga el archivo y lo guarda en el equipo; después suena
 * sin internet. La velocidad se baja sin cambiar el tono (PlaybackParams).
 * Las grabaciones de volumen bajo se suben al nivel común: el volumen de cada
 * una se mide una sola vez y la ganancia queda guardada junto al audio.
 */
public class VozHumana {

    public interface Resultado {
        /** ok=false: no se pudo (sin internet, error); el llamador usa la voz de Android. */
        void listo(boolean ok);
    }

    private static final String AGENTE =
            "Cratilo/0.1 (Android; https://github.com/colombiaje/IdiomasJava)";

    private final Context ctx;
    private final Handler principal = new Handler(Looper.getMainLooper());
    private MediaPlayer reproductor;
    private LoudnessEnhancer realce;

    /** Volumen objetivo de la voz (dBFS de las partes habladas) y subida máxima. */
    private static final double OBJETIVO_DB = -20, MAX_SUBIDA_DB = 15, TECHO_PICO_DB = 2; // el realce limita los picos
    private int turno = 0; // descarta resultados de toques anteriores

    public VozHumana(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public void reproducir(String url, float velocidad, Resultado r) {
        reproducir(url, velocidad, r, null);
    }

    /** Igual, y alTerminar se llama cuando la grabación acaba de sonar (no si se detiene). */
    public void reproducir(String url, float velocidad, Resultado r, Runnable alTerminar) {
        detener();
        final int miTurno = ++turno;
        new Thread(() -> {
            File f = archivoLocal(url);
            boolean ok = f.exists() && f.length() > 0 || descargar(url, f);
            int ganancia = ok ? ganancia(f) : 0;
            principal.post(() -> {
                if (miTurno != turno) return;
                if (!ok) {
                    r.listo(false);
                    return;
                }
                r.listo(sonar(f, velocidad, ganancia, alTerminar));
            });
        }).start();
    }

    /** Descarga la grabación si falta, sin reproducirla. */
    void precargar(String url) {
        new Thread(() -> descargar(url, archivoLocal(url))).start();
    }

    private boolean sonar(File f, float velocidad, int gananciaMb, Runnable alTerminar) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            mp.setPlaybackParams(new PlaybackParams().setSpeed(velocidad).setPitch(1.0f));
            if (gananciaMb > 0) {
                try {
                    realce = new LoudnessEnhancer(mp.getAudioSessionId());
                    realce.setTargetGain(gananciaMb);
                    realce.setEnabled(true);
                } catch (Exception e) {
                    realce = null; // sin realce: suena con su volumen original
                }
            }
            // alTerminar una sola vez: al completar, o por seguridad al pasar su duración
            // (algunos equipos no avisan el final con la velocidad cambiada)
            final int miTurno = turno;
            final java.util.concurrent.atomic.AtomicBoolean hecho = new java.util.concurrent.atomic.AtomicBoolean();
            final Runnable fin = () -> {
                if (alTerminar != null && turno == miTurno && hecho.compareAndSet(false, true)) alTerminar.run();
            };
            mp.setOnCompletionListener(m -> {
                m.release();
                if (reproductor == m) {
                    reproductor = null;
                    soltarRealce();
                    fin.run();
                }
            });
            reproductor = mp;
            mp.start();
            if (alTerminar != null) {
                long ms = (long) (Math.max(300, mp.getDuration()) / Math.max(0.25f, velocidad)) + 1200;
                principal.postDelayed(fin, ms);
            }
            return true;
        } catch (Exception e) {
            f.delete(); // archivo dañado: se descarga de nuevo la próxima vez
            //noinspection ResultOfMethodCallIgnored
            new File(f.getPath() + ".gan").delete();
            return false;
        }
    }

    public void detener() {
        turno++;
        if (reproductor != null) {
            try {
                reproductor.stop();
            } catch (Exception ignored) { }
            reproductor.release();
            reproductor = null;
        }
        soltarRealce();
    }

    private void soltarRealce() {
        if (realce != null) {
            try {
                realce.release();
            } catch (Exception ignored) { }
            realce = null;
        }
    }

    // ---------- Volumen: medir una vez y guardar ----------

    /** Ganancia en milibelios para esta grabación (0 = no se sube). */
    private static int ganancia(File audio) {
        File g = new File(audio.getPath() + ".gan");
        try {
            if (g.exists()) {
                return Integer.parseInt(new String(Files.readAllBytes(g.toPath()),
                        StandardCharsets.UTF_8).trim());
            }
        } catch (Exception ignored) { }
        int mb = 0;
        double[] medida = medir(audio); // {dB de las partes habladas, dB del pico}
        if (medida != null) {
            double subir = Math.min(OBJETIVO_DB - medida[0], TECHO_PICO_DB - medida[1]);
            subir = Math.max(0, Math.min(MAX_SUBIDA_DB, subir));
            mb = (int) Math.round(subir * 100);
        }
        try (FileOutputStream out = new FileOutputStream(g)) {
            out.write(String.valueOf(mb).getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
        return mb;
    }

    /**
     * Decodifica el audio y devuelve {nivel de las partes habladas, pico} en dBFS.
     * El nivel se calcula en ventanas de 20 ms y solo con las que no son silencio
     * (hasta 30 dB por debajo de la ventana más fuerte). null si no se pudo.
     */
    private static double[] medir(File audio) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(audio.getAbsolutePath());
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                MediaFormat f = ex.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    ex.selectTrack(i);
                    fmt = f;
                    break;
                }
            }
            if (fmt == null) return null;
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            int frecuencia = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int canales = fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            boolean flotante = false;
            int porVentana = Math.max(1, frecuencia / 50) * canales;

            java.util.List<Double> ventanas = new java.util.ArrayList<>();
            double suma = 0, pico = 0;
            int enVentana = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean finEntrada = false, finSalida = false;
            long limite = System.currentTimeMillis() + 5000;
            while (!finSalida && System.currentTimeMillis() < limite) {
                if (!finEntrada) {
                    int in = dec.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        ByteBuffer b = dec.getInputBuffer(in);
                        int n = ex.readSampleData(b, 0);
                        if (n < 0) {
                            dec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            finEntrada = true;
                        } else {
                            dec.queueInputBuffer(in, 0, n, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int out = dec.dequeueOutputBuffer(info, 10000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    flotante = of.containsKey("pcm-encoding") && of.getInteger("pcm-encoding") == 4;
                    if (of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        canales = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                        porVentana = Math.max(1, frecuencia / 50) * canales;
                    }
                } else if (out >= 0) {
                    ByteBuffer b = dec.getOutputBuffer(out);
                    if (b != null && info.size > 0) {
                        b.position(info.offset);
                        b.limit(info.offset + info.size);
                        b.order(ByteOrder.LITTLE_ENDIAN);
                        while (b.remaining() >= (flotante ? 4 : 2)) {
                            double v = flotante ? b.getFloat() : b.getShort() / 32768.0;
                            double a = Math.abs(v);
                            if (a > pico) pico = a;
                            suma += v * v;
                            if (++enVentana == porVentana) {
                                ventanas.add(suma / enVentana);
                                suma = 0;
                                enVentana = 0;
                            }
                        }
                    }
                    dec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) finSalida = true;
                }
            }
            if (ventanas.isEmpty() || pico <= 0) return null;
            double max = 0;
            for (double w : ventanas) max = Math.max(max, w);
            double umbral = max / 1000.0; // 30 dB por debajo
            double e = 0;
            int n = 0;
            for (double w : ventanas) {
                if (w >= umbral) {
                    e += w;
                    n++;
                }
            }
            if (n == 0 || e <= 0) return null;
            return new double[]{10 * Math.log10(e / n), 20 * Math.log10(pico)};
        } catch (Exception e) {
            return null;
        } finally {
            if (dec != null) {
                try {
                    dec.stop();
                } catch (Exception ignored) { }
                dec.release();
            }
            ex.release();
        }
    }

    private File archivoLocal(String url) {
        File dir = new File(ctx.getFilesDir(), "audio");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        String ext = url.endsWith(".ogg") ? ".ogg" : ".mp3";
        return new File(dir, hash(url) + ext);
    }

    private static boolean descargar(String url, File destino) {
        synchronized (destino.getPath().intern()) { // dos pedidos del mismo audio: el segundo espera
            return destino.length() > 0 || bajar(url, destino);
        }
    }

    private static boolean bajar(String url, File destino) {
        HttpURLConnection c = null;
        File tmp = new File(destino.getPath() + ".tmp");
        try {
            c = (HttpURLConnection) new URL(url).openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent", AGENTE);
            if (c.getResponseCode() != 200) return false;
            try (InputStream in = c.getInputStream();
                 FileOutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[16384];
                int n;
                while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            }
            return tmp.renameTo(destino);
        } catch (Exception e) {
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
            return false;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String hash(String s) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(s.getBytes("UTF-8"));
            StringBuilder b = new StringBuilder();
            for (byte x : d) b.append(String.format("%02x", x));
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }
}
