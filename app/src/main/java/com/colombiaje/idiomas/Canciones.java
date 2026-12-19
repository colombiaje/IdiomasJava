package com.colombiaje.idiomas;

import android.content.Context;
import android.net.Uri;
import android.os.ParcelFileDescriptor;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Canciones (método §7.4). Solo en cada equipo, no se sincronizan:
 * - files/canciones.json: lista (id, título, uri del audio, paso, posición).
 * - files/canciones/<id>.lrc: copia de la letra (LRC sincronizada o TXT sin tiempos).
 * El audio queda vinculado en su lugar original (permiso persistente del selector).
 */
final class Canciones {

    static final String PREFIJO_DOC = "cancion:"; // doc de las frases guardadas en Vocabulario

    private Canciones() { }

    static final class Cancion {
        String id, titulo, audio;
        int paso = 1;
        long posMs = 0;
        boolean sincronizada;
    }

    static final class Linea {
        long ms;       // inicio; -1 = sin tiempo
        long fin = -1; // fin marcado a mano; -1 = hasta el siguiente verso con tiempo
        String texto;

        Linea(long ms, String texto) {
            this.ms = ms;
            this.texto = texto;
        }
    }

    /** Marca de las letras que escribe Crátilo: se respeta el orden del archivo (puede haber versos sin tiempo). */
    private static final String MARCA = "[re:Cratilo]";

    // ---------- Lista ----------

    private static File archivoLista(Context c) {
        return new File(c.getFilesDir(), "canciones.json");
    }

    private static File carpeta(Context c) {
        File d = new File(c.getFilesDir(), "canciones");
        //noinspection ResultOfMethodCallIgnored
        d.mkdirs();
        return d;
    }

    static synchronized List<Cancion> listar(Context c) {
        List<Cancion> l = new ArrayList<>();
        try {
            File f = archivoLista(c);
            if (!f.exists()) return l;
            JSONArray a = new JSONArray(leer(f));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                Cancion k = new Cancion();
                k.id = o.getString("id");
                k.titulo = o.optString("titulo", "");
                k.audio = o.optString("audio", "");
                k.paso = o.optInt("paso", 1);
                k.posMs = o.optLong("pos", 0);
                k.sincronizada = o.optBoolean("sinc", false);
                l.add(k);
            }
        } catch (Exception ignored) { }
        return l;
    }

    private static synchronized void escribirLista(Context c, List<Cancion> l) {
        try {
            JSONArray a = new JSONArray();
            for (Cancion k : l) {
                a.put(new JSONObject().put("id", k.id).put("titulo", k.titulo)
                        .put("audio", k.audio).put("paso", k.paso).put("pos", k.posMs)
                        .put("sinc", k.sincronizada));
            }
            escribir(archivoLista(c), a.toString());
        } catch (Exception ignored) { }
    }

    static synchronized Cancion obtener(Context c, String id) {
        for (Cancion k : listar(c)) if (k.id.equals(id)) return k;
        return null;
    }

    /** Guarda (o reemplaza) los datos de una canción. */
    static synchronized void actualizar(Context c, Cancion k) {
        List<Cancion> l = listar(c);
        boolean esta = false;
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id.equals(k.id)) {
                l.set(i, k);
                esta = true;
            }
        }
        if (!esta) l.add(k);
        escribirLista(c, l);
    }

    static synchronized String agregar(Context c, String titulo, Uri audio, String letra) {
        Cancion k = new Cancion();
        k.id = UUID.randomUUID().toString().substring(0, 8);
        k.titulo = titulo;
        k.audio = audio.toString();
        guardarLetra(c, k, letra);
        actualizar(c, k);
        return k.id;
    }

    static synchronized void borrar(Context c, String id) {
        List<Cancion> l = listar(c);
        for (int i = l.size() - 1; i >= 0; i--) {
            if (!l.get(i).id.equals(id)) continue;
            try {
                c.getContentResolver().releasePersistableUriPermission(
                        Uri.parse(l.get(i).audio),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) { }
            l.remove(i);
        }
        //noinspection ResultOfMethodCallIgnored
        new File(carpeta(c), id + ".lrc").delete();
        escribirLista(c, l);
    }

    // ---------- Letra ----------

    static String letra(Context c, String id) {
        try {
            File f = new File(carpeta(c), id + ".lrc");
            return f.exists() ? leer(f) : "";
        } catch (Exception e) {
            return "";
        }
    }

    /** Copia la letra dentro de la app y marca si viene sincronizada (no guarda la lista). */
    static void guardarLetra(Context c, Cancion k, String letra) {
        try {
            escribir(new File(carpeta(c), k.id + ".lrc"), letra == null ? "" : letra);
        } catch (Exception ignored) { }
        k.sincronizada = tieneTiempos(analizar(letra));
    }

    private static final Pattern TIEMPO = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern PALABRA = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");
    private static final Pattern META = Pattern.compile("^\\[([a-zA-Z#]+):(.*)]$");

    /**
     * Lee la letra. Tres casos:
     * - escrita por Crátilo ([re:Cratilo]): en el orden del archivo; versos con o sin tiempo
     *   y una marca vacía "[mm:ss.cc]" = fin del verso anterior.
     * - LRC común (todas las líneas con tiempo): una o varias marcas por línea, ordenada por tiempo.
     * - TXT: líneas sin tiempo.
     */
    static List<Linea> analizar(String texto) {
        List<Linea> l = new ArrayList<>();
        if (texto == null) return l;
        boolean propia = texto.contains(MARCA);
        long offset = 0;
        List<Long> fines = new ArrayList<>();
        boolean todasConTiempo = true;
        for (String crudo : texto.replace("\uFEFF", "").split("\\r?\\n")) {
            String s = crudo.trim();
            if (s.isEmpty()) continue;
            Matcher meta = META.matcher(s);
            if (meta.matches() && !TIEMPO.matcher(s).lookingAt()) {
                if ("offset".equalsIgnoreCase(meta.group(1))) {
                    try {
                        offset = Long.parseLong(meta.group(2).trim());
                    } catch (Exception ignored) { }
                }
                continue; // [ar:], [ti:], [re:]…
            }
            Matcher m = TIEMPO.matcher(s);
            List<Long> tiempos = new ArrayList<>();
            int fin = 0;
            while (m.find() && m.start() == fin) {
                tiempos.add(ms(m));
                fin = m.end();
            }
            // LRC "por palabra" (<mm:ss.cc> dentro del verso): se quitan esas marcas
            String letra = PALABRA.matcher(s.substring(fin)).replaceAll("").replaceAll("\\s{2,}", " ").trim();
            if (tiempos.isEmpty()) {
                if (letra.isEmpty()) continue;
                todasConTiempo = false;
                l.add(new Linea(-1, letra));
            } else if (letra.isEmpty()) {
                // marca vacía: fin del verso anterior
                if (propia) {
                    if (!l.isEmpty()) l.get(l.size() - 1).fin = tiempos.get(0);
                } else {
                    fines.addAll(tiempos);
                }
            } else if (propia) {
                l.add(new Linea(tiempos.get(0), letra));
            } else {
                for (long t : tiempos) l.add(new Linea(t, letra));
            }
        }
        if (propia) return l;
        if (!todasConTiempo) { // TXT o mezcla sin marca: todo sin tiempo, en su orden
            List<Linea> r = new ArrayList<>();
            for (Linea x : l) r.add(new Linea(-1, x.texto));
            return r;
        }
        // LRC común: "offset" positivo = la letra se adelanta
        for (Linea x : l) x.ms = Math.max(0, x.ms - offset);
        l.sort((a, b) -> Long.compare(a.ms, b.ms));
        for (long f : fines) {
            f = Math.max(0, f - offset);
            Linea antes = null;
            for (Linea x : l) if (x.ms < f) antes = x;
            if (antes != null && antes.fin < 0) antes.fin = f;
        }
        return l;
    }

    private static long ms(Matcher m) {
        long ms = Long.parseLong(m.group(1)) * 60000 + Long.parseLong(m.group(2)) * 1000;
        String fr = m.group(3);
        if (fr != null) {
            if (fr.length() == 1) ms += Long.parseLong(fr) * 100;
            else if (fr.length() == 2) ms += Long.parseLong(fr) * 10;
            else ms += Long.parseLong(fr);
        }
        return ms;
    }

    /** La letra vino como LRC (sincronizada de origen): no se le borran tiempos. */
    static boolean esLrcOriginal(String texto) {
        return texto != null && !texto.contains(MARCA) && tieneTiempos(analizar(texto));
    }

    /** Todas las líneas tienen tiempo. */
    static boolean tieneTiempos(List<Linea> l) {
        if (l.isEmpty()) return false;
        for (Linea x : l) if (x.ms < 0) return false;
        return true;
    }

    /**
     * Fin del verso i: el marcado, o el inicio del siguiente verso con tiempo,
     * o la duración (si se conoce, si no -1). -1 también si el verso no tiene inicio.
     */
    static long finDe(List<Linea> l, int i, long duracion) {
        if (i < 0 || i >= l.size() || l.get(i).ms < 0) return -1;
        if (l.get(i).fin > l.get(i).ms) return l.get(i).fin;
        for (int k = i + 1; k < l.size(); k++) {
            if (l.get(k).ms > l.get(i).ms) return l.get(k).ms;
        }
        return duracion > 0 ? duracion : -1;
    }

    /** Escribe la letra para Crátilo: en su orden, con tiempos donde los haya y fines marcados. */
    static String aLrc(List<Linea> l) {
        StringBuilder sb = new StringBuilder(MARCA).append('\n');
        for (int i = 0; i < l.size(); i++) {
            Linea x = l.get(i);
            if (x.ms >= 0) sb.append(marca(x.ms));
            sb.append(x.texto).append('\n');
            boolean finIgualSiguiente = i + 1 < l.size() && l.get(i + 1).ms == x.fin;
            if (x.ms >= 0 && x.fin > x.ms && !finIgualSiguiente) sb.append(marca(x.fin)).append('\n');
        }
        return sb.toString();
    }

    private static String marca(long ms) {
        long cs = ms / 10;
        return String.format(Locale.ROOT, "[%02d:%02d.%02d]", cs / 6000, (cs / 100) % 60, cs % 100);
    }

    // ---------- Audio vinculado ----------

    /** true si el audio todavía se puede abrir (no se movió ni se perdió el permiso). */
    static boolean audioDisponible(Context c, Cancion k) {
        try (ParcelFileDescriptor pfd = c.getContentResolver()
                .openFileDescriptor(Uri.parse(k.audio), "r")) {
            return pfd != null;
        } catch (Exception e) {
            return false;
        }
    }

    // ---------- Archivos ----------

    static String leerUri(Context c, Uri u) throws Exception {
        try (InputStream in = c.getContentResolver().openInputStream(u)) {
            if (in == null) throw new Exception("sin datos");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) != -1) {
                out.write(b, 0, n);
                if (out.size() > 512 * 1024) throw new Exception("muy grande");
            }
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String leer(File f) throws Exception {
        try (InputStream in = new java.io.FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) != -1) out.write(b, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static void escribir(File f, String s) throws Exception {
        File tmp = new File(f.getPath() + ".tmp");
        try (FileOutputStream o = new FileOutputStream(tmp)) {
            o.write(s.getBytes(StandardCharsets.UTF_8));
        }
        if (!tmp.renameTo(f)) throw new Exception("no se pudo guardar");
    }
}
