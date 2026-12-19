package com.colombiaje.idiomas;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Búsqueda de letras en LRCLIB (lrclib.net, API pública y gratuita, sin clave).
 * Devuelve letras sincronizadas (LRC) cuando existen; si no, el texto plano.
 */
final class Lrclib {

    private Lrclib() { }

    static final class Resultado {
        String pista, artista, sincronizada, plana;
        int duracion; // segundos

        String letra() {
            return sincronizada != null ? sincronizada : plana;
        }
    }

    /** Busca por texto libre (título y artista). Lanza excepción si no hay red. */
    static List<Resultado> buscar(String consulta) throws Exception {
        URL url = new URL("https://lrclib.net/api/search?q="
                + URLEncoder.encode(consulta.trim(), "UTF-8"));
        HttpURLConnection c = (HttpURLConnection) url.openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(15000);
        c.setRequestProperty("User-Agent", "Cratilo/1.0 (https://github.com/colombiaje/IdiomasJava)");
        try {
            if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
            String cuerpo;
            try (InputStream in = c.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) != -1) out.write(b, 0, n);
                cuerpo = new String(out.toByteArray(), StandardCharsets.UTF_8);
            }
            JSONArray a = new JSONArray(cuerpo);
            List<Resultado> sinc = new ArrayList<>(), planas = new ArrayList<>();
            for (int i = 0; i < a.length() && i < 40; i++) {
                JSONObject o = a.getJSONObject(i);
                if (o.optBoolean("instrumental")) continue;
                Resultado r = new Resultado();
                r.pista = o.optString("trackName", "");
                r.artista = o.optString("artistName", "");
                r.duracion = (int) Math.round(o.optDouble("duration", 0));
                r.sincronizada = texto(o, "syncedLyrics");
                r.plana = texto(o, "plainLyrics");
                if (r.letra() == null) continue;
                (r.sincronizada != null ? sinc : planas).add(r);
            }
            sinc.addAll(planas); // primero las sincronizadas
            return sinc;
        } finally {
            c.disconnect();
        }
    }

    private static String texto(JSONObject o, String k) {
        if (o.isNull(k)) return null;
        String s = o.optString(k, "").trim();
        return s.isEmpty() ? null : s;
    }
}
