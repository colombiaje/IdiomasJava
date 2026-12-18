package com.colombiaje.idiomas;

import android.content.Context;

import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Palabras y frases guardadas con su oración de contexto, y su repaso con
 * repetición espaciada (método §7.3). Archivo files/vocabulario.json:
 * {"items": {clave: {t, tipo ("p"|"f"), ctx, def, doc, docT, par, ini,
 *  rep, int (días), fac, prox (ms), creado, mod (ms), borrado,
 *  veces (repasos hechos), ult (ms del último repaso)}}}
 * clave = texto en minúsculas. Se sincroniza por Drive (vocabulario.datos):
 * gana la versión con "mod" más reciente; los borrados quedan como marca.
 */
final class Vocabulario {

    static final int OTRA_VEZ = 0, BIEN = 1, FACIL = 2;
    private static final long DIA = 24L * 60 * 60 * 1000;
    private static JSONObject items; // caché en memoria

    private Vocabulario() { }

    private static File archivo(Context c) {
        return new File(c.getFilesDir(), "vocabulario.json");
    }

    private static synchronized JSONObject items(Context c) {
        if (items != null) return items;
        try (FileInputStream in = new FileInputStream(archivo(c))) {
            byte[] b = new byte[(int) archivo(c).length()];
            int n = 0;
            while (n < b.length) {
                int r = in.read(b, n, b.length - n);
                if (r < 0) break;
                n += r;
            }
            items = new JSONObject(new String(b, 0, n, StandardCharsets.UTF_8)).optJSONObject("items");
        } catch (Exception e) {
            items = null;
        }
        if (items == null) items = new JSONObject();
        return items;
    }

    private static synchronized void guardarArchivo(Context c) {
        try (FileOutputStream out = new FileOutputStream(archivo(c))) {
            out.write(new JSONObject().put("items", items(c)).toString().getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
    }

    static String clave(String texto) {
        return texto.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    /** true si ya está guardada (y no borrada). */
    static synchronized boolean existe(Context c, String texto) {
        JSONObject o = items(c).optJSONObject(clave(texto));
        return o != null && !o.optBoolean("borrado");
    }

    static synchronized void guardar(Context c, String texto, boolean frase, String contexto,
                                     String definicion, String doc, String docTitulo,
                                     int parrafo, int inicio) {
        try {
            long ahora = System.currentTimeMillis();
            JSONObject o = new JSONObject()
                    .put("t", texto.trim().replaceAll("\\s+", " "))
                    .put("tipo", frase ? "f" : "p")
                    .put("ctx", contexto)
                    .put("doc", doc)
                    .put("docT", docTitulo == null ? "" : docTitulo)
                    .put("par", parrafo)
                    .put("ini", inicio)
                    .put("rep", 0).put("int", 0).put("fac", 2.5)
                    .put("prox", ahora)
                    .put("creado", ahora)
                    .put("mod", ahora);
            if (definicion != null && !definicion.isEmpty()) o.put("def", definicion);
            items(c).put(clave(texto), o);
            guardarArchivo(c);
        } catch (Exception ignored) { }
    }

    /** Se marca como borrada (para que el borrado llegue a los otros equipos). */
    static synchronized void borrar(Context c, String texto) {
        try {
            JSONObject o = items(c).optJSONObject(clave(texto));
            if (o == null) return;
            o.put("borrado", true).put("mod", System.currentTimeMillis());
            guardarArchivo(c);
        } catch (Exception ignored) { }
    }

    /** Fin del día de hoy (lo que vence antes se repasa hoy). */
    private static long finDeHoy() {
        Calendar k = Calendar.getInstance();
        k.set(Calendar.HOUR_OF_DAY, 23);
        k.set(Calendar.MINUTE, 59);
        k.set(Calendar.SECOND, 59);
        return k.getTimeInMillis();
    }

    /** Pendientes de hoy, los más atrasados primero. */
    static synchronized List<JSONObject> pendientes(Context c) {
        List<JSONObject> l = new ArrayList<>();
        long fin = finDeHoy();
        Iterator<String> it = items(c).keys();
        while (it.hasNext()) {
            JSONObject o = items(c).optJSONObject(it.next());
            if (o != null && !o.optBoolean("borrado") && o.optLong("prox") <= fin) l.add(o);
        }
        l.sort((a, b) -> Long.compare(a.optLong("prox"), b.optLong("prox")));
        return l;
    }

    static synchronized int total(Context c) {
        int n = 0;
        Iterator<String> it = items(c).keys();
        while (it.hasNext()) {
            JSONObject o = items(c).optJSONObject(it.next());
            if (o != null && !o.optBoolean("borrado")) n++;
        }
        return n;
    }

    /**
     * Califica el recuerdo (SM-2 simplificado). Devuelve los días hasta el
     * próximo repaso (0 = vuelve en esta misma sesión).
     */
    static synchronized int calificar(Context c, String texto, int nota) {
        try {
            JSONObject o = items(c).optJSONObject(clave(texto));
            if (o == null) return 0;
            int[] r = siguiente(o, nota);
            int dias = r[0], rep = r[1];
            double fac = o.optDouble("fac", 2.5);
            if (nota == OTRA_VEZ) fac = Math.max(1.3, fac - 0.2);
            else if (nota == FACIL) fac = Math.min(3.5, fac + 0.15);
            long ahora = System.currentTimeMillis();
            long prox = dias == 0 ? ahora : inicioDeDia(ahora + dias * DIA);
            o.put("rep", rep).put("int", dias).put("fac", fac).put("prox", prox).put("mod", ahora)
                    .put("veces", o.optInt("veces") + 1).put("ult", ahora);
            guardarArchivo(c);
            return dias;
        } catch (Exception e) {
            return 0;
        }
    }

    /** Días hasta el próximo repaso y nuevo "rep" según la nota (sin guardar nada). */
    static int[] siguiente(JSONObject o, int nota) {
        int rep = o.optInt("rep"), dias = o.optInt("int");
        double fac = o.optDouble("fac", 2.5);
        if (nota == OTRA_VEZ) {
            return new int[]{0, 0};
        } else if (nota == BIEN) {
            dias = rep == 0 ? 1 : rep == 1 ? 3 : (int) Math.round(Math.max(1, dias) * fac);
        } else {
            dias = rep == 0 ? 3 : rep == 1 ? 7 : (int) Math.round(Math.max(1, dias) * fac * 1.3);
        }
        return new int[]{dias, rep + 1};
    }

    /** Todo lo guardado (sin borrados). */
    static synchronized List<JSONObject> todos(Context c) {
        List<JSONObject> l = new ArrayList<>();
        Iterator<String> it = items(c).keys();
        while (it.hasNext()) {
            JSONObject o = items(c).optJSONObject(it.next());
            if (o != null && !o.optBoolean("borrado")) l.add(o);
        }
        return l;
    }

    static long inicioDeHoy() {
        return inicioDeDia(System.currentTimeMillis());
    }

    static long finDelDia() {
        return finDeHoy();
    }

    /**
     * Una canción perdió líneas (al sincronizar se saltaron las que no se cantan):
     * actualiza el número de línea de lo guardado desde ella. mapa[vieja] = nueva.
     */
    static synchronized void reubicarCancion(Context c, String doc, int[] mapa) {
        try {
            boolean cambio = false;
            long ahora = System.currentTimeMillis();
            Iterator<String> it = items(c).keys();
            while (it.hasNext()) {
                JSONObject o = items(c).optJSONObject(it.next());
                if (o == null || !doc.equals(o.optString("doc"))) continue;
                int par = o.optInt("par", 0);
                if (par >= 0 && par < mapa.length && mapa[par] != par) {
                    o.put("par", mapa[par]).put("mod", ahora);
                    cambio = true;
                }
            }
            if (cambio) guardarArchivo(c);
        } catch (Exception ignored) { }
    }

    private static long inicioDeDia(long ms) {
        Calendar k = Calendar.getInstance();
        k.setTimeInMillis(ms);
        k.set(Calendar.HOUR_OF_DAY, 0);
        k.set(Calendar.MINUTE, 0);
        k.set(Calendar.SECOND, 0);
        k.set(Calendar.MILLISECOND, 0);
        return k.getTimeInMillis();
    }

    /** Mezcla con lo de Drive (gana "mod" más reciente) y devuelve lo que hay que subir. */
    static synchronized JSONObject mezclar(Context c, JSONObject remoto) {
        try {
            JSONObject loc = items(c);
            JSONObject rem = remoto == null ? null : remoto.optJSONObject("items");
            if (rem != null) {
                Iterator<String> it = rem.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    JSONObject r = rem.optJSONObject(k), l = loc.optJSONObject(k);
                    if (r != null && (l == null || r.optLong("mod") > l.optLong("mod"))) loc.put(k, r);
                }
                guardarArchivo(c);
            }
            return new JSONObject().put("items", loc);
        } catch (Exception e) {
            return new JSONObject();
        }
    }
}
