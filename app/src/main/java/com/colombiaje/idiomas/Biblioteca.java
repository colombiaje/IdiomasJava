package com.colombiaje.idiomas;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Biblioteca de lecturas. El Timeo viene dentro de la app (assets); los
 * documentos que importa el usuario se guardan como JSON en
 * files/biblioteca/<id>.json con el mismo formato:
 * {"title", "author", "formato", "fecha", "paragraphs": [...]}
 */
public class Biblioteca {

    public static final String ID_TIMEO = "timeo";
    private static final String ASSET_TIMEO = "lecturas/timaeus-jowett.json";

    public static class Documento {
        public String id, titulo, autor, formato;
        public long fecha;
        public List<String> parrafos = new ArrayList<>();
    }

    private static File dir(Context ctx) {
        File d = new File(ctx.getFilesDir(), "biblioteca");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    /** Lista (sin párrafos): primero el Timeo, luego los importados, más recientes arriba. */
    public static List<Documento> listar(Context ctx) {
        List<Documento> out = new ArrayList<>();
        Documento t = new Documento();
        t.id = ID_TIMEO;
        t.titulo = "Timaeus — Plato";
        t.autor = "trad. Jowett";
        t.formato = "incluido";
        out.add(t);
        File[] fs = dir(ctx).listFiles((d, n) -> n.endsWith(".json"));
        if (fs == null) return out;
        List<Documento> imp = new ArrayList<>();
        for (File f : fs) {
            try {
                JSONObject j = new JSONObject(leer(new FileInputStream(f)));
                Documento d = new Documento();
                d.id = f.getName().replace(".json", "");
                d.titulo = j.optString("title", d.id);
                d.autor = j.optString("author", "");
                d.formato = j.optString("formato", "");
                d.fecha = j.optLong("fecha", f.lastModified());
                imp.add(d);
            } catch (Exception ignored) { }
        }
        imp.sort((a, b) -> Long.compare(b.fecha, a.fecha));
        out.addAll(imp);
        return out;
    }

    /** Carga el documento completo (con párrafos). */
    public static Documento cargar(Context ctx, String id) throws Exception {
        JSONObject j;
        if (ID_TIMEO.equals(id)) {
            j = new JSONObject(leer(ctx.getAssets().open(ASSET_TIMEO)));
        } else {
            j = new JSONObject(leer(new FileInputStream(new File(dir(ctx), id + ".json"))));
        }
        Documento d = new Documento();
        d.id = id;
        d.titulo = j.optString("title", id);
        d.autor = j.optString("author", "");
        if (ID_TIMEO.equals(id)) {
            d.titulo = "Timaeus — Plato";
            d.autor = "trad. " + j.optString("translator", "Jowett");
        }
        d.formato = j.optString("formato", "");
        JSONArray a = j.getJSONArray("paragraphs");
        for (int i = 0; i < a.length(); i++) d.parrafos.add(a.getString(i));
        return d;
    }

    /** Guarda un documento importado y devuelve su id. */
    public static String guardar(Context ctx, String titulo, String autor, String formato,
                                 List<String> parrafos) throws Exception {
        String id = UUID.randomUUID().toString().substring(0, 8);
        JSONObject j = new JSONObject();
        j.put("title", titulo);
        j.put("author", autor == null ? "" : autor);
        j.put("formato", formato);
        j.put("fecha", System.currentTimeMillis());
        j.put("paragraphs", new JSONArray(parrafos));
        try (FileOutputStream out = new FileOutputStream(new File(dir(ctx), id + ".json"))) {
            out.write(j.toString().getBytes(StandardCharsets.UTF_8));
        }
        return id;
    }

    public static boolean borrar(Context ctx, String id) {
        if (ID_TIMEO.equals(id)) return false;
        ctx.getSharedPreferences("lector", Context.MODE_PRIVATE).edit()
                .remove(id + "_parrafo").remove(id + "_inicio").remove(id + "_fin")
                .remove(id + "_palabra_ini").remove(id + "_palabra_fin").apply();
        Sincronizador.anotarBorrado(ctx, id);
        return new File(dir(ctx), id + ".json").delete();
    }

    static String leer(InputStream in) throws Exception {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = i.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
