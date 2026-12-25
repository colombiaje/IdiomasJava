package com.colombiaje.idiomas;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.TimeZone;
import java.util.UUID;

/**
 * Consumo mensual del plan gratuito de Azure (F0), contado por la app.
 * {"meses": {"2026-12": {"<equipo>": {"seg": n, "car": n}}}}. Cada equipo suma en su propia
 * casilla; al sincronizar con Drive se queda el mayor valor de cada casilla y el total es la suma.
 * Va en noBackupFilesDir para que una copia de seguridad no repita el identificador del equipo.
 */
final class ConsumoAzure {

    static final int LIMITE_SEG = 5 * 3600;
    static final int LIMITE_CAR = 500_000;
    static final int TOPE = 95; // por ciento: desde aquí la app deja de usar Azure

    private static JSONObject datos;

    private ConsumoAzure() { }

    private static String mes() {
        SimpleDateFormat f = new SimpleDateFormat("yyyy-MM", Locale.ROOT);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date());
    }

    private static File archivo(Context c) {
        return new File(c.getNoBackupFilesDir(), "consumo_azure.json");
    }

    private static synchronized JSONObject datos(Context c) {
        if (datos == null) {
            try {
                datos = new JSONObject(new String(Files.readAllBytes(archivo(c).toPath()), StandardCharsets.UTF_8));
            } catch (Exception e) {
                datos = new JSONObject();
            }
            try {
                if (!datos.has("equipo")) datos.put("equipo", UUID.randomUUID().toString().substring(0, 8));
                if (!datos.has("meses")) datos.put("meses", new JSONObject());
            } catch (Exception ignored) { }
        }
        return datos;
    }

    private static void guardar(Context c) {
        File tmp = new File(archivo(c).getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(datos.toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            return;
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.renameTo(archivo(c));
    }

    private static synchronized void sumar(Context c, String campo, int n, String nota) {
        try {
            JSONObject d = datos(c), meses = d.getJSONObject("meses");
            JSONObject m = meses.optJSONObject(mes());
            if (m == null) meses.put(mes(), m = new JSONObject());
            JSONObject e = m.optJSONObject(d.getString("equipo"));
            if (e == null) m.put(d.getString("equipo"), e = new JSONObject());
            e.put(campo, e.optInt(campo) + n);
            // Últimos gastos de este equipo, para saber en qué se fue la cuota (no se sincroniza)
            org.json.JSONArray antes = d.optJSONArray("ultimos"), l = new org.json.JSONArray();
            l.put(new JSONObject().put("t", System.currentTimeMillis()).put("c", campo).put("n", n).put("d", nota));
            for (int i = 0; antes != null && i < antes.length() && i < 7; i++) l.put(antes.get(i));
            d.put("ultimos", l);
            guardar(c);
        } catch (Exception ignored) { }
    }

    static void sumarSegundos(Context c, int s, String nota) {
        sumar(c, "seg", s, nota);
    }

    static void sumarCaracteres(Context c, int n, String nota) {
        sumar(c, "car", n, nota);
    }

    /** "7:21 · Voz 124 · «And being…» Ava", del más reciente al más antiguo; "" si no hay. */
    static synchronized String ultimos(Context c) {
        org.json.JSONArray l = datos(c).optJSONArray("ultimos");
        StringBuilder b = new StringBuilder();
        for (int i = 0; l != null && i < l.length(); i++) {
            JSONObject o = l.optJSONObject(i);
            if (o == null) continue;
            boolean voz = "car".equals(o.optString("c"));
            b.append(b.length() == 0 ? "" : "\n")
                    .append(new SimpleDateFormat("d MMM H:mm", new Locale("es")).format(new Date(o.optLong("t"))))
                    .append(" · ").append(voz ? "Voz " : "Evaluar ").append(o.optInt("n")).append(voz ? " car." : " s")
                    .append(" · ").append(o.optString("d"));
        }
        return b.toString();
    }

    /** ¿Caben estos caracteres de voz sin pasar del tope? */
    static boolean cabeVoz(Context c, int n) {
        return (caracteres(c) + (long) n) * 100 <= (long) LIMITE_CAR * TOPE;
    }

    private static synchronized int total(Context c, String campo) {
        int t = 0;
        JSONObject meses = datos(c).optJSONObject("meses");
        JSONObject m = meses == null ? null : meses.optJSONObject(mes());
        if (m == null) return 0;
        for (Iterator<String> it = m.keys(); it.hasNext(); ) {
            JSONObject e = m.optJSONObject(it.next());
            if (e != null) t += e.optInt(campo);
        }
        return t;
    }

    static int segundos(Context c) {
        return total(c, "seg");
    }

    static int caracteres(Context c) {
        return total(c, "car");
    }

    /** ¿Caben estos segundos sin pasar del tope? */
    static boolean cabe(Context c, int seg) {
        return (segundos(c) + (long) seg) * 100 <= (long) LIMITE_SEG * TOPE;
    }

    /** 90 o 70 si se acaba de pasar ese nivel y no se había avisado este mes; 0 si no hay aviso. */
    static synchronized int avisoNuevo(Context c, boolean voz) {
        int p = (int) (voz ? caracteres(c) * 100L / LIMITE_CAR : segundos(c) * 100L / LIMITE_SEG);
        int nivel = p >= 90 ? 90 : p >= 70 ? 70 : 0;
        if (nivel == 0) return 0;
        android.content.SharedPreferences sp = c.getSharedPreferences("azure", Context.MODE_PRIVATE);
        String clave = (voz ? "aviso_voz_" : "aviso_") + mes();
        if (sp.getInt(clave, 0) >= nivel) return 0;
        sp.edit().putInt(clave, nivel).apply();
        return nivel;
    }

    /** Mezcla con lo de Drive (mayor valor por equipo y mes) y devuelve lo que hay que subir. */
    static synchronized JSONObject mezclar(Context c, JSONObject remoto) throws Exception {
        JSONObject meses = datos(c).getJSONObject("meses");
        JSONObject rm = remoto == null ? null : remoto.optJSONObject("meses");
        if (rm != null) {
            for (Iterator<String> i = rm.keys(); i.hasNext(); ) {
                String mes = i.next();
                JSONObject r = rm.optJSONObject(mes);
                if (r == null) continue;
                JSONObject l = meses.optJSONObject(mes);
                if (l == null) meses.put(mes, l = new JSONObject());
                for (Iterator<String> k = r.keys(); k.hasNext(); ) {
                    String eq = k.next();
                    JSONObject a = r.optJSONObject(eq), b = l.optJSONObject(eq);
                    if (a == null) continue;
                    if (b == null) l.put(eq, b = new JSONObject());
                    b.put("seg", Math.max(a.optInt("seg"), b.optInt("seg")));
                    b.put("car", Math.max(a.optInt("car"), b.optInt("car")));
                }
            }
            guardar(c);
        }
        return new JSONObject().put("meses", new JSONObject(meses.toString()));
    }
}
