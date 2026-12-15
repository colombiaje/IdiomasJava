package com.colombiaje.idiomas;

import android.content.Context;
import android.database.sqlite.SQLiteDatabase;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPInputStream;

/**
 * Descarga el diccionario inglés completo (ingles.db.gz) del Release fijo
 * "diccionario" del repositorio público. Llamar fuera del hilo principal.
 */
final class DescargaDiccionario {

    private static final String API =
            "https://api.github.com/repos/colombiaje/IdiomasJava/releases/tags/diccionario";
    private static final String ARCHIVO = "ingles.db.gz";
    private static final String AGENTE =
            "Cratilo/0.1 (Android; https://github.com/colombiaje/IdiomasJava)";

    /** Datos del archivo publicado. */
    static final class Info {
        String url;
        long tamano;   // bytes comprimidos
        String fecha;  // AAAA-MM-DD de publicación
    }

    interface Progreso {
        void avance(long bytes, long total);
    }

    private DescargaDiccionario() { }

    /** Consulta el Release; null si no hay conexión o aún no está publicado. */
    static Info consultar() {
        HttpURLConnection c = null;
        try {
            c = abrir(API);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            if (c.getResponseCode() != 200) return null;
            JSONObject rel = new JSONObject(leerTexto(c.getInputStream()));
            JSONArray assets = rel.optJSONArray("assets");
            if (assets == null) return null;
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null || !ARCHIVO.equals(a.optString("name"))) continue;
                Info info = new Info();
                info.url = a.optString("browser_download_url");
                info.tamano = a.optLong("size", -1);
                String f = a.optString("updated_at", "");
                info.fecha = f.length() >= 10 ? f.substring(0, 10) : f;
                return info;
            }
            return null;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    /**
     * Descarga, descomprime, comprueba e instala. Devuelve null si salió bien,
     * o el mensaje de error. Si se cancela, devuelve "" y no toca lo instalado.
     */
    static String descargar(Context ctx, Info info, Progreso p, AtomicBoolean cancelado) {
        File dir = Diccionario.carpeta(ctx);
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        File tmp = new File(dir, "ingles.db.descarga");
        HttpURLConnection c = null;
        try {
            c = abrir(info.url);
            if (c.getResponseCode() != 200) return "HTTP " + c.getResponseCode();
            final long total = info.tamano > 0 ? info.tamano : c.getContentLengthLong();
            final long[] leidos = {0};
            InputStream contado = new FilterInputStream(c.getInputStream()) {
                @Override
                public int read(byte[] b, int off, int len) throws IOException {
                    int n = super.read(b, off, len);
                    if (n > 0) {
                        leidos[0] += n;
                        p.avance(leidos[0], total);
                    }
                    return n;
                }
            };
            try (InputStream in = new GZIPInputStream(contado, 65536);
                 OutputStream out = new FileOutputStream(tmp)) {
                byte[] buf = new byte[65536];
                int n;
                while ((n = in.read(buf)) != -1) {
                    if (cancelado.get()) return "";
                    out.write(buf, 0, n);
                }
            }
            // Comprobar que es una base válida antes de reemplazar la instalada
            SQLiteDatabase db = SQLiteDatabase.openDatabase(tmp.getPath(), null,
                    SQLiteDatabase.OPEN_READONLY);
            String palabras = Diccionario.meta(db, "palabras");
            db.close();
            if (palabras == null) return "archivo incompleto";

            Diccionario.cerrarCompleto();
            File destino = Diccionario.archivoCompleto(ctx);
            //noinspection ResultOfMethodCallIgnored
            destino.delete();
            if (!tmp.renameTo(destino)) return "no se pudo guardar";
            if (!Diccionario.reabrirCompleto(ctx)) return "no se pudo abrir";
            return null;
        } catch (Exception e) {
            return e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
        } finally {
            if (c != null) c.disconnect();
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    /** Borra el diccionario completo (queda el del Timeo y la caché). */
    static void borrar(Context ctx) {
        Diccionario.cerrarCompleto();
        //noinspection ResultOfMethodCallIgnored
        Diccionario.archivoCompleto(ctx).delete();
    }

    private static HttpURLConnection abrir(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", AGENTE);
        return c;
    }

    private static String leerTexto(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[16384];
            int n;
            while ((n = i.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
