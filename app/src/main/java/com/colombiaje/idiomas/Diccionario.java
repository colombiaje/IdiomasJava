package com.colombiaje.idiomas;

import android.content.Context;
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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Diccionario abierto dentro de la app: assets/diccionario/ingles.json,
 * generado por herramientas/extraer_diccionario.py desde Wiktionary (kaikki.org).
 * Sin internet y sin costo.
 */
public class Diccionario {

    private static final String ARCHIVO = "diccionario/ingles.json";
    private static JSONObject palabras;   // se carga una sola vez
    private static String fuente = "Wiktionary";

    /** Carga el archivo (llamar fuera del hilo principal). */
    public static synchronized boolean cargar(Context ctx) {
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
            return false;
        }
    }

    public static synchronized boolean listo() {
        return palabras != null;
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
        if (palabras == null) return null;
        for (String c : candidatas(w)) {
            JSONArray a = palabras.optJSONArray(c);
            if (a != null) return a;
        }
        return null;
    }

    /**
     * Grabación de voz humana de la palabra exacta (no la del lema, que se
     * pronuncia distinto): {variante, url} o null. US primero.
     */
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
        SpannableStringBuilder sb = new SpannableStringBuilder();
        if (!listo()) {
            sb.append(ctx.getString(R.string.dic_no_disponible));
            return sb;
        }
        JSONArray entradas = buscar(palabra);
        if (entradas == null) {
            sb.append(ctx.getString(R.string.dic_sin_entrada));
            return sb;
        }
        Set<String> lemasMostrados = new LinkedHashSet<>();
        agregarEntradas(ctx, sb, entradas, lemasMostrados, 0);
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
