package com.colombiaje.idiomas;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.media.PlaybackParams;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.MessageDigest;

/**
 * Reproduce grabaciones de voz humana (Wikimedia Commons, vía Wiktionary).
 * La primera vez descarga el archivo y lo guarda en el equipo; después suena
 * sin internet. La velocidad se baja sin cambiar el tono (PlaybackParams).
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
    private int turno = 0; // descarta resultados de toques anteriores

    public VozHumana(Context ctx) {
        this.ctx = ctx.getApplicationContext();
    }

    public void reproducir(String url, float velocidad, Resultado r) {
        detener();
        final int miTurno = ++turno;
        new Thread(() -> {
            File f = archivoLocal(url);
            boolean ok = f.exists() && f.length() > 0 || descargar(url, f);
            principal.post(() -> {
                if (miTurno != turno) return;
                if (!ok) {
                    r.listo(false);
                    return;
                }
                r.listo(sonar(f, velocidad));
            });
        }).start();
    }

    private boolean sonar(File f, float velocidad) {
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            mp.setDataSource(f.getAbsolutePath());
            mp.prepare();
            mp.setPlaybackParams(new PlaybackParams().setSpeed(velocidad).setPitch(1.0f));
            mp.setOnCompletionListener(m -> {
                m.release();
                if (reproductor == m) reproductor = null;
            });
            reproductor = mp;
            mp.start();
            return true;
        } catch (Exception e) {
            f.delete(); // archivo dañado: se descarga de nuevo la próxima vez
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
    }

    private File archivoLocal(String url) {
        File dir = new File(ctx.getFilesDir(), "audio");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        String ext = url.endsWith(".ogg") ? ".ogg" : ".mp3";
        return new File(dir, hash(url) + ext);
    }

    private static boolean descargar(String url, File destino) {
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
