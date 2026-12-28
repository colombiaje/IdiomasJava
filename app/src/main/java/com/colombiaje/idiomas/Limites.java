package com.colombiaje.idiomas;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Typeface;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;

import androidx.appcompat.app.AlertDialog;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** "Hasta dónde llega" cada herramienta (assets/limites.txt): qué hace bien, dónde falla y con qué completarla. */
final class Limites {

    private static final String[] CAMPOS = {"TITULO: ", "SIRVE: ", "LIMITE: ", "NO: ", "COMPLEMENTO: "};
    private static final int[] ETIQUETAS = {0, R.string.lim_sirve, R.string.lim_limite, R.string.lim_no,
            R.string.lim_complemento};
    /** Etiquetas de los bloques en inglés (ID terminado en _en). */
    private static final int[] ETIQUETAS_EN = {0, R.string.lim_sirve_en, R.string.lim_limite_en,
            R.string.lim_no_en, R.string.lim_complemento_en};
    private static Map<String, String[]> todos;

    private Limites() { }

    private static synchronized String[] de(Context c, String id) {
        if (todos == null) {
            todos = new HashMap<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(
                    c.getAssets().open("limites.txt"), StandardCharsets.UTF_8))) {
                String l;
                String[] g = null;
                while ((l = r.readLine()) != null) {
                    if (l.startsWith("ID: ")) todos.put(l.substring(4).trim(), g = new String[CAMPOS.length]);
                    for (int i = 0; g != null && i < CAMPOS.length; i++) {
                        if (l.startsWith(CAMPOS[i])) g[i] = l.substring(CAMPOS[i].length()).trim();
                    }
                }
            } catch (Exception ignored) { }
        }
        return todos.get(id);
    }

    private static void negrilla(SpannableStringBuilder sb, String t) {
        int a = sb.length();
        sb.append(t);
        sb.setSpan(new StyleSpan(Typeface.BOLD), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }

    private static AlertDialog.Builder dialogo(Context c, String... ids) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        for (String id : ids) {
            String[] g = de(c, id);
            if (g == null) continue;
            if (sb.length() > 0) sb.append("\n\n");
            negrilla(sb, g[0]);
            for (int i = 1; i < g.length; i++) {
                if (g[i] == null || g[i].equals("—")) continue;
                sb.append("\n");
                negrilla(sb, c.getString((id.endsWith("_en") ? ETIQUETAS_EN : ETIQUETAS)[i]));
                sb.append(" ").append(g[i]);
            }
        }
        return new AlertDialog.Builder(c).setTitle(ids[0].endsWith("_en") ? R.string.lim_titulo_en : R.string.lim_titulo).setMessage(sb);
    }

    private static int boton(String id) {
        return id.endsWith("_en") ? R.string.lim_entendido_en : R.string.lim_entendido;
    }

    static void mostrar(Context c, String... ids) {
        Cerrar.en(dialogo(c, ids).setPositiveButton(boton(ids[0]), null).show());
    }

    /** La primera vez que se usa la herramienta muestra sus límites y luego sigue; después, sigue directo. */
    static void primeraVez(Context c, String id, Runnable luego) {
        SharedPreferences sp = c.getSharedPreferences("limites", Context.MODE_PRIVATE);
        final String clave = id.endsWith("_en") ? id.substring(0, id.length() - 3) : id;
        if (sp.getBoolean(clave, false) || de(c, id) == null) {
            luego.run();
            return;
        }
        Cerrar.en(dialogo(c, id).setPositiveButton(boton(id), (d, w) -> {
            sp.edit().putBoolean(clave, true).apply();
            luego.run();
        }).show());
    }
}
