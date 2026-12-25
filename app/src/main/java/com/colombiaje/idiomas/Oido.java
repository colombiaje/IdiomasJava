package com.colombiaje.idiomas;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Datos del ejercicio "Oído": contrastes y pares (assets/oido.txt) y avance (oido.json).
 * {"c": {"s|z": {"n": nivel, "due": día, "h": [9, 11], "t": ms}}, "x": {"ice|eyes": ms}}
 * x = pares que el usuario descartó porque no suenan bien. Se sincroniza por Drive.
 */
final class Oido {

    static final int PREGUNTAS = 12, META = 11;
    /** Días hasta el siguiente repaso después de cada sesión lograda. */
    private static final int[] DIAS = {1, 3, 7, 16};

    static final class Par {
        String a, b, audioA, audioB;

        String clave() {
            return a + "|" + b;
        }
    }

    static final class Contraste {
        String clave, signoA, signoB;
        final List<Par> pares = new ArrayList<>();
    }

    private static List<Contraste> lista;
    private static JSONObject datos;

    private Oido() { }

    static synchronized List<Contraste> contrastes(Context c) {
        if (lista != null) return lista;
        List<Contraste> r = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                c.getAssets().open("oido.txt"), StandardCharsets.UTF_8))) {
            String l;
            Contraste x = null;
            while ((l = in.readLine()) != null) {
                if (l.startsWith("#") || l.trim().isEmpty()) continue;
                if (l.startsWith("C: ")) {
                    x = new Contraste();
                    x.clave = l.substring(3).trim();
                    String[] s = x.clave.split("\\|");
                    x.signoA = s[0];
                    x.signoB = s[1];
                    r.add(x);
                } else if (x != null) {
                    String[] s = l.split("\\|");
                    if (s.length != 4) continue;
                    Par p = new Par();
                    p.a = s[0];
                    p.b = s[1];
                    p.audioA = s[2];
                    p.audioB = s[3];
                    x.pares.add(p);
                }
            }
        } catch (Exception ignored) { }
        return lista = r;
    }

    /** Contraste que entrena ese signo, o null. */
    static Contraste con(Context c, String signo) {
        for (Contraste x : contrastes(c)) if (x.signoA.equals(signo) || x.signoB.equals(signo)) return x;
        return null;
    }

    // ---------- Avance ----------

    private static File archivo(Context c) {
        return new File(c.getFilesDir(), "oido.json");
    }

    private static synchronized JSONObject datos(Context c) {
        if (datos == null) {
            try {
                datos = new JSONObject(new String(Files.readAllBytes(archivo(c).toPath()), StandardCharsets.UTF_8));
            } catch (Exception e) {
                datos = new JSONObject();
            }
            try {
                if (!datos.has("c")) datos.put("c", new JSONObject());
                if (!datos.has("x")) datos.put("x", new JSONObject());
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

    private static long hoy() {
        return LocalDate.now().toEpochDay();
    }

    private static JSONObject estado(Context c, String clave) {
        return datos(c).optJSONObject("c").optJSONObject(clave);
    }

    /** Días que faltan para el repaso (0 o menos = para hoy); null si nunca se ha hecho. */
    static synchronized Integer faltan(Context c, String clave) {
        JSONObject e = estado(c, clave);
        return e == null ? null : (int) (e.optLong("due") - hoy());
    }

    /** Aciertos de las últimas sesiones, de la más antigua a la más reciente. */
    static synchronized List<Integer> historia(Context c, String clave) {
        List<Integer> r = new ArrayList<>();
        JSONObject e = estado(c, clave);
        JSONArray h = e == null ? null : e.optJSONArray("h");
        for (int i = 0; h != null && i < h.length(); i++) r.add(h.optInt(i));
        return r;
    }

    static synchronized int paraHoy(Context c) {
        int n = 0;
        for (Contraste x : contrastes(c)) {
            Integer f = faltan(c, x.clave);
            if (f != null && f <= 0) n++;
        }
        return n;
    }

    /** Guarda la sesión y devuelve en cuántos días vuelve. */
    static synchronized int terminar(Context c, String clave, int aciertos) {
        try {
            JSONObject e = estado(c, clave);
            boolean nuevo = e == null;
            if (nuevo) datos(c).getJSONObject("c").put(clave, e = new JSONObject());
            boolean tocaba = nuevo || e.optLong("due") <= hoy();
            int nivel = e.optInt("n");
            if (aciertos < META) {
                e.put("n", 0).put("due", hoy() + 1);
            } else if (tocaba) {
                // Practicar antes de tiempo no adelanta el nivel
                e.put("n", nivel + 1).put("due", hoy() + DIAS[Math.min(nivel, DIAS.length - 1)]);
            }
            JSONArray h = new JSONArray();
            List<Integer> antes = historia(c, clave);
            for (int i = Math.max(0, antes.size() - 9); i < antes.size(); i++) h.put(antes.get(i));
            h.put(aciertos);
            e.put("h", h).put("t", System.currentTimeMillis());
            guardar(c);
            return (int) (e.getLong("due") - hoy());
        } catch (Exception e) {
            return 1;
        }
    }

    static synchronized void descartar(Context c, Par p) {
        try {
            datos(c).getJSONObject("x").put(p.clave(), System.currentTimeMillis());
            guardar(c);
        } catch (Exception ignored) { }
    }

    static synchronized List<Par> disponibles(Context c, Contraste x) {
        List<Par> r = new ArrayList<>();
        for (Par p : x.pares) if (!datos(c).optJSONObject("x").has(p.clave())) r.add(p);
        return r.size() < 4 ? new ArrayList<>(x.pares) : r;
    }

    /** Mezcla con lo de Drive: en cada contraste vale la sesión más reciente; los descartes se suman. */
    static synchronized JSONObject mezclar(Context c, JSONObject remoto) throws Exception {
        JSONObject d = datos(c);
        for (String g : new String[]{"c", "x"}) {
            JSONObject r = remoto == null ? null : remoto.optJSONObject(g), l = d.getJSONObject(g);
            if (r == null) continue;
            for (Iterator<String> i = r.keys(); i.hasNext(); ) {
                String k = i.next();
                if (g.equals("x")) {
                    if (!l.has(k)) l.put(k, r.get(k));
                } else {
                    JSONObject a = r.optJSONObject(k), b = l.optJSONObject(k);
                    if (a != null && (b == null || a.optLong("t") > b.optLong("t"))) l.put(k, a);
                }
            }
        }
        if (remoto != null) guardar(c);
        return new JSONObject(d.toString());
    }
}
