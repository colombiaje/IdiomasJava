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
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Datos del ejercicio "Oído": contrastes y pares (assets/oido.txt) y avance (oido.json).
 * {"c": {"s|z": {"n": logros, "k": sesiones hechas, "g": total de sesiones al terminar la última,
 * "h": [9, 11], "t": ms}}, "x": {"ice|eyes": ms}}. El avance es por sesiones, no por días (decisión de
 * Jorge, 27 dic 2026): cada quien practica con la intensidad que quiera.
 * x = pares que el usuario descartó porque no suenan bien. Se sincroniza por Drive.
 */
final class Oido {

    static final int PREGUNTAS = 12, META = 11;
    /** Sesiones logradas para dominar una pareja, y sesiones de otras parejas hasta su control. */
    static final int LOGROS = 5, CONTROL = 10;

    /** Qué pasó al terminar una sesión. */
    static final int NO_SUMA = 0, SUMA = 1, DOMINADA = 2, CONTROL_BIEN = 3, CONTROL_BAJA = 4;

    static final class Par {
        String a, b, audioA, audioB;

        String clave() {
            return a + "|" + b;
        }
    }

    static final class Contraste {
        String clave, signoA, signoB, es = "", en = "", muestra = "";
        final List<Par> pares = new ArrayList<>();

        /** Par con el que se presenta (ship / sheep). */
        Par principal() {
            for (Par p : pares) if (p.clave().equals(muestra)) return p;
            return pares.get(0);
        }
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
                } else if (x != null && l.startsWith("P: ")) {
                    x.muestra = l.substring(3).trim();
                } else if (x != null && l.startsWith("ES: ")) {
                    x.es = l.substring(4).trim();
                } else if (x != null && l.startsWith("EN: ")) {
                    x.en = l.substring(4).trim();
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

    private static JSONObject estado(Context c, String clave) {
        return datos(c).optJSONObject("c").optJSONObject(clave);
    }

    static synchronized int logros(Context c, String clave) {
        JSONObject e = estado(c, clave);
        return e == null ? 0 : Math.min(LOGROS, e.optInt("n"));
    }

    private static int sesiones(JSONObject e) {
        if (e == null) return 0;
        JSONArray h = e.optJSONArray("h");
        return e.optInt("k", h == null ? 0 : h.length()); // la build 66 no guardaba "k"
    }

    /** Sesiones hechas en esa pareja. */
    static synchronized int sesiones(Context c, String clave) {
        return sesiones(estado(c, clave));
    }

    private static int total(Context c) {
        int n = 0;
        for (Contraste x : contrastes(c)) n += sesiones(estado(c, x.clave));
        return n;
    }

    /** Dominada hace CONTROL sesiones o más: conviene comprobar que se mantiene. */
    static synchronized boolean tocaControl(Context c, String clave) {
        JSONObject e = estado(c, clave);
        return e != null && logros(c, clave) >= LOGROS && total(c) - e.optInt("g") >= CONTROL;
    }

    static synchronized int dominadas(Context c) {
        int n = 0;
        for (Contraste x : contrastes(c)) if (logros(c, x.clave) >= LOGROS) n++;
        return n;
    }

    /**
     * Pareja que conviene ahora: un control pendiente; si no, alternar entre dos parejas en curso
     * (la que lleva más tiempo sin practicarse); si hay menos de dos, la siguiente nueva.
     */
    static synchronized Contraste sugerida(Context c) {
        Contraste control = null, curso = null, nueva = null, reciente = null;
        long tCurso = Long.MAX_VALUE, tReciente = 0;
        int enCurso = 0;
        for (Contraste x : contrastes(c)) {
            JSONObject e = estado(c, x.clave);
            long t = e == null ? 0 : e.optLong("t");
            if (t > tReciente) {
                tReciente = t;
                reciente = x;
            }
            if (tocaControl(c, x.clave) && control == null) control = x;
            if (sesiones(e) == 0) {
                if (nueva == null) nueva = x;
            } else if (logros(c, x.clave) < LOGROS) {
                enCurso++;
                if (t < tCurso) {
                    tCurso = t;
                    curso = x;
                }
            }
        }
        if (control != null) return control;
        if (enCurso < 2 && nueva != null && (curso == null || curso == reciente)) return nueva;
        if (curso != null) return curso;
        return nueva != null ? nueva : reciente;
    }

    /** Aciertos de las últimas sesiones, de la más antigua a la más reciente. */
    static synchronized List<Integer> historia(Context c, String clave) {
        List<Integer> r = new ArrayList<>();
        JSONObject e = estado(c, clave);
        JSONArray h = e == null ? null : e.optJSONArray("h");
        for (int i = 0; h != null && i < h.length(); i++) r.add(h.optInt(i));
        return r;
    }

    /** Guarda la sesión y dice qué pasó (NO_SUMA, SUMA, DOMINADA, CONTROL_BIEN o CONTROL_BAJA). */
    static synchronized int terminar(Context c, String clave, int aciertos) {
        try {
            JSONObject e = estado(c, clave);
            int antes = logros(c, clave), hechas = sesiones(e);
            List<Integer> previas = historia(c, clave);
            if (e == null) datos(c).getJSONObject("c").put(clave, e = new JSONObject());
            boolean bien = aciertos >= META;
            // Una sesión floja no borra lo logrado; solo una dominada baja un paso
            int n = bien ? Math.min(LOGROS, antes + 1) : antes >= LOGROS ? LOGROS - 1 : antes;
            JSONArray h = new JSONArray();
            for (int i = Math.max(0, previas.size() - 9); i < previas.size(); i++) h.put(previas.get(i));
            h.put(aciertos);
            e.put("n", n).put("h", h).put("k", hechas + 1).put("t", System.currentTimeMillis());
            e.remove("due");
            e.put("g", total(c));
            guardar(c);
            if (antes >= LOGROS) return bien ? CONTROL_BIEN : CONTROL_BAJA;
            return !bien ? NO_SUMA : n >= LOGROS ? DOMINADA : SUMA;
        } catch (Exception e) {
            return NO_SUMA;
        }
    }

    /** La pareja vuelve a cero logros; el número de sesiones hechas se conserva. */
    static synchronized void reiniciar(Context c, String clave) {
        try {
            JSONObject e = estado(c, clave);
            if (e == null) return;
            e.put("k", sesiones(e)).put("n", 0).put("h", new JSONArray()).put("t", System.currentTimeMillis());
            guardar(c);
        } catch (Exception ignored) { }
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
                    if (a == null) continue;
                    int hechas = Math.max(sesiones(a), sesiones(b));
                    if (b == null || a.optLong("t") > b.optLong("t")) l.put(k, b = a);
                    b.put("k", hechas);
                }
            }
        }
        if (remoto != null) guardar(c);
        return new JSONObject(d.toString());
    }
}
