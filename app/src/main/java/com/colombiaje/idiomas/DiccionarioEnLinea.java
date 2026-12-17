package com.colombiaje.idiomas;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Consulta en línea de una palabra que no está en el diccionario del equipo:
 * descarga sus entradas de Wiktionary (kaikki.org, el mismo formato que usa
 * herramientas/extraer_diccionario.py) y las compacta igual que ese script.
 * Llamar fuera del hilo principal.
 */
final class DiccionarioEnLinea {

    /** La palabra no existe en Wiktionary (respuesta definitiva, se puede guardar). */
    static final JSONArray NO_EXISTE = new JSONArray();

    private static final String BASE = "https://kaikki.org/dictionary/English/meaning/";
    private static final String AGENTE =
            "Cratilo/0.1 (Android; https://github.com/colombiaje/IdiomasJava)";
    private static final int MAX_ES = 8, MAX_DEF = 3, MAX_ET = 700, MAX_EX = 2, MAX_EX_LEN = 200;
    private static final Set<String> SUFIJOS_BENIGNOS = new HashSet<>(Arrays.asList(
            "stressed", "noun", "verb", "adj", "adjective", "adverb",
            "1", "2", "3", "improved", "us", "uk"));

    /** Igual que ARCAICO del script: citas con ortografía antigua o retocada. */
    private static final java.util.regex.Pattern ARCAICO = java.util.regex.Pattern.compile(
            "[ſþ]|\\bvv|\\bVV|[a-z]vv|&c\\b|\\[[A-Za-z]\\]|\\b(thou|thee|thy|hath|doth|ye)\\b");

    private DiccionarioEnLinea() { }

    /**
     * Entradas compactas de la palabra exacta; NO_EXISTE si Wiktionary no la
     * tiene; null si no hubo conexión o falló (no se debe guardar).
     */
    static JSONArray consultar(String palabra) {
        HttpURLConnection c = null;
        try {
            String w = palabra;
            String p1 = w.substring(0, 1);
            String p2 = w.length() > 1 ? w.substring(0, 2) : w;
            URL url = new URL(BASE + cod(p1) + "/" + cod(p2) + "/" + cod(w) + ".jsonl");
            c = (HttpURLConnection) url.openConnection();
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            c.setRequestProperty("User-Agent", AGENTE);
            int code = c.getResponseCode();
            if (code == 404 || code == 410) return NO_EXISTE;
            if (code != 200) return null;
            JSONArray out = new JSONArray();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                String linea;
                while ((linea = r.readLine()) != null) {
                    if (linea.trim().isEmpty()) continue;
                    JSONObject e = new JSONObject(linea);
                    if (!"en".equals(e.optString("lang_code", "en"))) continue;
                    if (!w.equals(e.optString("word"))) continue;
                    JSONObject comp = compactar(e);
                    if (comp.length() > 1) out.put(comp);
                }
            }
            return out.length() > 0 ? out : NO_EXISTE;
        } catch (FileNotFoundException e) {
            return NO_EXISTE;
        } catch (Exception e) {
            return null;
        } finally {
            if (c != null) c.disconnect();
        }
    }

    private static String cod(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8").replace("+", "%20");
    }

    // ---------- Igual que extraer_diccionario.py ----------

    private static String variante(JSONArray tags) {
        StringBuilder t = new StringBuilder();
        if (tags != null) for (int i = 0; i < tags.length(); i++) t.append(tags.optString(i)).append(' ');
        String s = t.toString();
        if (s.contains("US") || s.contains("General-American")) return "US";
        if (s.contains("UK") || s.contains("Received-Pronunciation")) return "UK";
        return "";
    }

    private static String nombreAudio(String x) {
        String n = x.substring(x.lastIndexOf('/') + 1);
        try {
            n = URLDecoder.decode(n.replace("+", "%2B"), "UTF-8");
        } catch (Exception ignored) { }
        n = n.toLowerCase(Locale.ROOT);
        return n.replaceAll("(\\.(ogg|oga|wav|flac|mp3|opus))+$", "");
    }

    /** 0 = palabra sola; 1 = con sufijo benigno; -1 = frase o forma débil. */
    private static int calidadAudio(String nombre, String palabra) {
        String p = palabra.toLowerCase(Locale.ROOT).replace("-", " ").replace("_", " ").trim();
        String n = nombre.replaceFirst("^en[-_ ](us|uk|gb|au|ca|nz|ie)[-_ ]", "");
        if (n.startsWith("ll-q1860")) n = n.substring(n.lastIndexOf('-') + 1);
        n = n.replace("-", " ").replace("_", " ").trim();
        if (n.equals(p)) return 0;
        if (n.contains("unstressed") || n.contains("weak")) return -1;
        if (n.startsWith(p + " ")) {
            String[] resto = n.substring(p.length() + 1).trim().split("\\s+");
            boolean ok = resto.length > 0 && !resto[0].isEmpty();
            for (String r : resto) if (!SUFIJOS_BENIGNOS.contains(r)) ok = false;
            if (ok) return 1;
        }
        return -1;
    }

    private static int ordenVariante(String v) {
        return "US".equals(v) ? 0 : "UK".equals(v) ? 1 : 2;
    }

    static JSONObject compactar(JSONObject e) throws Exception {
        JSONObject out = new JSONObject();
        out.put("p", e.optString("pos", ""));
        JSONArray sounds = e.optJSONArray("sounds");
        if (sounds == null) sounds = new JSONArray();

        // IPA: US primero, luego UK, luego el resto; máximo 4
        List<String[]> ipas = new ArrayList<>();
        Set<String> vistos = new HashSet<>();
        for (int i = 0; i < sounds.length(); i++) {
            JSONObject s = sounds.optJSONObject(i);
            String ipa = s == null ? "" : s.optString("ipa", "");
            if (!ipa.isEmpty() && vistos.add(ipa)) ipas.add(new String[]{variante(s.optJSONArray("tags")), ipa});
        }
        if (!ipas.isEmpty()) {
            ipas.sort((a, b) -> ordenVariante(a[0]) - ordenVariante(b[0]));
            JSONArray a = new JSONArray();
            for (int i = 0; i < Math.min(4, ipas.size()); i++) a.put(new JSONArray(Arrays.asList(ipas.get(i))));
            out.put("ipa", a);
        }

        // Voz humana: solo la palabra sola, US o UK; máximo 2
        List<String[]> audios = new ArrayList<>(); // {calidad, variante, url}
        vistos.clear();
        String palabra = e.optString("word", "");
        for (int i = 0; i < sounds.length(); i++) {
            JSONObject s = sounds.optJSONObject(i);
            if (s == null) continue;
            String url = s.optString("mp3_url", "");
            if (url.isEmpty()) url = s.optString("ogg_url", "");
            if (url.isEmpty() || vistos.contains(url)) continue;
            String nombre = nombreAudio(s.optString("audio", "").isEmpty() ? url : s.optString("audio"));
            int calidad = calidadAudio(nombre, palabra);
            if (calidad < 0) continue;
            String v = variante(s.optJSONArray("tags"));
            if (v.isEmpty()) {
                if (nombre.startsWith("en-us") || nombre.startsWith("en us")) v = "US";
                else if (nombre.startsWith("en-uk") || nombre.startsWith("en uk")
                        || nombre.startsWith("en-gb") || nombre.startsWith("en gb")) v = "UK";
            }
            if (!v.equals("US") && !v.equals("UK")) continue;
            vistos.add(url);
            audios.add(new String[]{String.valueOf(calidad), v, url});
        }
        if (!audios.isEmpty()) {
            audios.sort((a, b) -> {
                int d = a[0].compareTo(b[0]);
                return d != 0 ? d : ordenVariante(a[1]) - ordenVariante(b[1]);
            });
            JSONArray a = new JSONArray();
            for (int i = 0; i < Math.min(2, audios.size()); i++) {
                a.put(new JSONArray(Arrays.asList(audios.get(i)[1], audios.get(i)[2])));
            }
            out.put("au", a);
        }

        // Sílabas
        JSONArray hy = e.optJSONArray("hyphenations");
        if (hy != null) {
            for (int i = 0; i < hy.length() && !out.has("sil"); i++) {
                JSONObject h = hy.optJSONObject(i);
                JSONArray partes = h == null ? null : h.optJSONArray("parts");
                if (partes != null && partes.length() > 0) {
                    StringBuilder sb = new StringBuilder();
                    for (int j = 0; j < partes.length(); j++) {
                        if (j > 0) sb.append('·');
                        sb.append(partes.optString(j));
                    }
                    out.put("sil", sb.toString());
                }
            }
        }
        if (!out.has("sil")) {
            JSONArray h1 = e.optJSONArray("hyphenation");
            if (h1 != null) {
                for (int i = 0; i < h1.length(); i++) {
                    Object h = h1.opt(i);
                    if (h instanceof String && !((String) h).isEmpty()) {
                        out.put("sil", ((String) h).replace('‧', '·'));
                        break;
                    }
                }
            }
        }

        // Traducciones al español
        List<JSONObject> trad = new ArrayList<>();
        agregarTodos(trad, e.optJSONArray("translations"));
        JSONArray senses = e.optJSONArray("senses");
        if (senses == null) senses = new JSONArray();
        for (int i = 0; i < senses.length(); i++) {
            JSONObject s = senses.optJSONObject(i);
            if (s != null) agregarTodos(trad, s.optJSONArray("translations"));
        }
        Set<String> es = new LinkedHashSet<>();
        for (JSONObject t : trad) {
            if ("es".equals(t.optString("code")) || "es".equals(t.optString("lang_code"))
                    || "Spanish".equals(t.optString("lang"))) {
                String w = t.optString("word", "");
                if (!w.isEmpty()) es.add(w);
            }
            if (es.size() >= MAX_ES) break;
        }
        if (!es.isEmpty()) out.put("es", new JSONArray(es));

        // Definiciones y lema
        JSONArray defs = new JSONArray();
        String lema = null;
        for (int i = 0; i < senses.length(); i++) {
            JSONObject s = senses.optJSONObject(i);
            if (s == null) continue;
            for (String k : new String[]{"form_of", "alt_of"}) {
                JSONArray fo = s.optJSONArray(k);
                if (fo == null) continue;
                for (int j = 0; j < fo.length() && lema == null; j++) {
                    JSONObject f = fo.optJSONObject(j);
                    String w = f == null ? "" : f.optString("word", "");
                    if (!w.isEmpty()) lema = w;
                }
            }
            JSONArray g = s.optJSONArray("glosses");
            if (g == null || g.length() == 0) g = s.optJSONArray("raw_glosses");
            if (g != null && g.length() > 0 && defs.length() < MAX_DEF) defs.put(g.optString(g.length() - 1));
        }
        if (defs.length() > 0) out.put("def", defs);
        JSONArray ex = ejemplos(senses);
        if (ex.length() > 0) out.put("ex", ex);
        if (lema != null) out.put("of", lema);

        String et = e.optString("etymology_text", "");
        if (!et.isEmpty()) {
            if (et.length() > MAX_ET) {
                String corte = et.substring(0, MAX_ET);
                int sp = corte.lastIndexOf(' ');
                et = (sp > 0 ? corte.substring(0, sp) : corte) + "…";
            }
            out.put("et", et);
        }
        return out;
    }

    /** Igual que ejemplos() del script: cortos, primeros sentidos, inventados antes que citas. */
    private static JSONArray ejemplos(JSONArray senses) {
        List<String[]> cand = new ArrayList<>(); // {cita 0/1, sentido, texto}
        for (int i = 0; i < senses.length(); i++) {
            JSONObject s = senses.optJSONObject(i);
            JSONArray xs = s == null ? null : s.optJSONArray("examples");
            if (xs == null) continue;
            for (int j = 0; j < xs.length(); j++) {
                JSONObject x = xs.optJSONObject(j);
                String t = x == null ? "" : x.optString("text", "").trim();
                if (t.length() < 8 || t.length() > MAX_EX_LEN || ARCAICO.matcher(t).find()) continue;
                boolean cita = "quotation".equals(x.optString("type")) || x.has("ref");
                cand.add(new String[]{cita ? "1" : "0", String.format(Locale.ROOT, "%05d", i), t});
            }
        }
        cand.sort((a, b) -> (a[0] + a[1]).compareTo(b[0] + b[1]));
        Set<String> out = new LinkedHashSet<>();
        for (String[] c : cand) {
            out.add(c[2]);
            if (out.size() >= MAX_EX) break;
        }
        return new JSONArray(out);
    }

    private static void agregarTodos(List<JSONObject> l, JSONArray a) {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) l.add(o);
        }
    }
}
