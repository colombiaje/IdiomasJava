package com.colombiaje.idiomas;

import android.content.Context;
import android.content.Intent;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.ClickableSpan;
import android.view.View;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Sonidos del inglés americano (General American), para el botón Sonidos (método §7).
 * Cada sonido: símbolo IPA, grupo, 3 ejemplos ("sh[i]p" = letras del sonido), par mínimo,
 * cómo se articula (inglés / español) y grabación libre del sonido aislado en Wikimedia Commons.
 */
final class Sonidos {

    private Sonidos() { }

    static final String[] GRUPOS = {"Vocales cortas", "Vocales largas", "Diptongos", "Consonantes",
            "Combinaciones y variantes"};

    static final class Sonido {
        final String ipa, nombre, archivo, parPalabra, parOtra, parIpa, tipEn, tipEs;
        final int grupo;
        final String[] ejemplos;

        Sonido(int grupo, String ipa, String nombre, String archivo, String[] ejemplos,
               String parPalabra, String parOtra, String parIpa, String tipEn, String tipEs) {
            this.grupo = grupo;
            this.ipa = ipa;
            this.nombre = nombre;
            this.archivo = archivo;
            this.ejemplos = ejemplos;
            this.parPalabra = parPalabra;
            this.parOtra = parOtra;
            this.parIpa = parIpa;
            this.tipEn = tipEn;
            this.tipEs = tipEs;
        }

        /** URL de la grabación del sonido aislado (null si no hay; entonces suena el ejemplo). */
        String url() {
            return archivo == null ? null
                    : "https://commons.wikimedia.org/wiki/Special:FilePath/" + archivo.replace(' ', '_');
        }
    }

    private static Sonido s(int g, String ipa, String nombre, String archivo, String ej,
                            String par, String tipEn, String tipEs) {
        String[] p = par == null ? new String[]{null, null, null} : par.split("\\|");
        return new Sonido(g, ipa, nombre, archivo, ej.split(" "), p[0], p[1], p[2], tipEn, tipEs);
    }

    static final List<Sonido> TODOS = new ArrayList<>();

    static {
        // Vocales cortas
        TODOS.add(s(0, "ɪ", "short i", "Near-close near-front unrounded vowel.ogg", "sh[i]p [i]t s[i]t",
                "ship|sheep|iː", "Tongue high and front, relaxed; short. Lips not spread.",
                "Lengua alta y adelante, relajada; corta. Entre la i y la e del español."));
        TODOS.add(s(0, "ɛ", "short e", "Open-mid front unrounded vowel.ogg", "b[e]d r[e]d t[e]n",
                "bed|bad|æ", "Tongue mid and front; mouth a little open.",
                "Como la e española, un poco más abierta."));
        TODOS.add(s(0, "æ", "ash", "Near-open front unrounded vowel.ogg", "c[a]t b[a]d m[a]n",
                "cat|cut|ʌ", "Jaw low, tongue front and flat; between a and e.",
                "Mandíbula baja, lengua adelante y plana; entre la a y la e."));
        TODOS.add(s(0, "ʌ", "strut", "Open-mid back unrounded vowel.ogg", "c[u]p b[u]t l[o]ve",
                "nut|not|ɑ", "Short, relaxed, mouth half open; lips neutral.",
                "Corta y relajada, boca medio abierta; como una a breve y apagada."));
        TODOS.add(s(0, "ʊ", "short u", "Near-close near-back rounded vowel.ogg", "b[oo]k p[u]t g[oo]d",
                "full|fool|uː", "Tongue high and back, relaxed; lips slightly rounded; short.",
                "Lengua alta y atrás, relajada; labios apenas redondos; corta, entre u y o."));
        TODOS.add(s(0, "ə", "schwa", "Mid-central vowel.ogg", "[a]bout sof[a] th[e]",
                null, "The most common sound: very short and weak, in unstressed syllables.",
                "El sonido más frecuente: muy corto y débil, en sílabas sin acento."));
        // Vocales largas
        TODOS.add(s(1, "iː", "long ee", "Close front unrounded vowel.ogg", "sh[ee]p s[ee] [ea]t",
                "sheep|ship|ɪ", "Tongue high and front, tense; lips spread; long.",
                "Lengua alta y adelante, tensa; labios estirados; larga, como una i sostenida."));
        TODOS.add(s(1, "ɑ", "father a", "Open back unrounded vowel.ogg", "f[a]ther h[o]t c[a]r",
                "not|nut|ʌ", "Mouth wide open, tongue low and back.",
                "Boca muy abierta, lengua baja y atrás; una a profunda."));
        TODOS.add(s(1, "ɔ", "thought", "Open-mid back rounded vowel.ogg", "l[aw] s[aw] c[au]ght",
                "caught|coat|oʊ", "Lips rounded, tongue back; between o and a.",
                "Labios redondos, lengua atrás; entre la o y la a."));
        TODOS.add(s(1, "uː", "long oo", "Close back rounded vowel.ogg", "f[oo]d bl[ue] t[oo]",
                "fool|full|ʊ", "Lips tightly rounded, tongue high and back; long.",
                "Labios muy redondos, lengua alta y atrás; larga, como una u sostenida."));
        TODOS.add(s(1, "ɝ", "stressed er", null, "b[ir]d w[or]d h[er]",
                "bird|bud|ʌ", "R-colored vowel: tongue curled or bunched, lips a little rounded.",
                "Vocal con r: la lengua se recoge hacia atrás sin tocar el paladar."));
        TODOS.add(s(1, "ɚ", "unstressed er", null, "teach[er] wat[er] doct[or]",
                null, "Weak er at the end of words; like schwa with r color.",
                "Er débil al final de palabra; una schwa con color de r."));
        // Diptongos (sin grabación aislada: suena el ejemplo)
        TODOS.add(s(2, "eɪ", "day", null, "d[ay] s[ay] n[a]me",
                "late|let|ɛ", "Starts at e and glides to i.", "Empieza en e y se desliza hacia i: ei."));
        TODOS.add(s(2, "aɪ", "my", null, "m[y] t[i]me l[igh]t",
                "light|late|eɪ", "Starts at a and glides to i.", "Empieza en a y se desliza hacia i: ai."));
        TODOS.add(s(2, "ɔɪ", "boy", null, "b[oy] t[oy] c[oi]n",
                "toy|tie|aɪ", "Starts at rounded o and glides to i.", "Empieza en o redonda y va hacia i: oi."));
        TODOS.add(s(2, "aʊ", "now", null, "n[ow] h[ou]se [ou]t",
                "now|no|oʊ", "Starts at a and glides to u.", "Empieza en a y se desliza hacia u: au."));
        TODOS.add(s(2, "oʊ", "go", null, "g[o] h[o]me n[o]",
                "coat|caught|ɔ", "Starts at o and glides to u; lips round more.",
                "Empieza en o y se desliza hacia u; los labios se redondean más: ou."));
        // Consonantes
        TODOS.add(s(3, "p", "p", "Voiceless bilabial plosive.ogg", "[p]en ha[pp]y sto[p]",
                "pig|big|b", "Lips closed, then release with a puff of air.",
                "Labios cerrados y se sueltan con un soplo de aire (más fuerte que en español)."));
        TODOS.add(s(3, "b", "b", "Voiced bilabial plosive.ogg", "[b]ad [b]a[b]y jo[b]",
                "bat|pat|p", "Like p, but with voice.", "Como p, pero con voz; labios bien cerrados."));
        TODOS.add(s(3, "t", "t", "Voiceless alveolar plosive.ogg", "[t]ea [t]en ca[t]",
                "tie|die|d", "Tongue tip on the ridge behind the teeth; puff of air.",
                "Punta de la lengua en el borde detrás de los dientes (no en los dientes); con soplo."));
        TODOS.add(s(3, "d", "d", "Voiced alveolar plosive.ogg", "[d]o la[dd]er be[d]",
                "do|two|t", "Like t, but with voice.", "Como t, pero con voz; lengua detrás de los dientes."));
        TODOS.add(s(3, "k", "k", "Voiceless velar plosive.ogg", "[c]at [k]ey ba[ck]",
                "coat|goat|g", "Back of tongue against the soft palate; puff of air.",
                "Parte de atrás de la lengua contra el paladar blando; con soplo."));
        TODOS.add(s(3, "g", "g", "Voiced velar plosive.ogg", "[g]o ba[g] bi[g]",
                "goat|coat|k", "Like k, but with voice.", "Como k, pero con voz (g de gato)."));
        TODOS.add(s(3, "f", "f", "Voiceless labiodental fricative.ogg", "[f]ish co[ff]ee lau[gh]",
                "fast|vast|v", "Top teeth on lower lip; blow air.", "Dientes de arriba sobre el labio inferior; soplar."));
        TODOS.add(s(3, "v", "v", "Voiced labiodental fricative.ogg", "[v]ery lo[v]e ha[v]e",
                "vast|fast|f", "Like f, but with voice; teeth on lip.",
                "Como f, pero con voz; dientes sobre el labio (no es b)."));
        TODOS.add(s(3, "θ", "voiceless th", "Voiceless dental fricative.ogg", "[th]ink [th]ree ba[th]",
                "think|sink|s", "Tongue tip between the teeth; blow air, no voice.",
                "Punta de la lengua entre los dientes; soplar sin voz (como la z de España)."));
        TODOS.add(s(3, "ð", "voiced th", "Voiced dental fricative.ogg", "[th]is mo[th]er [th]e",
                "then|den|d", "Tongue between the teeth, with voice.",
                "Lengua entre los dientes, con voz (como la d suave de 'nada')."));
        TODOS.add(s(3, "s", "s", "Voiceless alveolar sibilant.ogg", "[s]ee [c]ity bu[s]",
                "sue|zoo|z", "Hissing sound, no voice.", "Siseo sin voz."));
        TODOS.add(s(3, "z", "z", "Voiced alveolar sibilant.ogg", "[z]oo ro[s]e i[s]",
                "zoo|sue|s", "Like s, with voice: buzzing.", "Como s, con voz: un zumbido de abeja."));
        TODOS.add(s(3, "ʃ", "sh", "Voiceless palato-alveolar sibilant.ogg", "[sh]e wi[sh] na[t]ion",
                "she|see|s", "Lips rounded forward; tongue further back than s.",
                "Labios hacia adelante; lengua más atrás que en s: el sonido de pedir silencio."));
        TODOS.add(s(3, "ʒ", "zh", "Voiced palato-alveolar sibilant.ogg", "vi[s]ion mea[s]ure bei[g]e",
                null, "Like sh, with voice.", "Como sh, con voz (la ll/y rioplatense)."));
        TODOS.add(s(3, "h", "h", "Voiceless glottal fricative.ogg", "[h]at [h]ello [wh]o",
                null, "Just a soft breath out.", "Solo un soplo suave, como si empañaras un vidrio (no es la j)."));
        TODOS.add(s(3, "tʃ", "ch", "Voiceless palato-alveolar affricate.ogg", "[ch]air wa[tch] mu[ch]",
                "chip|ship|ʃ", "t + sh together.", "t + sh juntas (ch española, más fuerte)."));
        TODOS.add(s(3, "dʒ", "j", "Voiced palato-alveolar affricate.ogg", "[j]ob a[g]e [j]u[dg]e",
                "gin|chin|tʃ", "d + zh together, with voice.", "d + zh juntas, con voz (la y fuerte de 'yo')."));
        TODOS.add(s(3, "m", "m", "Bilabial nasal.ogg", "[m]an su[mm]er ho[m]e",
                null, "Lips closed, sound through the nose.", "Labios cerrados, el sonido sale por la nariz."));
        TODOS.add(s(3, "n", "n", "Alveolar nasal.ogg", "[n]o su[n] fu[nn]y",
                "sin|sing|ŋ", "Tongue tip behind the teeth, through the nose.",
                "Punta de la lengua detrás de los dientes, por la nariz."));
        TODOS.add(s(3, "ŋ", "ng", "Velar nasal.ogg", "lo[ng] si[ng] thinki[ng]",
                "sing|sin|n", "Back of tongue up, through the nose; no g at the end.",
                "Parte de atrás de la lengua arriba, por la nariz; sin pronunciar la g final."));
        TODOS.add(s(3, "l", "l", "Alveolar lateral approximant.ogg", "[l]ight ye[ll]ow ba[ll]",
                "light|right|ɹ", "Tongue tip on the ridge; air around the sides.",
                "Punta de la lengua en el borde detrás de los dientes; al final de palabra, más oscura."));
        TODOS.add(s(3, "ɹ", "r", "Alveolar approximant.ogg", "[r]ed ve[r]y ca[r]",
                "right|light|l", "Tongue curled back, not touching; lips a little rounded. Never rolled.",
                "Lengua recogida hacia atrás sin tocar nada; labios un poco redondos. Nunca vibra."));
        TODOS.add(s(3, "j", "y", "Palatal approximant.ogg", "[y]es [y]ou [y]ellow",
                "yam|jam|dʒ", "Like a quick ee before the vowel.", "Como una i rápida antes de la vocal (no es la j)."));
        TODOS.add(s(3, "w", "w", "Voiced labio-velar approximant.ogg", "[w]e [w]ater a[w]ay",
                "west|vest|v", "Lips round, like a quick oo before the vowel.",
                "Labios redondos, como una u rápida antes de la vocal."));
        // Combinaciones (dos sonidos de la tabla juntos) y variantes de la t. No son sonidos básicos
        // nuevos: desglosar() sigue separando las combinaciones y leyendo ɾ y ʔ como t.
        TODOS.add(s(4, "ɑɹ", "ar (ɑ + ɹ)", null, "c[ar] st[ar]t f[ar]",
                "far|four|ɔɹ", "Two sounds joined: open ɑ, then the tongue pulls back for ɹ.",
                "Dos sonidos unidos, ɑ + ɹ: boca muy abierta y luego la lengua se recoge hacia atrás sin tocar el paladar. Otras fuentes lo escriben ɑr."));
        TODOS.add(s(4, "ɛɹ", "air (ɛ + ɹ)", null, "h[air] c[are] th[ere]",
                "hair|her|ɝ", "Two sounds joined: ɛ, then the tongue pulls back for ɹ.",
                "Dos sonidos unidos, ɛ + ɹ: una e abierta y luego la lengua se recoge hacia atrás sin tocar el paladar. Otras fuentes lo escriben ɛr."));
        TODOS.add(s(4, "ɪɹ", "ear (ɪ + ɹ)", null, "h[ere] n[ear] [ear]",
                "here|hair|ɛɹ", "Two sounds joined: ɪ, then the tongue pulls back for ɹ.",
                "Dos sonidos unidos, ɪ + ɹ: una i relajada y luego la lengua se recoge hacia atrás sin tocar el paladar. Otras fuentes lo escriben ɪr."));
        TODOS.add(s(4, "ɔɹ", "or (ɔ + ɹ)", null, "m[ore] d[oor] f[our]",
                "four|far|ɑɹ", "Two sounds joined: rounded ɔ, then the tongue pulls back for ɹ.",
                "Dos sonidos unidos, ɔ + ɹ: labios redondos y luego la lengua se recoge hacia atrás sin tocar el paladar. Otras fuentes lo escriben ɔr."));
        TODOS.add(s(4, "juː", "you (j + uː)", null, "[you] f[ew] m[u]sic",
                null, "Two sounds joined: a quick j glides into uː.",
                "Dos sonidos unidos, j + uː: una i muy rápida que pasa a una u sostenida con labios redondos. Otras fuentes lo escriben ju."));
        TODOS.add(s(4, "ɾ", "tap t", "Alveolar tap.ogg", "wa[t]er ci[t]y be[tt]er",
                null, "American t or d between vowels: the tongue tip taps the ridge once, very fast, with voice.",
                "Variante americana de la t (y la d) entre vocales: la punta de la lengua da un solo golpe rápido en el borde detrás de los dientes, con voz. Es la r suave de 'pero'."));
        TODOS.add(s(4, "ʔ", "glottal stop", "Glottal stop.ogg", "bu[tt]on moun[t]ain wri[tt]en",
                null, "The air stops in the throat for an instant, as in uh-oh. Often replaces t before n.",
                "Variante de la t, sobre todo antes de n: las cuerdas vocales se cierran un instante y cortan el aire en la garganta, como en el corte de 'uh-oh'. No es un signo de pregunta."));
    }

    /** Cómo escriben el mismo signo otras fuentes y apps (el IPA es uno; cambia el detalle). */
    static String enOtrasFuentes(String ipa) {
        return enOtrasFuentes(ipa, false);
    }

    static String enOtrasFuentes(String ipa, boolean ingles) {
        switch (ipa) {
            case "iː": return "i";
            case "uː": return "u";
            case "ɹ": return "r";
            case "ɝ": return ingles ? "ɜr, ɜːr; some apps also use ɚ here (stir)"
                    : "ɜr, ɜːr; algunas apps usan ɚ también aquí (stir)";
            case "ɚ": return "ər";
            default: return null;
        }
    }

    /** Número de orden del signo en la tabla (1, 2, 3…). */
    static int orden(Sonido s) {
        return TODOS.indexOf(s) + 1;
    }

    // ---------- Guía por signo (assets/sonidos_guia.txt) ----------

    private static Map<String, String[]> guia;

    /** {oyes, nota, error, hear, notice, mistake} del signo, o null. "—" = no aplica. */
    static synchronized String[] guia(Context c, String ipa) {
        if (guia == null) {
            guia = new java.util.HashMap<>();
            try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(
                    c.getAssets().open("sonidos_guia.txt"), java.nio.charset.StandardCharsets.UTF_8))) {
                String linea, signo = null;
                String[] g = null;
                while ((linea = r.readLine()) != null) {
                    if (linea.startsWith("SIGNO: ")) {
                        signo = linea.substring(7).trim();
                        g = new String[6];
                        guia.put(signo, g);
                    } else if (g != null && linea.startsWith("OYES: ")) {
                        g[0] = linea.substring(6).trim();
                    } else if (g != null && linea.startsWith("NOTA: ")) {
                        g[1] = linea.substring(6).trim();
                    } else if (g != null && linea.startsWith("ERROR: ")) {
                        g[2] = linea.substring(7).trim();
                    } else if (g != null && linea.startsWith("HEAR: ")) {
                        g[3] = linea.substring(6).trim();
                    } else if (g != null && linea.startsWith("NOTICE: ")) {
                        g[4] = linea.substring(8).trim();
                    } else if (g != null && linea.startsWith("MISTAKE: ")) {
                        g[5] = linea.substring(9).trim();
                    }
                }
            } catch (Exception ignored) { }
        }
        return guia.get(ipa);
    }

    static Sonido buscar(String ipa) {
        for (Sonido x : TODOS) if (x.ipa.equals(ipa)) return x;
        return null;
    }

    /** "sh[i]p" → texto sin corchetes. */
    static String sinMarcas(String ej) {
        return ej.replace("[", "").replace("]", "");
    }

    // ---------- Desglose de una transcripción IPA (diccionario) ----------

    /** Equivalencias de símbolos del diccionario (US y UK) hacia los de esta tabla. */
    private static final Map<String, String> ALIAS = new LinkedHashMap<>();

    static {
        // primero las secuencias largas
        String[][] a = {
                {"ɜːɹ", "ɝ"}, {"ɜɹ", "ɝ"}, {"ɜːr", "ɝ"}, {"ɝː", "ɝ"}, {"ɜː", "ɝ"}, {"ɜ", "ɝ"},
                {"əɹ", "ɚ"}, {"ər", "ɚ"}, {"əʊ", "oʊ"},
                {"tʃ", "tʃ"}, {"t͡ʃ", "tʃ"}, {"dʒ", "dʒ"}, {"d͡ʒ", "dʒ"},
                {"eɪ", "eɪ"}, {"aɪ", "aɪ"}, {"ɔɪ", "ɔɪ"}, {"aʊ", "aʊ"}, {"oʊ", "oʊ"},
                {"iː", "iː"}, {"uː", "uː"}, {"ɑː", "ɑ"}, {"ɔː", "ɔ"},
                {"i", "iː"}, {"u", "uː"}, {"ɒ", "ɑ"}, {"ɑ", "ɑ"}, {"ɔ", "ɔ"}, {"o", "oʊ"},
                {"e", "ɛ"}, {"ɛ", "ɛ"}, {"æ", "æ"}, {"a", "æ"}, {"ɐ", "ʌ"}, {"ʌ", "ʌ"}, {"ɪ", "ɪ"}, {"ᵻ", "ɪ"}, {"ɨ", "ɪ"},
                {"ʊ", "ʊ"}, {"ɵ", "ʊ"}, {"ə", "ə"}, {"ɚ", "ɚ"}, {"ɝ", "ɝ"},
                {"ɡ", "g"}, {"g", "g"}, {"r", "ɹ"}, {"ɹ", "ɹ"}, {"ɾ", "t"}, {"ʔ", "t"}, {"ɫ", "l"}, {"ʍ", "w"},
                {"p", "p"}, {"b", "b"}, {"t", "t"}, {"d", "d"}, {"k", "k"}, {"f", "f"}, {"v", "v"},
                {"θ", "θ"}, {"ð", "ð"}, {"s", "s"}, {"z", "z"}, {"ʃ", "ʃ"}, {"ʒ", "ʒ"}, {"h", "h"},
                {"m", "m"}, {"n", "n"}, {"ŋ", "ŋ"}, {"l", "l"}, {"j", "j"}, {"w", "w"}};
        for (String[] x : a) ALIAS.put(x[0], x[1]);
    }

    /** "/ˈlɑŋ/" → [l, ɑ, ŋ] (sin acentos ni signos); lo que no reconoce lo salta. */
    static List<String> desglosar(String ipa) {
        String t = ipa.replaceAll("[/\\[\\]ˈˌ.‿()͡ ̩ ̯]", "");
        List<String> r = new ArrayList<>();
        int i = 0;
        while (i < t.length()) {
            String hallado = null, a = null;
            for (Map.Entry<String, String> e : ALIAS.entrySet()) {
                if (t.startsWith(e.getKey(), i) && (a == null || e.getKey().length() > a.length())) {
                    a = e.getKey();
                    hallado = e.getValue();
                }
            }
            if (hallado == null) {
                i++;
                continue;
            }
            r.add(hallado);
            i += a.length();
        }
        return r;
    }

    // ---------- Enlaces en el panel del diccionario ----------

    /**
     * Toque corto sobre un enlace del texto → lo abre. No cambia el modo del TextView, así que
     * un texto seleccionable sigue siéndolo (LinkMovementMethod quitaría la selección).
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    static void activarEnlaces(android.widget.TextView tv) {
        final float[] ini = new float[3];
        tv.setOnTouchListener((v, e) -> {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                ini[0] = e.getX();
                ini[1] = e.getY();
                ini[2] = e.getEventTime();
                return false;
            }
            if (e.getAction() != android.view.MotionEvent.ACTION_UP) return false;
            float mov = Math.abs(e.getX() - ini[0]) + Math.abs(e.getY() - ini[1]);
            if (mov > 24 || e.getEventTime() - ini[2] > 350) return false; // arrastre o pulsación larga
            CharSequence t = tv.getText();
            if (!(t instanceof Spanned)) return false;
            int off = tv.getOffsetForPosition(e.getX(), e.getY());
            ClickableSpan[] l = ((Spanned) t).getSpans(off, off, ClickableSpan.class);
            if (l.length == 0) return false;
            l[0].onClick(tv);
            return true;
        });
    }

    private static final Pattern IPA = Pattern.compile("/[^/\\s][^/\\n]*?/");

    /** Cada /signo/ del texto, más grande y en su color. */
    static CharSequence signos(Context ctx, CharSequence texto) {
        if (texto == null) return null;
        SpannableStringBuilder sb = new SpannableStringBuilder(texto);
        Matcher m = IPA.matcher(sb.toString());
        while (m.find()) {
            sb.setSpan(new android.text.style.RelativeSizeSpan(1.25f), m.start(), m.end(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.ForegroundColorSpan(ctx.getColor(R.color.signo_fonetico)),
                    m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    /** Convierte cada /ipa/ del texto en un enlace que abre Sonidos con esa pronunciación. */
    static CharSequence enlazar(Context ctx, CharSequence texto) {
        if (texto == null) return null;
        SpannableStringBuilder sb = new SpannableStringBuilder(signos(ctx, texto));
        Matcher m = IPA.matcher(sb.toString());
        while (m.find()) {
            final String ipa = m.group();
            if (desglosar(ipa).isEmpty()) continue;
            sb.setSpan(new ClickableSpan() {
                @Override
                public void onClick(View v) {
                    ctx.startActivity(new Intent(ctx, SonidosActivity.class)
                            .putExtra(SonidosActivity.EXTRA_IPA, ipa));
                }

                @Override
                public void updateDrawState(TextPaint ds) {
                    ds.setUnderlineText(true); // conserva el color del texto
                }
            }, m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }
}
