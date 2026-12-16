package com.colombiaje.idiomas;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Base de enlaces para buscar libros y documentos: fuentes fijas + enlaces
 * propios del usuario (agregar/borrar). Los propios se guardan en el equipo y
 * se sincronizan por Drive dentro de estado.json ("enlaces").
 */
final class Enlaces {

    static final class Enlace {
        final String nombre, url, descripcion;
        final boolean propio;

        Enlace(String nombre, String url, String descripcion, boolean propio) {
            this.nombre = nombre;
            this.url = url;
            this.descripcion = descripcion;
            this.propio = propio;
        }
    }

    private static final Enlace[] FIJOS = {
            new Enlace("Project Gutenberg", "https://www.gutenberg.org/ebooks/",
                    "Más de 70.000 libros clásicos de dominio público (EPUB, TXT)", false),
            new Enlace("Standard Ebooks", "https://standardebooks.org/ebooks",
                    "Clásicos con texto muy cuidado (EPUB)", false),
            new Enlace("Wikisource (inglés)", "https://en.wikisource.org/wiki/Main_Page",
                    "Textos clásicos y filosóficos; importe la página o descargue el EPUB", false),
            new Enlace("arXiv", "https://arxiv.org/",
                    "Artículos científicos (PDF)", false),
    };

    private static final String PREFS = "enlaces";
    private static final String K_DATOS = "datos";

    private Enlaces() { }

    /** {"items":{url:{"n":nombre,"t":ms}}, "borrados":{url:ms}} */
    private static JSONObject datos(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        try {
            JSONObject d = new JSONObject(sp.getString(K_DATOS, "{}"));
            if (!d.has("items")) d.put("items", new JSONObject());
            if (!d.has("borrados")) d.put("borrados", new JSONObject());
            return d;
        } catch (Exception e) {
            try {
                return new JSONObject().put("items", new JSONObject()).put("borrados", new JSONObject());
            } catch (Exception imposible) {
                return new JSONObject();
            }
        }
    }

    private static void guardar(Context ctx, JSONObject d) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(K_DATOS, d.toString()).apply();
    }

    static synchronized List<Enlace> todos(Context ctx) {
        List<Enlace> l = new ArrayList<>();
        for (Enlace e : FIJOS) l.add(e);
        JSONObject items = datos(ctx).optJSONObject("items");
        if (items != null) {
            Iterator<String> it = items.keys();
            while (it.hasNext()) {
                String url = it.next();
                JSONObject o = items.optJSONObject(url);
                l.add(new Enlace(o == null ? url : o.optString("n", url), url, url, true));
            }
        }
        return l;
    }

    static synchronized void agregar(Context ctx, String nombre, String url) {
        try {
            JSONObject d = datos(ctx);
            long t = System.currentTimeMillis();
            d.getJSONObject("items").put(url, new JSONObject().put("n", nombre).put("t", t));
            d.getJSONObject("borrados").remove(url);
            guardar(ctx, d);
        } catch (Exception ignored) { }
    }

    static synchronized void borrar(Context ctx, String url) {
        try {
            JSONObject d = datos(ctx);
            d.getJSONObject("items").remove(url);
            d.getJSONObject("borrados").put(url, System.currentTimeMillis());
            guardar(ctx, d);
        } catch (Exception ignored) { }
    }

    /**
     * Mezcla con lo que hay en Drive y devuelve el resultado (también queda
     * guardado aquí). Un enlace se conserva si se agregó después de borrarse.
     */
    static synchronized JSONObject mezclar(Context ctx, JSONObject remoto) {
        JSONObject local = datos(ctx);
        try {
            Map<String, JSONObject> items = new LinkedHashMap<>();
            Map<String, Long> borrados = new LinkedHashMap<>();
            for (JSONObject d : new JSONObject[]{remoto, local}) {
                if (d == null) continue;
                JSONObject b = d.optJSONObject("borrados");
                if (b != null) {
                    Iterator<String> it = b.keys();
                    while (it.hasNext()) {
                        String u = it.next();
                        borrados.put(u, Math.max(b.optLong(u), borrados.getOrDefault(u, 0L)));
                    }
                }
                JSONObject i = d.optJSONObject("items");
                if (i != null) {
                    Iterator<String> it = i.keys();
                    while (it.hasNext()) {
                        String u = it.next();
                        JSONObject o = i.optJSONObject(u);
                        if (o == null) continue;
                        JSONObject ya = items.get(u);
                        if (ya == null || o.optLong("t") >= ya.optLong("t")) items.put(u, o);
                    }
                }
            }
            JSONObject outItems = new JSONObject(), outBorr = new JSONObject();
            for (Map.Entry<String, JSONObject> e : items.entrySet()) {
                long b = borrados.getOrDefault(e.getKey(), 0L);
                if (e.getValue().optLong("t") > b) outItems.put(e.getKey(), e.getValue());
            }
            for (Map.Entry<String, Long> e : borrados.entrySet()) {
                if (!outItems.has(e.getKey())) outBorr.put(e.getKey(), e.getValue());
            }
            JSONObject res = new JSONObject().put("items", outItems).put("borrados", outBorr);
            guardar(ctx, res);
            return res;
        } catch (Exception e) {
            return local;
        }
    }
}
