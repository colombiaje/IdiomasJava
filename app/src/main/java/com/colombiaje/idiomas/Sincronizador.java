package com.colombiaje.idiomas;

import android.content.Context;
import android.content.SharedPreferences;

import com.google.android.gms.auth.api.identity.AuthorizationRequest;
import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;
import com.google.android.gms.common.api.Scope;
import com.google.android.gms.tasks.Tasks;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * Sincroniza la biblioteca con la carpeta "Crátilo" del Google Drive del usuario.
 * Permiso limitado drive.file: la app solo ve lo que ella misma creó.
 *
 * En Drive:  "<título> · <FORMATO> [<id>].json"  (cada documento importado, mismo
 *            formato que en el equipo; antes solo "<id>.json", se renombran solos)
 *            LÉAME — no borrar ni renombrar.txt  (aviso para el usuario)
 *            estado.json {"borrados":[ids], "posiciones":{id:{parrafo,...,t}},
 *                         "enlaces":{"items":{url:{n,t}}, "borrados":{url:t}}}
 * Reglas:  lo que falta en un lado se copia al otro; lo borrado en un equipo se
 *          borra en todos; la posición de lectura más reciente gana.
 */
public class Sincronizador {

    public static final String SCOPE = "https://www.googleapis.com/auth/drive.file";
    private static final String API = "https://www.googleapis.com/drive/v3/files";
    private static final String SUBIR = "https://www.googleapis.com/upload/drive/v3/files";
    private static final String CARPETA = "Crátilo";
    private static final String ESTADO = "estado.json";
    private static final String VOCABULARIO = "vocabulario.datos";
    private static final String CONSUMO = "consumo_azure.datos";
    private static final String OIDO = "oido.datos";
    private static final String LEAME = "LÉAME — no borrar ni renombrar.txt";
    private static final String TEXTO_LEAME =
            "Esta carpeta la administra la app Crátilo (lector para aprender idiomas).\n\n"
            + "No borre, mueva ni cambie el nombre de estos archivos desde Google Drive.\n"
            + "Para borrar un documento, manténgalo pulsado en la app: se borra aquí y en todos sus equipos.\n\n"
            + "Cada archivo .json es el texto de un documento importado; el número entre corchetes\n"
            + "es su identificador. estado.json guarda las posiciones de lectura y los borrados.\n"
            + "El documento original (PDF, EPUB...) no se guarda aquí.\n";
    private static final java.util.regex.Pattern CON_ID =
            java.util.regex.Pattern.compile(".*\\[([0-9a-f]{8})\\]\\.json$");
    private static final java.util.regex.Pattern SOLO_ID =
            java.util.regex.Pattern.compile("[0-9a-f]{8}\\.json");

    private static final String PREFS = "sync";
    private static final String K_ACTIVO = "activo";
    private static final String K_CARPETA = "carpeta_id";
    private static final String K_BORRADOS = "borrados_pendientes";
    private static final String K_ULTIMA = "ultima";
    private static final String K_ESTADO = "estado_id";

    private static final String[] CAMPOS_POS = {"parrafo", "inicio", "fin", "palabra_ini", "palabra_fin"};

    /** Evita dos sincronizaciones a la vez. */
    private static final Object CANDADO = new Object();

    public static AuthorizationRequest solicitud() {
        return AuthorizationRequest.builder()
                .setRequestedScopes(Collections.singletonList(new Scope(SCOPE)))
                .build();
    }

    public static boolean activo(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(K_ACTIVO, false);
    }

    public static void activar(Context c, boolean si) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(K_ACTIVO, si).apply();
    }

    public static long ultima(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(K_ULTIMA, 0);
    }

    /** Anota un borrado local para propagarlo a Drive en la próxima sincronización. */
    public static void anotarBorrado(Context c, String id) {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        Set<String> s = new HashSet<>(sp.getStringSet(K_BORRADOS, new HashSet<>()));
        s.add(id);
        sp.edit().putStringSet(K_BORRADOS, s).apply();
    }

    /** Token de acceso sin mostrar pantallas (null si hace falta que el usuario autorice). */
    static String tokenSilencioso(Context c) throws Exception {
        AuthorizationResult r = Tasks.await(Identity.getAuthorizationClient(c).authorize(solicitud()));
        if (r.hasResolution()) return null;
        return r.getAccessToken();
    }

    public static class Resumen {
        public int subidos, bajados, borrados;
        public String error;
    }

    /** Sincronización completa. Llamar fuera del hilo principal. */
    public static Resumen sincronizar(Context ctx) {
        synchronized (CANDADO) {
            return sincronizarSinCandado(ctx.getApplicationContext());
        }
    }

    private static Resumen sincronizarSinCandado(Context c) {
        Resumen res = new Resumen();
        {
            try {
                String token = tokenSilencioso(c);
                if (token == null) {
                    res.error = "Hay que volver a conectar Google Drive.";
                    return res;
                }
                String carpeta = carpeta(c, token);

                // 1. Lo que hay en Drive
                Map<String, String> remotos = new HashMap<>(); // "<id>.json" -> fileId
                Map<String, String> nombres = new HashMap<>(); // "<id>.json" -> nombre en Drive
                JSONObject lista = new JSONObject(pedir("GET", API + "?q=" + enc("'" + carpeta
                        + "' in parents and trashed=false") + "&fields=files(id,name)&pageSize=1000",
                        token, null, null));
                JSONArray fs = lista.optJSONArray("files");
                for (int i = 0; fs != null && i < fs.length(); i++) {
                    JSONObject f = fs.getJSONObject(i);
                    String clave = clave(f.getString("name"));
                    remotos.put(clave, f.getString("id"));
                    nombres.put(clave, f.getString("name"));
                }
                if (!remotos.containsKey(LEAME)) {
                    subirNuevo(token, carpeta, LEAME, TEXTO_LEAME, "text/plain; charset=UTF-8");
                }
                JSONObject estado = new JSONObject();
                if (remotos.containsKey(ESTADO)) {
                    estado = new JSONObject(pedir("GET", API + "/" + remotos.get(ESTADO) + "?alt=media",
                            token, null, null));
                }
                Set<String> borradosRemotos = new HashSet<>();
                JSONArray br = estado.optJSONArray("borrados");
                for (int i = 0; br != null && i < br.length(); i++) borradosRemotos.add(br.getString(i));

                // 2. Borrados hechos en este equipo → Drive
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                Set<String> pendientes = new HashSet<>(sp.getStringSet(K_BORRADOS, new HashSet<>()));
                for (String id : pendientes) {
                    String fid = remotos.remove(id + ".json");
                    if (fid != null) pedir("DELETE", API + "/" + fid, token, null, null);
                    borradosRemotos.add(id);
                    res.borrados++;
                }

                // 3. Borrados hechos en otro equipo → este equipo
                File dir = new File(c.getFilesDir(), "biblioteca");
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                for (String id : borradosRemotos) {
                    File f = new File(dir, id + ".json");
                    if (f.exists() && f.delete()) res.borrados++;
                }

                // 4. Documentos: subir los que faltan en Drive, bajar los que faltan aquí
                Set<String> locales = new HashSet<>();
                File[] arch = dir.listFiles((d, n) -> n.endsWith(".json"));
                if (arch != null) for (File f : arch) locales.add(f.getName());
                for (String nombre : locales) {
                    if (remotos.containsKey(nombre)) {
                        // Archivo antiguo llamado solo "<id>.json": ponerle el título
                        String actual = nombres.get(nombre);
                        if (SOLO_ID.matcher(actual).matches()) {
                            String nuevoNombre = nombreDrive(nombre, new File(dir, nombre));
                            if (!nuevoNombre.equals(actual)) {
                                JSONObject m = new JSONObject().put("name", nuevoNombre);
                                pedir("PATCH", API + "/" + remotos.get(nombre) + "?fields=id", token,
                                        "application/json; charset=UTF-8",
                                        m.toString().getBytes(StandardCharsets.UTF_8));
                            }
                        }
                        continue;
                    }
                    File f = new File(dir, nombre);
                    subirNuevo(token, carpeta, nombreDrive(nombre, f), leer(new FileInputStream(f)));
                    res.subidos++;
                }
                for (Map.Entry<String, String> e : remotos.entrySet()) {
                    String nombre = e.getKey();
                    if (nombre.equals(ESTADO) || !nombre.endsWith(".json")
                            || locales.contains(nombre)) continue;
                    if (borradosRemotos.contains(nombre.replace(".json", ""))) continue;
                    byte[] b = pedir("GET", API + "/" + e.getValue() + "?alt=media", token, null, null)
                            .getBytes(StandardCharsets.UTF_8);
                    try (OutputStream o = new FileOutputStream(new File(dir, nombre))) {
                        o.write(b);
                    }
                    res.bajados++;
                }

                // 5. Posiciones de lectura: gana la más reciente
                JSONObject pos = estado.optJSONObject("posiciones");
                if (pos == null) pos = new JSONObject();
                Set<String> ids = new HashSet<>();
                ids.add(Biblioteca.ID_TIMEO);
                for (String n : locales) ids.add(n.replace(".json", ""));
                mezclarPosiciones(c, pos, ids, borradosRemotos);

                // 6. Guardar estado en Drive
                JSONObject nuevo = new JSONObject();
                nuevo.put("borrados", new JSONArray(borradosRemotos));
                nuevo.put("posiciones", pos);
                nuevo.put("enlaces", Enlaces.mezclar(c, estado.optJSONObject("enlaces")));
                String cuerpo = nuevo.toString();
                if (remotos.containsKey(ESTADO)) {
                    actualizar(token, remotos.get(ESTADO), cuerpo);
                    sp.edit().putString(K_ESTADO, remotos.get(ESTADO)).apply();
                } else {
                    String r = subirNuevo(token, carpeta, ESTADO, cuerpo);
                    sp.edit().putString(K_ESTADO, new JSONObject(r).optString("id")).apply();
                }
                // 7. Vocabulario guardado (método §7.3): archivo aparte, sin extensión .json
                //    para que versiones anteriores no lo tomen por un documento
                JSONObject vocRemoto = null;
                if (remotos.containsKey(VOCABULARIO)) {
                    vocRemoto = new JSONObject(pedir("GET", API + "/" + remotos.get(VOCABULARIO)
                            + "?alt=media", token, null, null));
                }
                String cuerpoVoc = Vocabulario.mezclar(c, vocRemoto).toString();
                if (remotos.containsKey(VOCABULARIO)) actualizar(token, remotos.get(VOCABULARIO), cuerpoVoc);
                else subirNuevo(token, carpeta, VOCABULARIO, cuerpoVoc);
                sp.edit().remove(K_BORRADOS).putLong(K_ULTIMA, System.currentTimeMillis()).apply();
                // 8. Consumo de Azure (suma de los equipos). Aparte: si falla, lo demás ya quedó
                try {
                    String idCon = remotos.get(CONSUMO);
                    JSONObject conRemoto = idCon == null ? null : new JSONObject(pedir("GET",
                            API + "/" + idCon + "?alt=media", token, null, null));
                    String cuerpoCon = ConsumoAzure.mezclar(c, conRemoto).toString();
                    if (idCon != null) actualizar(token, idCon, cuerpoCon);
                    else subirNuevo(token, carpeta, CONSUMO, cuerpoCon);
                } catch (Exception ignored) { }
                // 9. Avance del ejercicio Oído
                try {
                    String idOi = remotos.get(OIDO);
                    JSONObject oiRemoto = idOi == null ? null : new JSONObject(pedir("GET",
                            API + "/" + idOi + "?alt=media", token, null, null));
                    String cuerpoOi = Oido.mezclar(c, oiRemoto).toString();
                    if (idOi != null) actualizar(token, idOi, cuerpoOi);
                    else subirNuevo(token, carpeta, OIDO, cuerpoOi);
                } catch (Exception ignored) { }
            } catch (Exception e) {
                res.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
        }
        return res;
    }

    /**
     * Mezcla posiciones locales y remotas (gana la más reciente). Escribe en el
     * equipo las remotas más nuevas y deja en pos las locales más nuevas.
     * @return true si alguna posición local era más reciente (hay que subir).
     */
    private static boolean mezclarPosiciones(Context c, JSONObject pos, Set<String> ids,
                                             Set<String> borrados) throws Exception {
        SharedPreferences lec = c.getSharedPreferences("lector", Context.MODE_PRIVATE);
        for (String k : lec.getAll().keySet()) {
            if (k.endsWith("_t")) ids.add(k.substring(0, k.length() - 2));
        }
        for (Iterator<String> it = pos.keys(); it.hasNext(); ) ids.add(it.next());
        boolean subir = false;
        SharedPreferences.Editor ed = lec.edit();
        for (String id : ids) {
            if (borrados.contains(id)) {
                pos.remove(id);
                continue;
            }
            long tLocal = lec.getLong(id + "_t", 0);
            JSONObject r = pos.optJSONObject(id);
            long tRemoto = r == null ? 0 : r.optLong("t", 0);
            if (tRemoto > tLocal && r != null) {
                for (String k : CAMPOS_POS) ed.putInt(id + "_" + k, r.optInt(k, -1));
                ed.putLong(id + "_t", tRemoto);
            } else if (tLocal > tRemoto) {
                JSONObject o = new JSONObject();
                for (String k : CAMPOS_POS) o.put(k, lec.getInt(id + "_" + k, -1));
                o.put("t", tLocal);
                pos.put(id, o);
                subir = true;
            }
        }
        ed.commit();
        return subir;
    }

    /**
     * Sincronización rápida solo de posiciones de lectura (estado.json):
     * 2 o 3 solicitudes. Para usar con frecuencia mientras se lee.
     */
    public static Resumen sincronizarPosiciones(Context ctx) {
        Context c = ctx.getApplicationContext();
        Resumen res = new Resumen();
        synchronized (CANDADO) {
            try {
                String token = tokenSilencioso(c);
                if (token == null) {
                    res.error = "Hay que volver a conectar Google Drive.";
                    return res;
                }
                SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
                String estadoId = sp.getString(K_ESTADO, null);
                String texto = null;
                if (estadoId != null) {
                    try {
                        texto = pedir("GET", API + "/" + estadoId + "?alt=media", token, null, null);
                    } catch (Exception e) {
                        estadoId = null;
                    }
                }
                if (estadoId == null) {
                    String carpeta = carpeta(c, token);
                    JSONObject l = new JSONObject(pedir("GET", API + "?q=" + enc("name='" + ESTADO
                            + "' and '" + carpeta + "' in parents and trashed=false")
                            + "&fields=files(id)", token, null, null));
                    JSONArray fs = l.optJSONArray("files");
                    if (fs == null || fs.length() == 0) {
                        // Aún no existe: la sincronización completa lo crea
                        return sincronizarSinCandado(c);
                    }
                    estadoId = fs.getJSONObject(0).getString("id");
                    sp.edit().putString(K_ESTADO, estadoId).apply();
                    texto = pedir("GET", API + "/" + estadoId + "?alt=media", token, null, null);
                }
                JSONObject estado = new JSONObject(texto);
                JSONObject pos = estado.optJSONObject("posiciones");
                if (pos == null) pos = new JSONObject();
                Set<String> borrados = new HashSet<>();
                JSONArray br = estado.optJSONArray("borrados");
                for (int i = 0; br != null && i < br.length(); i++) borrados.add(br.getString(i));
                if (mezclarPosiciones(c, pos, new HashSet<>(), borrados)) {
                    estado.put("posiciones", pos);
                    actualizar(token, estadoId, estado.toString());
                }
            } catch (Exception e) {
                res.error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            }
        }
        return res;
    }

    // ---------- Drive REST ----------

    private static String carpeta(Context c, String token) throws Exception {
        SharedPreferences sp = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String id = sp.getString(K_CARPETA, null);
        if (id != null) {
            try {
                JSONObject f = new JSONObject(pedir("GET", API + "/" + id + "?fields=id,trashed",
                        token, null, null));
                if (!f.optBoolean("trashed")) return id;
            } catch (Exception ignored) { }
        }
        JSONObject l = new JSONObject(pedir("GET", API + "?q=" + enc(
                "mimeType='application/vnd.google-apps.folder' and name='" + CARPETA
                        + "' and trashed=false") + "&fields=files(id)", token, null, null));
        JSONArray fs = l.optJSONArray("files");
        if (fs != null && fs.length() > 0) {
            id = fs.getJSONObject(0).getString("id");
        } else {
            JSONObject m = new JSONObject();
            m.put("name", CARPETA);
            m.put("mimeType", "application/vnd.google-apps.folder");
            id = new JSONObject(pedir("POST", API + "?fields=id", token, "application/json; charset=UTF-8",
                    m.toString().getBytes(StandardCharsets.UTF_8))).getString("id");
        }
        sp.edit().putString(K_CARPETA, id).apply();
        return id;
    }

    /** "<id>.json" a partir del nombre en Drive ("Título · PDF [id].json" o "<id>.json"). */
    static String clave(String nombre) {
        java.util.regex.Matcher m = CON_ID.matcher(nombre);
        return m.matches() ? m.group(1) + ".json" : nombre;
    }

    /** Nombre legible en Drive: "Título · FORMATO [id].json". */
    private static String nombreDrive(String archivo, File local) {
        String id = archivo.replace(".json", "");
        String titulo = "", formato = "";
        try {
            JSONObject j = new JSONObject(leer(new FileInputStream(local)));
            titulo = j.optString("title", "");
            formato = j.optString("formato", "");
        } catch (Exception ignored) { }
        titulo = titulo.replaceAll("[\\p{Cntrl}/\\\\\\[\\]]", " ").replaceAll("\\s+", " ").trim();
        if (titulo.length() > 80) titulo = titulo.substring(0, 80).trim();
        StringBuilder n = new StringBuilder(titulo.isEmpty() ? "Documento" : titulo);
        if (!formato.isEmpty()) n.append(" · ").append(formato.toUpperCase());
        return n.append(" [").append(id).append("].json").toString();
    }

    private static String subirNuevo(String token, String carpeta, String nombre, String contenido)
            throws Exception {
        return subirNuevo(token, carpeta, nombre, contenido, "application/json; charset=UTF-8");
    }

    private static String subirNuevo(String token, String carpeta, String nombre, String contenido,
                                     String tipo) throws Exception {
        String limite = "cratilo" + System.nanoTime();
        JSONObject meta = new JSONObject();
        meta.put("name", nombre);
        meta.put("parents", new JSONArray().put(carpeta));
        String cuerpo = "--" + limite + "\r\n"
                + "Content-Type: application/json; charset=UTF-8\r\n\r\n"
                + meta + "\r\n"
                + "--" + limite + "\r\n"
                + "Content-Type: " + tipo + "\r\n\r\n"
                + contenido + "\r\n"
                + "--" + limite + "--";
        return pedir("POST", SUBIR + "?uploadType=multipart&fields=id", token,
                "multipart/related; boundary=" + limite, cuerpo.getBytes(StandardCharsets.UTF_8));
    }

    private static void actualizar(String token, String fileId, String contenido) throws Exception {
        // HttpURLConnection no admite PATCH: Google acepta POST con X-HTTP-Method-Override
        pedir("PATCH", SUBIR + "/" + fileId + "?uploadType=media", token,
                "application/json; charset=UTF-8", contenido.getBytes(StandardCharsets.UTF_8));
    }

    private static String pedir(String metodo, String url, String token, String tipo, byte[] cuerpo)
            throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            if ("PATCH".equals(metodo)) {
                c.setRequestMethod("POST");
                c.setRequestProperty("X-HTTP-Method-Override", "PATCH");
            } else {
                c.setRequestMethod(metodo);
            }
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Authorization", "Bearer " + token);
            if (cuerpo != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", tipo);
                try (OutputStream o = c.getOutputStream()) {
                    o.write(cuerpo);
                }
            }
            int code = c.getResponseCode();
            InputStream in = code < 400 ? c.getInputStream() : c.getErrorStream();
            String r = in == null ? "" : leer(in);
            if (code == 404 && "DELETE".equals(metodo)) return "";
            if (code >= 400) throw new Exception("Drive respondió " + code + ": " + recortar(r));
            return r;
        } finally {
            c.disconnect();
        }
    }

    private static String recortar(String s) {
        return s.length() > 200 ? s.substring(0, 200) : s;
    }

    private static String enc(String s) throws Exception {
        return URLEncoder.encode(s, "UTF-8");
    }

    private static String leer(InputStream in) throws Exception {
        try (InputStream i = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[65536];
            int n;
            while ((n = i.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }
}
