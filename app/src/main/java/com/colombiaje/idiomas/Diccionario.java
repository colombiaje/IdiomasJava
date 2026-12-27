package com.colombiaje.idiomas;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.RelativeSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;

import androidx.core.content.ContextCompat;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Diccionario abierto (Wiktionary vía kaikki.org), sin costo. Se consulta en orden:
 * 1) diccionario completo descargado (files/diccionario/ingles.db, SQLite,
 *    herramientas/generar_db.py, Release "diccionario");
 * 2) el del Timeo incluido en el APK (assets/diccionario/ingles.json);
 * 3) caché de palabras consultadas en línea (files/diccionario/cache.db);
 * 4) consulta en línea a kaikki.org (DiccionarioEnLinea), que se guarda en la caché.
 */
public class Diccionario {

    private static final String ARCHIVO = "diccionario/ingles.json";
    private static JSONObject palabras;   // Timeo (assets), se carga una sola vez
    private static String fuente = "Wiktionary";
    private static SQLiteDatabase completo; // descargado (puede no existir)
    private static SQLiteDatabase cache;    // consultas en línea
    private static final Set<String> enCurso = new HashSet<>();

    /** Resultado de una consulta en línea. */
    public enum EnLinea { ENCONTRADA, NO_EXISTE, SIN_RED, EN_CURSO }

    static File carpeta(Context ctx) {
        return new File(ctx.getFilesDir(), "diccionario");
    }

    static File archivoCompleto(Context ctx) {
        return new File(carpeta(ctx), "ingles.db");
    }

    /** Carga los diccionarios (llamar fuera del hilo principal). */
    public static synchronized boolean cargar(Context ctx) {
        abrirBases(ctx);
        if (palabras != null) return true;
        try (InputStream in = ctx.getAssets().open(ARCHIVO)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            JSONObject json = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            fuente = json.optString("fuente", fuente);
            palabras = json.getJSONObject("palabras");
            return true;
        } catch (Exception e) {
            return listo();
        }
    }

    private static synchronized void abrirBases(Context ctx) {
        if (completo == null) {
            File f = archivoCompleto(ctx);
            if (f.exists()) {
                try {
                    completo = SQLiteDatabase.openDatabase(f.getPath(), null,
                            SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                } catch (Exception e) {
                    completo = null;
                }
            }
        }
        if (cache == null) {
            try {
                File dir = carpeta(ctx);
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                cache = SQLiteDatabase.openOrCreateDatabase(new File(dir, "cache.db"), null);
                cache.execSQL("CREATE TABLE IF NOT EXISTS palabras "
                        + "(w TEXT PRIMARY KEY, j TEXT NOT NULL) WITHOUT ROWID");
            } catch (Exception e) {
                cache = null;
            }
        }
    }

    /** Cierra el diccionario completo (antes de reemplazarlo o borrarlo). */
    static synchronized void cerrarCompleto() {
        if (completo != null) {
            try { completo.close(); } catch (Exception ignored) { }
            completo = null;
        }
    }

    /** Reabre el diccionario completo después de instalarlo. */
    static synchronized boolean reabrirCompleto(Context ctx) {
        cerrarCompleto();
        abrirBases(ctx);
        return completo != null;
    }

    /** "palabras|fecha" del diccionario completo instalado, o null. */
    static synchronized String[] infoCompleto() {
        if (completo == null) return null;
        String n = meta(completo, "palabras"), f = meta(completo, "fecha");
        return new String[]{n == null ? "?" : n, f == null ? "?" : f};
    }

    static String meta(SQLiteDatabase db, String k) {
        try (Cursor c = db.rawQuery("SELECT v FROM meta WHERE k=?", new String[]{k})) {
            return c.moveToFirst() ? c.getString(0) : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static synchronized boolean listo() {
        return palabras != null || completo != null;
    }

    private static JSONArray leer(SQLiteDatabase db, String w) {
        if (db == null) return null;
        try (Cursor c = db.rawQuery("SELECT j FROM palabras WHERE w=?", new String[]{w})) {
            return c.moveToFirst() ? new JSONArray(c.getString(0)) : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static synchronized void guardarCache(String w, JSONArray a) {
        if (cache == null) return;
        try {
            cache.execSQL("INSERT OR REPLACE INTO palabras (w, j) VALUES (?, ?)",
                    new Object[]{w, a.toString()});
        } catch (Exception ignored) { }
    }

    /** true si la palabra no está en el equipo y vale la pena buscarla en línea. */
    public static synchronized boolean necesitaConsulta(String w) {
        if (w == null || w.trim().isEmpty() || buscar(w) != null) return false;
        if (enCurso.contains(w)) return true;
        for (String c : candidatas(w)) {
            JSONArray a = leer(cache, c);
            if (a == null) return true; // esta forma no se ha consultado
        }
        return false; // todas las formas ya se consultaron y no existen
    }

    /**
     * Busca la palabra en Wiktionary (kaikki.org) y la guarda en la caché,
     * con su lema si es una forma flexionada. Bloquea: llamar en segundo plano.
     */
    public static EnLinea consultarEnLinea(String w) {
        synchronized (Diccionario.class) {
            if (!enCurso.add(w)) return EnLinea.EN_CURSO; // ya hay otra consulta igual
        }
        try {
            boolean faltoRed = false;
            for (String c : candidatas(w)) {
                JSONArray r = DiccionarioEnLinea.consultar(c);
                if (r == null) {
                    faltoRed = true;
                    continue;
                }
                guardarCache(c, r);
                if (r.length() == 0) continue;
                String lema = lemaDe(r);
                if (lema != null && buscarSinc(lema) == null) {
                    JSONArray l = DiccionarioEnLinea.consultar(lema);
                    if (l != null) guardarCache(lema, l);
                }
                return EnLinea.ENCONTRADA;
            }
            return faltoRed ? EnLinea.SIN_RED : EnLinea.NO_EXISTE;
        } finally {
            synchronized (Diccionario.class) {
                enCurso.remove(w);
            }
        }
    }

    private static String lemaDe(JSONArray entradas) {
        for (int k = 0; k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            String of = e == null ? "" : e.optString("of", "");
            if (!of.isEmpty()) return of;
        }
        return null;
    }

    private static synchronized JSONArray buscarSinc(String w) {
        return buscar(w);
    }

    /** Formas a buscar: tal cual, minúscula, sin 's, partes con guion. */
    private static List<String> candidatas(String w) {
        Set<String> c = new LinkedHashSet<>();
        String base = w.replace('’', '\'');
        c.add(base);
        c.add(base.toLowerCase());
        for (String v : new ArrayList<>(c)) {
            if (v.endsWith("'s")) c.add(v.substring(0, v.length() - 2));
        }
        if (base.contains("-")) {
            c.add(base.replace("-", ""));
            c.add(base.toLowerCase().replace("-", ""));
        }
        return new ArrayList<>(c);
    }

    private static synchronized JSONArray buscar(String w) {
        for (String c : candidatas(w)) {
            JSONArray a = leer(completo, c);
            if (a == null && palabras != null) a = palabras.optJSONArray(c);
            if (a == null) a = leer(cache, c);
            if (a != null && a.length() > 0) return a;
        }
        return null;
    }

    /**
     * Grabación de voz humana de la palabra exacta (no la del lema, que se
     * pronuncia distinto): {variante, url} o null. US primero.
     */
    /** Primera definición en inglés de la palabra (o de su forma base); null si no hay. */
    public static synchronized String definicion(String palabra) {
        JSONArray entradas = buscar(palabra);
        if (entradas == null) return null;
        String lema = null;
        for (int k = 0; k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            if (e == null) continue;
            if (lema == null && !e.optString("of", "").isEmpty()) lema = e.optString("of");
            JSONArray def = e.optJSONArray("def");
            if (def != null && def.length() > 0 && e.optString("of", "").isEmpty()) return def.optString(0);
        }
        if (lema != null) {
            JSONArray le = buscar(lema);
            for (int k = 0; le != null && k < le.length(); k++) {
                JSONArray def = le.optJSONObject(k) == null ? null : le.optJSONObject(k).optJSONArray("def");
                if (def != null && def.length() > 0) return def.optString(0);
            }
        }
        JSONObject e = entradas.optJSONObject(0);
        JSONArray def = e == null ? null : e.optJSONArray("def");
        return def != null && def.length() > 0 ? def.optString(0) : null;
    }

    /** ¿Dos palabras se pronuncian igual (knight / night) según alguna de sus transcripciones? */
    static synchronized boolean suenanIgual(String a, String b) {
        Set<String> x = pronunciaciones(a);
        x.retainAll(pronunciaciones(b));
        return !x.isEmpty();
    }

    private static Set<String> pronunciaciones(String w) {
        Set<String> r = new HashSet<>();
        JSONArray entradas = buscar(w);
        for (int k = 0; entradas != null && k < entradas.length(); k++) {
            JSONArray ipa = entradas.optJSONObject(k) == null ? null : entradas.optJSONObject(k).optJSONArray("ipa");
            for (int i = 0; ipa != null && i < ipa.length(); i++) {
                JSONArray p = ipa.optJSONArray(i);
                if (p == null || !p.optString(1).startsWith("/")) continue;
                List<String> s = Sonidos.desglosar(p.optString(1));
                if (!s.isEmpty()) r.add(String.join(" ", s));
            }
        }
        return r;
    }

    /** IPA principal (US si hay) o null. */
    public static synchronized String ipa(String palabra) {
        JSONArray entradas = buscar(palabra);
        for (int k = 0; entradas != null && k < entradas.length(); k++) {
            JSONArray ipa = entradas.optJSONObject(k) == null ? null : entradas.optJSONObject(k).optJSONArray("ipa");
            if (ipa != null && ipa.length() > 0 && ipa.optJSONArray(0) != null) return ipa.optJSONArray(0).optString(1);
        }
        return null;
    }

    public static synchronized String[] audioDe(String palabra) {
        JSONArray entradas = buscar(palabra);
        if (entradas == null) return null;
        String[] uk = null;
        for (int k = 0; k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            JSONArray au = e == null ? null : e.optJSONArray("au");
            if (au == null) continue;
            for (int j = 0; j < au.length(); j++) {
                JSONArray par = au.optJSONArray(j);
                if (par == null) continue;
                String[] r = {par.optString(0), par.optString(1)};
                if ("US".equals(r[0])) return r;
                if (uk == null) uk = r;
            }
        }
        return uk;
    }

    /** Texto con formato para el panel de explicación. */
    public static CharSequence explicar(Context ctx, String palabra) {
        return explicar(ctx, palabra, false, true);
    }

    /**
     * ingles=true (modo inglés del método): categoría e IPA, definición, ejemplo
     * y forma, con etiquetas en inglés; el español solo si conEspanol=true.
     * ingles=false: la explicación de siempre, sin cambios.
     */
    public static CharSequence explicar(Context ctx, String palabra, boolean ingles, boolean conEspanol) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (!listo()) {
            sb.append(ctx.getString(R.string.dic_no_disponible));
            return sb;
        }
        JSONArray entradas = buscar(palabra);
        if (entradas == null) {
            sb.append(ctx.getString(necesitaConsulta(palabra)
                    ? R.string.dic_buscando_en_linea : R.string.dic_sin_entrada));
            return sb;
        }
        Set<String> lemasMostrados = new LinkedHashSet<>();
        if (ingles) agregarEntradasIngles(ctx, sb, entradas, lemasMostrados, 0, conEspanol);
        else agregarEntradas(ctx, sb, entradas, lemasMostrados, 0);
        sb.append("\n");
        int i = sb.length();
        sb.append(ctx.getString(R.string.dic_fuente, fuente));
        sb.setSpan(new RelativeSizeSpan(0.8f), i, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        color(ctx, sb, i, R.color.dic_fuente);
        return sb;
    }

    private static void agregarEntradas(Context ctx, SpannableStringBuilder sb, JSONArray entradas,
                                        Set<String> lemas, int nivel) {
        for (int k = 0; k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            if (e == null) continue;

            // Línea 1: categoría, IPA, sílabas (azul)
            int ini = sb.length();
            String pos = traducirCategoria(e.optString("p"));
            if (!pos.isEmpty()) negrita(sb, pos);
            JSONArray ipa = e.optJSONArray("ipa");
            if (ipa != null && ipa.length() > 0) {
                // Una IPA por variante (primero US, luego UK), máximo dos
                StringBuilder s = new StringBuilder();
                Set<String> variantes = new LinkedHashSet<>();
                for (int j = 0; j < ipa.length() && variantes.size() < 2; j++) {
                    JSONArray par = ipa.optJSONArray(j);
                    if (par == null || !variantes.add(par.optString(0))) continue;
                    if (s.length() > 0) s.append("   ");
                    s.append(par.optString(1));
                    if (!par.optString(0).isEmpty()) s.append(" (").append(par.optString(0)).append(")");
                }
                sb.append("  ").append(s);
            }
            if (e.has("sil")) sb.append("   · ").append(e.optString("sil"));
            sb.append("\n");
            color(ctx, sb, ini, R.color.dic_categoria);

            JSONArray es = e.optJSONArray("es");
            if (es != null && es.length() > 0) {
                linea(ctx, sb, ctx.getString(R.string.dic_espanol), unir(es), R.color.dic_espanol);
            }
            JSONArray def = e.optJSONArray("def");
            if (def != null && def.length() > 0) {
                linea(ctx, sb, ctx.getString(R.string.dic_definicion), def.optString(0),
                        R.color.dic_definicion);
            }
            String lema = e.optString("of", "");
            if (!lema.isEmpty()) {
                linea(ctx, sb, ctx.getString(R.string.dic_forma_de), lema, R.color.dic_forma);
            }
            if (e.has("et")) {
                linea(ctx, sb, ctx.getString(R.string.dic_etimologia), e.optString("et"),
                        R.color.dic_etimologia);
            }
            sb.append("\n");

            // Si es forma flexionada, mostrar también el lema (una sola vez)
            if (!lema.isEmpty() && nivel == 0 && lemas.add(lema)) {
                JSONArray le = buscar(lema);
                if (le != null) {
                    int i = sb.length();
                    sb.append("— ").append(lema).append(" —\n");
                    sb.setSpan(new StyleSpan(Typeface.BOLD), i, sb.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    color(ctx, sb, i, R.color.dic_forma);
                    agregarEntradas(ctx, sb, le, lemas, 1);
                }
            }
        }
    }

    /** true si la palabra (o su lema) tiene equivalentes en español. */
    /** Hasta seis equivalentes en español (los de la palabra; si no tiene, los de su lema); "" si no hay. */
    static synchronized String espanol(String palabra) {
        Set<String> r = new LinkedHashSet<>();
        juntarEspanol(buscar(palabra), r, true);
        return android.text.TextUtils.join(", ", r);
    }

    private static void juntarEspanol(JSONArray entradas, Set<String> r, boolean conLema) {
        for (int k = 0; entradas != null && k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            JSONArray es = e == null ? null : e.optJSONArray("es");
            for (int j = 0; es != null && j < es.length() && r.size() < 6; j++) r.add(es.optString(j));
        }
        for (int k = 0; conLema && r.isEmpty() && entradas != null && k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            String lema = e == null ? "" : e.optString("of", "");
            if (!lema.isEmpty()) juntarEspanol(buscar(lema), r, false);
        }
    }

    public static synchronized boolean tieneEspanol(String palabra) {
        JSONArray entradas = buscar(palabra);
        if (entradas == null) return false;
        for (int k = 0; k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            if (e == null) continue;
            JSONArray es = e.optJSONArray("es");
            if (es != null && es.length() > 0) return true;
            String lema = e.optString("of", "");
            if (!lema.isEmpty()) {
                JSONArray le = buscar(lema);
                for (int j = 0; le != null && j < le.length(); j++) {
                    JSONArray es2 = le.optJSONObject(j) == null ? null : le.optJSONObject(j).optJSONArray("es");
                    if (es2 != null && es2.length() > 0) return true;
                }
            }
        }
        return false;
    }

    /** Modo inglés: lo mismo que agregarEntradas, en el orden del método y sin español. */
    private static void agregarEntradasIngles(Context ctx, SpannableStringBuilder sb, JSONArray entradas,
                                              Set<String> lemas, int nivel, boolean conEspanol) {
        for (int k = 0; k < entradas.length(); k++) {
            JSONObject e = entradas.optJSONObject(k);
            if (e == null) continue;

            int ini = sb.length();
            String pos = e.optString("p");
            if (!pos.isEmpty()) negrita(sb, pos);
            JSONArray ipa = e.optJSONArray("ipa");
            if (ipa != null && ipa.length() > 0) {
                StringBuilder s = new StringBuilder();
                Set<String> variantes = new LinkedHashSet<>();
                for (int j = 0; j < ipa.length() && variantes.size() < 2; j++) {
                    JSONArray par = ipa.optJSONArray(j);
                    if (par == null || !variantes.add(par.optString(0))) continue;
                    if (s.length() > 0) s.append("   ");
                    s.append(par.optString(1));
                    if (!par.optString(0).isEmpty()) s.append(" (").append(par.optString(0)).append(")");
                }
                sb.append("  ").append(s);
            }
            if (e.has("sil")) sb.append("   · ").append(e.optString("sil"));
            sb.append("\n");
            color(ctx, sb, ini, R.color.dic_categoria);

            JSONArray def = e.optJSONArray("def");
            if (def != null && def.length() > 0) {
                linea(ctx, sb, "Meaning:", def.optString(0), R.color.dic_definicion);
            }
            JSONArray ex = e.optJSONArray("ex");
            if (ex != null && ex.length() > 0) {
                int i = sb.length();
                linea(ctx, sb, "Example:", "“" + ex.optString(0) + "”", R.color.dic_definicion);
                sb.setSpan(new StyleSpan(Typeface.ITALIC), i + "Example:".length() + 1,
                        sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            String lema = e.optString("of", "");
            if (!lema.isEmpty()) linea(ctx, sb, "Form of:", lema, R.color.dic_forma);
            if (conEspanol) {
                JSONArray es = e.optJSONArray("es");
                if (es != null && es.length() > 0) {
                    linea(ctx, sb, ctx.getString(R.string.dic_espanol), unir(es), R.color.dic_espanol);
                }
            }
            if (e.has("et")) linea(ctx, sb, "Origin:", e.optString("et"), R.color.dic_etimologia);
            sb.append("\n");

            if (!lema.isEmpty() && nivel == 0 && lemas.add(lema)) {
                JSONArray le = buscar(lema);
                if (le != null) {
                    int i = sb.length();
                    sb.append("— ").append(lema).append(" —\n");
                    sb.setSpan(new StyleSpan(Typeface.BOLD), i, sb.length(),
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    color(ctx, sb, i, R.color.dic_forma);
                    agregarEntradasIngles(ctx, sb, le, lemas, 1, conEspanol);
                }
            }
        }
    }

    /** "Etiqueta: texto" en una línea, toda del mismo color. */
    private static void linea(Context ctx, SpannableStringBuilder sb, String etiqueta,
                              String texto, int colorRes) {
        int i = sb.length();
        negrita(sb, etiqueta);
        sb.append(" ").append(texto).append("\n");
        color(ctx, sb, i, colorRes);
    }

    private static void color(Context ctx, SpannableStringBuilder sb, int desde, int colorRes) {
        sb.setSpan(new ForegroundColorSpan(ContextCompat.getColor(ctx, colorRes)), desde,
                sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static void negrita(SpannableStringBuilder sb, String t) {
        int i = sb.length();
        sb.append(t);
        sb.setSpan(new StyleSpan(Typeface.BOLD), i, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static String unir(JSONArray a) {
        StringBuilder s = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            if (i > 0) s.append(", ");
            s.append(a.optString(i));
        }
        return s.toString();
    }

    private static String traducirCategoria(String p) {
        switch (p) {
            case "noun": return "sustantivo";
            case "verb": return "verbo";
            case "adj": return "adjetivo";
            case "adv": return "adverbio";
            case "pron": return "pronombre";
            case "prep": return "preposición";
            case "conj": return "conjunción";
            case "det": return "determinante";
            case "article": return "artículo";
            case "intj": return "interjección";
            case "num": return "numeral";
            case "name": return "nombre propio";
            case "particle": return "partícula";
            case "phrase": return "frase";
            case "prefix": return "prefijo";
            case "suffix": return "sufijo";
            default: return p;
        }
    }
}
