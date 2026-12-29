package com.colombiaje.idiomas;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Azure Speech por REST (sin SDK): evaluación de la pronunciación de grabaciones de hasta 30 s.
 * La clave la pega el usuario; se guarda cifrada con el Keystore del equipo y no sale de él
 * salvo hacia Azure.
 */
final class Azure {

    static final int MAX_SEG = 30;
    /** Por debajo de esto un sonido se considera fallado; desde BIEN, logrado. */
    static final int FLOJO = 60, BIEN = 80;

    private static final String PREFS = "azure", ALIAS = "cratilo_azure";

    private Azure() { }

    private static SharedPreferences sp(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---------- Modo y clave ----------

    static boolean activado(Context c) {
        return sp(c).getBoolean("activado", false);
    }

    static void activar(Context c, boolean si) {
        sp(c).edit().putBoolean("activado", si).apply();
    }

    static String region(Context c) {
        return sp(c).getString("region", "eastus");
    }

    static boolean hayClave(Context c) {
        return clave(c) != null;
    }

    private static SecretKey llave() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return g.generateKey();
    }

    static boolean guardarClave(Context c, String clave, String region) {
        try {
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.ENCRYPT_MODE, llave());
            byte[] cifrado = x.doFinal(clave.getBytes(StandardCharsets.UTF_8));
            sp(c).edit().putString("clave", Base64.encodeToString(cifrado, Base64.NO_WRAP))
                    .putString("iv", Base64.encodeToString(x.getIV(), Base64.NO_WRAP))
                    .putString("region", region).apply();
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    static void borrarClave(Context c) {
        sp(c).edit().remove("clave").remove("iv").putBoolean("activado", false).apply();
    }

    private static String clave(Context c) {
        String k = sp(c).getString("clave", null), iv = sp(c).getString("iv", null);
        if (k == null || iv == null) return null;
        try {
            Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
            x.init(Cipher.DECRYPT_MODE, llave(), new GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)));
            return new String(x.doFinal(Base64.decode(k, Base64.NO_WRAP)), StandardCharsets.UTF_8);
        } catch (Exception e) {
            return null; // copia restaurada en otro equipo: hay que volver a pegarla
        }
    }

    static boolean regionValida(String r) {
        return r.matches("[a-z0-9]{3,30}");
    }

    /** Código HTTP de pedir un token (200 = clave y región correctas; no gasta cuota); -1 sin red. */
    static int probar(String clave, String region) {
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL("https://" + region
                    + ".api.cognitive.microsoft.com/sts/v1.0/issueToken").openConnection();
            h.setRequestMethod("POST");
            h.setConnectTimeout(10000);
            h.setReadTimeout(10000);
            h.setDoOutput(true);
            h.setFixedLengthStreamingMode(0);
            h.setRequestProperty("Ocp-Apim-Subscription-Key", clave);
            h.getOutputStream().close();
            return h.getResponseCode();
        } catch (Exception e) {
            return -1;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    // ---------- Voz para frases y párrafos ----------

    static final String ANDROID = "android";
    /** Voces que se ofrecen: {nombre técnico, nombre, m(ujer)/h(ombre)}. */
    static final String[][] VOCES = {{"en-US-AvaNeural", "Ava", "m"}, {"en-US-AndrewNeural", "Andrew", "h"},
            {"en-US-EmmaNeural", "Emma", "m"}, {"en-US-BrianNeural", "Brian", "h"},
            {"en-US-JennyNeural", "Jenny", "m"}, {"en-US-GuyNeural", "Guy", "h"}};

    static String voz(Context c) {
        return sp(c).getString("voz", VOCES[0][0]);
    }

    static void elegirVoz(Context c, String v) {
        sp(c).edit().putString("voz", v).apply();
    }

    /** ¿La voz elegida suena también en las palabras que tienen grabación humana? */
    static boolean vozEnPalabras(Context c) {
        return sp(c).getBoolean("voz_palabras", false) && (hablaAzure(c) || ANDROID.equals(voz(c)));
    }

    static boolean marcaPalabras(Context c) {
        return sp(c).getBoolean("voz_palabras", false);
    }

    static void marcarPalabras(Context c, boolean si) {
        sp(c).edit().putBoolean("voz_palabras", si).apply();
    }

    /** Grabación humana que debe sonar para la palabra; null si no hay o si se prefirió la voz elegida. */
    static String[] grabacion(Context c, String palabra) {
        return vozEnPalabras(c) || !Diccionario.listo() ? null : Diccionario.audioDe(palabra);
    }

    static String nombreVoz(String v) {
        for (String[] x : VOCES) if (x[0].equals(v)) return x[1];
        return v;
    }

    /** ¿Frases y párrafos con Azure? (modo activo, clave puesta y una voz de Azure elegida) */
    static boolean hablaAzure(Context c) {
        return activado(c) && !ANDROID.equals(voz(c)) && hayClave(c);
    }

    /** Voces de VOCES que existen en la región, según Azure (no gasta cuota); null si no se pudo consultar. */
    static Set<String> vocesDisponibles(Context c) {
        String clave = clave(c);
        if (clave == null) return null;
        HttpURLConnection h = null;
        try {
            h = (HttpURLConnection) new URL("https://" + region(c)
                    + ".tts.speech.microsoft.com/cognitiveservices/voices/list").openConnection();
            h.setConnectTimeout(8000);
            h.setReadTimeout(15000);
            h.setRequestProperty("Ocp-Apim-Subscription-Key", clave);
            if (h.getResponseCode() != 200) return null;
            JSONArray l = new JSONArray(leerTodo(h.getInputStream()));
            Set<String> r = new HashSet<>();
            for (int i = 0; i < l.length(); i++) {
                String n = l.getJSONObject(i).optString("ShortName");
                for (String[] v : VOCES) if (v[0].equals(n)) r.add(n);
            }
            return r;
        } catch (Exception e) {
            return null;
        } finally {
            if (h != null) h.disconnect();
        }
    }

    /**
     * MP3 del texto con esa voz; velocidad en % (0 = normal, -40 = lento). Si ya se pidió antes,
     * devuelve el guardado sin gastar. Llamar fuera del hilo principal.
     */
    static File sintetizar(Context c, String texto, String voz, int velocidad) throws Fallo {
        String limpio = texto.replaceAll("\\s+", " ").trim();
        File f = new File(VozAzure.carpeta(c), huella(voz + "|" + velocidad + "|" + limpio) + ".mp3");
        if (f.length() > 0) return f;
        String clave = clave(c);
        if (clave == null) throw new Fallo(R.string.az_sin_clave, null);
        String dentro = limpio.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        if (velocidad != 0) dentro = "<prosody rate='" + velocidad + "%'>" + dentro + "</prosody>";
        // Azure cobra el texto y las marcas, salvo <speak> y <voice>
        int cobro = dentro.codePointCount(0, dentro.length());
        if (!ConsumoAzure.cabeVoz(c, cobro)) throw new Fallo(R.string.voz_az_tope, null);
        byte[] ssml = ("<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'><voice name='"
                + voz + "'>" + dentro + "</voice></speak>").getBytes(StandardCharsets.UTF_8);
        HttpURLConnection h = null;
        File tmp = new File(f.getPath() + ".tmp");
        boolean cobrado = false;
        String nota = "«" + (limpio.length() > 28 ? limpio.substring(0, 28) + "…" : limpio) + "» " + nombreVoz(voz)
                + (velocidad == 0 ? "" : " " + velocidad + " %");
        try {
            h = (HttpURLConnection) new URL("https://" + region(c)
                    + ".tts.speech.microsoft.com/cognitiveservices/v1").openConnection();
            h.setRequestMethod("POST");
            h.setConnectTimeout(8000);
            h.setReadTimeout(30000);
            h.setDoOutput(true);
            h.setFixedLengthStreamingMode(ssml.length);
            h.setRequestProperty("Ocp-Apim-Subscription-Key", clave);
            h.setRequestProperty("Content-Type", "application/ssml+xml");
            h.setRequestProperty("X-Microsoft-OutputFormat", "audio-24khz-48kbitrate-mono-mp3");
            h.setRequestProperty("User-Agent", "Cratilo");
            try (OutputStream o = h.getOutputStream()) {
                o.write(ssml);
            }
            int codigo = h.getResponseCode();
            if (codigo == 401) throw new Fallo(R.string.az_clave_mala, null);
            if (codigo == 429 || codigo == 403) throw new Fallo(R.string.voz_az_cuota, String.valueOf(codigo));
            if (codigo != 200) throw new Fallo(R.string.voz_az_error, String.valueOf(codigo));
            ConsumoAzure.sumarCaracteres(c, cobro, nota);
            cobrado = true;
            try (InputStream in = h.getInputStream(); FileOutputStream o = new FileOutputStream(tmp)) {
                byte[] b = new byte[16384];
                int n;
                while ((n = in.read(b)) != -1) o.write(b, 0, n);
            }
            if (tmp.length() == 0 || !tmp.renameTo(f)) throw new Fallo(R.string.voz_az_error, "audio");
            VozAzure.recortar(c);
            return f;
        } catch (java.net.SocketTimeoutException e) {
            // Sin respuesta a tiempo: Azure pudo cobrarlo; se cuenta para no quedarse corto
            if (!cobrado) ConsumoAzure.sumarCaracteres(c, cobro, nota + " · sin respuesta");
            throw new Fallo(R.string.voz_az_sin_red, null);
        } catch (IOException e) {
            throw new Fallo(R.string.voz_az_sin_red, null);
        } finally {
            if (h != null) h.disconnect();
            //noinspection ResultOfMethodCallIgnored
            tmp.delete();
        }
    }

    private static String huella(String s) {
        try {
            StringBuilder b = new StringBuilder();
            for (byte x : java.security.MessageDigest.getInstance("SHA-1").digest(s.getBytes(StandardCharsets.UTF_8))) {
                b.append(String.format("%02x", x));
            }
            return b.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode()) + s.length();
        }
    }

    // ---------- Evaluación ----------

    /** ¿Se entendió la palabra sin decirle a Azure cuál era? */
    static final int SIN_COMPROBAR = 0, IGUAL = 1, DUDOSA = 2, OTRA = 3;

    static final class Sonido {
        String signo;   // en la notación de la tabla Sonidos
        int nota;
        int ms;         // duración; 0 si Azure no la dio
        String oido;    // el que más se pareció, si no es el esperado; null si coincide o no se sabe
    }

    static final class Palabra {
        String texto, error; // None, Omission, Insertion, Mispronunciation; SinEvaluar (de la app)
        int nota;
        final List<Sonido> sonidos = new ArrayList<>();

        boolean evaluada() {
            return !"Omission".equals(error) && !"Insertion".equals(error) && !"SinEvaluar".equals(error);
        }

        /** Sonidos logrados; una vocal débil alargada no cuenta. */
        int logrados() {
            Sonido[] inv = vocalInvertida();
            int n = 0;
            for (Sonido s : sonidos) if (s.nota >= BIEN && (inv == null || inv[1] != s)) n++;
            return n;
        }

        /** Nota del sonido más bajo (la de la palabra si no hay detalle). */
        int minima() {
            int m = nota;
            for (Sonido s : sonidos) m = Math.min(m, s.nota);
            return m;
        }

        /** {vocal plena más larga, schwa más larga que ella}, si la débil duró claramente más; o null. */
        Sonido[] vocalInvertida() {
            Sonido plena = null, debil = null;
            for (Sonido s : sonidos) {
                if (s.ms <= 0 || !esVocal(s.signo)) continue;
                if (s.signo.equals("ə")) {
                    if (debil == null || s.ms > debil.ms) debil = s;
                } else if (!s.signo.equals("ɚ") && (plena == null || s.ms > plena.ms)) plena = s;
            }
            return plena != null && debil != null && debil.ms >= 110 && debil.ms > plena.ms * 1.3
                    ? new Sonido[]{plena, debil} : null;
        }
    }

    static final class Evaluacion {
        int total, exactitud, fluidez, completo;
        int comprobacion = SIN_COMPROBAR; // solo en Palabra
        String entendido;                 // lo que Azure reconoció sin saber la palabra; "" = nada
        int sinEvaluar;   // palabras del final que Azure no alcanzó a evaluar
        boolean baja;     // la grabación tiene muy poco volumen
        boolean repetida; // ya estaba evaluada: no gastó cuota
        final List<Palabra> palabras = new ArrayList<>();
    }

    /** Problema explicable al usuario: el mensaje es un id de texto. */
    static final class Fallo extends Exception {
        final int texto;
        final String detalle;

        Fallo(int texto, String detalle) {
            super(detalle);
            this.texto = texto;
            this.detalle = detalle;
        }
    }

    /**
     * Evalúa la grabación contra el texto. Llamar fuera del hilo principal.
     * esPalabra: además la reconoce sin decirle a Azure qué palabra se esperaba, porque la nota
     * solo mide parecido con lo esperado (decir kitchen por common dio 53).
     */
    static Evaluacion evaluar(Context c, File audio, String texto, boolean esPalabra) throws Fallo {
        File guardada = new File(audio.getPath() + ".eval");
        String marca = "v3·" + audio.lastModified() + "·" + audio.length();
        try {
            JSONObject g = new JSONObject(new String(Files.readAllBytes(guardada.toPath()), StandardCharsets.UTF_8));
            if (marca.equals(g.optString("marca"))) {
                Evaluacion e = leer(g.getJSONObject("r"));
                if (e != null && (!esPalabra || g.has("libre"))) {
                    completar(e, texto);
                    if (esPalabra) comprobarPalabra(e, texto, g.getJSONObject("libre"));
                    e.repetida = true;
                    e.baja = g.optBoolean("baja");
                    return e;
                }
            }
        } catch (Exception ignored) { }

        String clave = clave(c);
        if (clave == null) throw new Fallo(R.string.az_sin_clave, null);
        short[] pcm = decodificar(audio);
        if (pcm == null || pcm.length == 0) throw new Fallo(R.string.az_audio, null);
        pcm = Wav.acortarPausas(pcm);
        int seg = (pcm.length + Wav.HZ - 1) / Wav.HZ;
        if (seg > MAX_SEG) throw new Fallo(R.string.az_largo, null);
        if (!ConsumoAzure.cabe(c, esPalabra ? 2 * seg : seg)) throw new Fallo(R.string.az_tope, null);
        byte[] wav = Wav.conCabecera(pcm);

        String parametros;
        try {
            parametros = new JSONObject().put("ReferenceText", texto)
                    .put("GradingSystem", "HundredMark").put("Granularity", "Phoneme")
                    .put("Dimension", "Comprehensive").put("EnableMiscue", "True")
                    .put("PhonemeAlphabet", "IPA").put("NBestPhonemeCount", 5).toString();
        } catch (Exception e) {
            throw new Fallo(R.string.az_error, "texto");
        }
        String nota = "«" + (texto.length() > 28 ? texto.substring(0, 28) + "…" : texto) + "»";
        JSONObject r = enviar(c, clave, wav, seg, parametros, nota);
        Evaluacion e = "Success".equals(r.optString("RecognitionStatus")) ? leer(r) : null;
        if (e == null) {
            throw new Fallo("Success".equals(r.optString("RecognitionStatus")) ? R.string.az_error
                    : R.string.az_no_entendio, "sin evaluación");
        }
        completar(e, texto);
        int pico = 0;
        for (short s : pcm) pico = Math.max(pico, Math.abs(s));
        e.baja = pico < 1600; // unos -26 dBFS en el punto más fuerte
        JSONObject libre = null;
        if (esPalabra) {
            try {
                libre = enviar(c, clave, wav, seg, null, nota + " · qué se entendió");
                comprobarPalabra(e, texto, libre);
            } catch (Fallo f) {
                libre = null; // la nota ya se tiene; solo queda sin comprobar qué se entendió
            }
        }
        try (FileOutputStream o = new FileOutputStream(guardada)) {
            o.write(new JSONObject().put("marca", marca).put("r", r).put("libre", libre)
                    .put("baja", e.baja).toString()
                    .getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignored) { }
        // Si se dijo otra palabra, sus sonidos no dicen nada de los esperados
        if (e.comprobacion != OTRA) anotarSonidos(c, e);
        return e;
    }

    /** Una solicitud a Azure; parametros == null: reconocer sin texto de referencia. Suma el consumo. */
    private static JSONObject enviar(Context c, String clave, byte[] wav, int seg, String parametros,
                                     String nota) throws Fallo {
        HttpURLConnection h = null;
        String cuerpo;
        int codigo;
        boolean enviado = false;
        try {
            h = (HttpURLConnection) new URL("https://" + region(c) + ".stt.speech.microsoft.com"
                    + "/speech/recognition/conversation/cognitiveservices/v1"
                    + "?language=en-US&format=detailed&profanity=raw").openConnection();
            h.setRequestMethod("POST");
            h.setConnectTimeout(10000);
            h.setReadTimeout(parametros == null ? 12000 : 25000);
            h.setDoOutput(true);
            h.setFixedLengthStreamingMode(wav.length);
            h.setRequestProperty("Ocp-Apim-Subscription-Key", clave);
            h.setRequestProperty("Accept", "application/json");
            h.setRequestProperty("Content-Type", "audio/wav; codecs=audio/pcm; samplerate=16000");
            if (parametros != null) {
                h.setRequestProperty("Pronunciation-Assessment", Base64.encodeToString(
                        parametros.getBytes(StandardCharsets.UTF_8), Base64.NO_WRAP));
            }
            try (OutputStream o = h.getOutputStream()) {
                o.write(wav);
            }
            enviado = true;
            codigo = h.getResponseCode();
            InputStream in = codigo < 400 ? h.getInputStream() : h.getErrorStream();
            cuerpo = in == null ? "" : leerTodo(in);
        } catch (IOException e) {
            // Si el audio alcanzó a salir, Azure pudo cobrarlo: se cuenta, para no quedarse corto
            if (enviado) ConsumoAzure.sumarSegundos(c, seg, nota + " · sin respuesta");
            throw new Fallo(R.string.az_sin_red, null);
        } catch (Exception e) {
            throw new Fallo(R.string.az_error, e.getClass().getSimpleName());
        } finally {
            if (h != null) h.disconnect();
        }
        if (codigo == 401) throw new Fallo(R.string.az_clave_mala, null);
        if (codigo == 429 || codigo == 403) throw new Fallo(R.string.az_cuota, String.valueOf(codigo));
        if (codigo != 200) throw new Fallo(R.string.az_error, String.valueOf(codigo));
        ConsumoAzure.sumarSegundos(c, seg, nota);
        try {
            return new JSONObject(cuerpo);
        } catch (Exception e) {
            throw new Fallo(R.string.az_error, "respuesta inesperada");
        }
    }

    /**
     * Azure puede dejar de escuchar en una pausa y devolver solo el comienzo. Las palabras del texto
     * que no aparecen al final se agregan como "SinEvaluar", para no dar un resultado incompleto por completo.
     */
    private static void completar(Evaluacion e, String texto) {
        String[] ref = limpiar(texto).split(" ");
        int leidas = 0;
        String ultima = null;
        for (Palabra p : e.palabras) {
            if ("Insertion".equals(p.error)) continue;
            leidas += limpiar(p.texto).split(" ").length;
            String[] w = limpiar(p.texto).split(" ");
            ultima = w[w.length - 1];
        }
        if (ultima == null || leidas >= ref.length) return;
        int hasta = -1; // posición de la última palabra evaluada, cerca de donde debería estar
        for (int d = 0; d <= 3 && hasta < 0; d++) {
            if (leidas - 1 + d < ref.length && ref[leidas - 1 + d].equals(ultima)) hasta = leidas - 1 + d;
            else if (leidas - 1 - d >= 0 && ref[leidas - 1 - d].equals(ultima)) hasta = leidas - 1 - d;
        }
        if (hasta < 0) hasta = leidas - 1;
        for (int i = hasta + 1; i < ref.length; i++) {
            Palabra p = new Palabra();
            p.texto = ref[i];
            p.error = "SinEvaluar";
            e.palabras.add(p);
            e.sinEvaluar++;
        }
    }

    /** Compara lo que Azure reconoció sin ayuda con la palabra esperada (vale también si suena igual). */
    private static void comprobarPalabra(Evaluacion e, String esperada, JSONObject libre) {
        String buscada = limpiar(esperada);
        e.entendido = "";
        e.comprobacion = OTRA;
        JSONArray nb = "Success".equals(libre.optString("RecognitionStatus")) ? libre.optJSONArray("NBest") : null;
        for (int i = 0; nb != null && i < nb.length(); i++) {
            JSONObject o = nb.optJSONObject(i);
            String t = o == null ? "" : limpiar(o.optString("Lexical"));
            if (t.isEmpty()) continue;
            if (e.entendido.isEmpty()) e.entendido = t;
            if (t.equals(buscada) || !t.contains(" ") && Diccionario.suenanIgual(t, buscada)) {
                e.comprobacion = t.equals(e.entendido) ? IGUAL : DUDOSA;
                return;
            }
        }
    }

    private static String limpiar(String t) {
        return t.toLowerCase(java.util.Locale.ROOT).replace('\u2019', '\'')
                .replaceAll("[^\\p{L}\\p{N}' ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** Las notas vienen en el propio objeto (REST) o dentro de "PronunciationAssessment" (SDK). */
    private static JSONObject notas(JSONObject o) {
        JSONObject p = o.optJSONObject("PronunciationAssessment");
        return p == null ? o : p;
    }

    private static int nota(JSONObject o, String k) {
        return (int) Math.round(notas(o).optDouble(k, 0));
    }

    private static Evaluacion leer(JSONObject r) {
        JSONArray nb = r.optJSONArray("NBest");
        JSONObject m = nb == null ? null : nb.optJSONObject(0);
        if (m == null || !notas(m).has("AccuracyScore")) return null;
        Evaluacion e = new Evaluacion();
        e.exactitud = nota(m, "AccuracyScore");
        e.fluidez = nota(m, "FluencyScore");
        e.completo = nota(m, "CompletenessScore");
        e.total = notas(m).has("PronScore") ? nota(m, "PronScore") : e.exactitud;
        JSONArray ws = m.optJSONArray("Words");
        for (int i = 0; ws != null && i < ws.length(); i++) {
            JSONObject w = ws.optJSONObject(i);
            if (w == null) continue;
            Palabra p = new Palabra();
            p.texto = w.optString("Word");
            p.nota = nota(w, "AccuracyScore");
            p.error = notas(w).optString("ErrorType", "None");
            JSONArray fs = w.optJSONArray("Phonemes");
            for (int k = 0; fs != null && k < fs.length(); k++) {
                JSONObject f = fs.optJSONObject(k);
                String signo = f == null ? "" : signo(f.optString("Phoneme"));
                if (signo.isEmpty()) continue;
                Sonido s = new Sonido();
                s.signo = signo;
                s.nota = nota(f, "AccuracyScore");
                s.ms = (int) (f.optLong("Duration", 0) / 10000); // viene en unidades de 100 ns
                JSONArray cand = notas(f).optJSONArray("NBestPhonemes");
                JSONObject uno = cand == null ? null : cand.optJSONObject(0);
                String oido = uno == null ? "" : signo(uno.optString("Phoneme"));
                if (!oido.isEmpty() && !oido.equals(signo)) s.oido = oido;
                p.sonidos.add(s);
            }
            e.palabras.add(p);
        }
        return e.palabras.isEmpty() ? null : e;
    }

    /** Por si Azure responde con el alfabeto SAPI en lugar de IPA. */
    private static final Map<String, String> SAPI = new HashMap<>();

    static {
        String[] t = ("aa ɑ ae æ ah ʌ ao ɔ aw aʊ ax ə ay aɪ ch tʃ dh ð eh ɛ er ɝ ey eɪ hh h ih ɪ iy iː jh dʒ "
                + "ng ŋ ow oʊ oy ɔɪ sh ʃ th θ uh ʊ uw uː y j zh ʒ").split(" ");
        for (int i = 0; i < t.length; i += 2) SAPI.put(t[i], t[i + 1]);
    }

    /** Vocal sola o combinada con otro sonido (/ɑɹ/, /ɔɹ/). */
    static boolean esVocal(String signo) {
        for (String x : Sonidos.desglosar(signo)) {
            Sonidos.Sonido t = Sonidos.buscar(x);
            if (t != null && t.grupo <= 2) return true;
        }
        return false;
    }

    private static String signo(String f) {
        String s = SAPI.get(f);
        if (s != null) return s;
        List<String> l = Sonidos.desglosar(f);
        return l.isEmpty() ? f : String.join("", l);
    }

    // ---------- Sonidos débiles: fallan en 3 de los últimos 5 intentos ----------

    private static void anotarSonidos(Context c, Evaluacion e) {
        // Historial nuevo (h2): el anterior incluía grabaciones cortadas y contaba un solo fallo por párrafo
        Map<String, int[]> bien = new HashMap<>();
        for (Palabra p : e.palabras) {
            if (!p.evaluada()) continue;
            for (Sonido s : p.sonidos) {
                int[] n = bien.get(s.signo);
                if (n == null) bien.put(s.signo, n = new int[2]);
                n[s.nota >= FLOJO ? 0 : 1]++;
            }
        }
        SharedPreferences.Editor ed = sp(c).edit();
        for (Map.Entry<String, int[]> x : bien.entrySet()) {
            String h = sp(c).getString("h2:" + x.getKey(), "")
                    + (x.getValue()[1] <= x.getValue()[0] ? "1" : "0");
            ed.putString("h2:" + x.getKey(), h.length() > 5 ? h.substring(h.length() - 5) : h);
        }
        ed.commit();
    }

    static boolean debil(Context c, String signo) {
        String h = sp(c).getString("h2:" + signo, "");
        return h.length() - h.replace("0", "").length() >= 3;
    }

    /** Sonidos débiles que aparecen en esta evaluación. */
    static Set<String> debiles(Context c, Evaluacion e) {
        Set<String> r = new HashSet<>();
        for (Palabra p : e.palabras) for (Sonido s : p.sonidos) if (s.nota < BIEN && debil(c, s.signo)) r.add(s.signo);
        return r;
    }

    // ---------- Audio ----------

    /** Decodifica la grabación (AAC) a PCM mono de 16 kHz; null si no se pudo. */
    private static short[] decodificar(File audio) {
        MediaExtractor ex = new MediaExtractor();
        MediaCodec dec = null;
        try {
            ex.setDataSource(audio.getAbsolutePath());
            MediaFormat fmt = null;
            for (int i = 0; i < ex.getTrackCount() && fmt == null; i++) {
                String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    ex.selectTrack(i);
                    fmt = ex.getTrackFormat(i);
                }
            }
            if (fmt == null) return null;
            int hz = fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            int canales = fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            dec = MediaCodec.createDecoderByType(fmt.getString(MediaFormat.KEY_MIME));
            dec.configure(fmt, null, null, 0);
            dec.start();
            short[] pcm = new short[hz * 10];
            int n = 0;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean finEntrada = false, finSalida = false;
            long limite = System.currentTimeMillis() + 20000;
            while (!finSalida) {
                if (System.currentTimeMillis() > limite) return null;
                if (!finEntrada) {
                    int in = dec.dequeueInputBuffer(10000);
                    if (in >= 0) {
                        int leidos = ex.readSampleData(dec.getInputBuffer(in), 0);
                        if (leidos < 0) {
                            dec.queueInputBuffer(in, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            finEntrada = true;
                        } else {
                            dec.queueInputBuffer(in, 0, leidos, ex.getSampleTime(), 0);
                            ex.advance();
                        }
                    }
                }
                int out = dec.dequeueOutputBuffer(info, 10000);
                if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat of = dec.getOutputFormat();
                    hz = of.getInteger(MediaFormat.KEY_SAMPLE_RATE);
                    canales = of.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
                } else if (out >= 0) {
                    ByteBuffer b = dec.getOutputBuffer(out);
                    if (b != null && info.size > 0) {
                        b.position(info.offset);
                        b.limit(info.offset + info.size);
                        b.order(ByteOrder.LITTLE_ENDIAN);
                        while (b.remaining() >= 2 * canales) {
                            int s = 0;
                            for (int k = 0; k < canales; k++) s += b.getShort();
                            if (n == pcm.length) pcm = Arrays.copyOf(pcm, n * 2);
                            pcm[n++] = (short) (s / canales);
                        }
                    }
                    dec.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) finSalida = true;
                }
            }
            return Wav.a16k(Arrays.copyOf(pcm, n), hz);
        } catch (Exception e) {
            return null;
        } finally {
            if (dec != null) dec.release();
            ex.release();
        }
    }

    private static String leerTodo(InputStream in) throws IOException {
        try (InputStream i = in) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            int n;
            while ((n = i.read(b)) != -1) o.write(b, 0, n);
            return o.toString("UTF-8");
        }
    }
}
