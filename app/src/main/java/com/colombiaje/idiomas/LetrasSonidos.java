package com.colombiaje.idiomas;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Explica por qué una palabra no tiene tantos sonidos como letras: qué letras son mudas y cuáles
 * juntas forman un solo sonido. Empareja la palabra completa con SUS sonidos (los que dio Azure);
 * si algo no encaja, o hay dos lecturas igual de buenas, devuelve null y se usa la nota general.
 * Sin Android, para poder comprobarla con todo el diccionario.
 */
final class LetrasSonidos {

    private LetrasSonidos() { }

    private static final int NO = 1000;
    /** Grupo de letras → sonidos posibles (varios sonidos seguidos, unidos con +). */
    private static final Map<String, List<String>> G = new HashMap<>();

    private static void g(String letras, String sonidos) {
        for (String l : letras.split(" ")) {
            List<String> r = G.get(l);
            if (r == null) G.put(l, r = new ArrayList<>());
            r.addAll(Arrays.asList(sonidos.split(" ")));
        }
    }

    static {
        g("b bb", "b");
        g("c", "k s ʃ tʃ");
        g("cc ck cq", "k");
        g("ch", "tʃ k ʃ");
        g("tch", "tʃ");
        g("d", "d dʒ t");
        g("dd", "d");
        g("dg dj", "dʒ");
        g("f", "f v");
        g("ff", "f");
        g("g", "g dʒ ʒ");
        g("gg", "g dʒ");
        g("gh", "g f");
        g("gu", "g");
        g("h", "h");
        g("j", "dʒ ʒ j");
        g("k kk", "k");
        g("l ll", "l");
        g("m mm", "m");
        g("n nn", "n");
        g("ng", "ŋ");
        g("p pp", "p");
        g("ph", "f");
        g("q", "k");
        g("qu", "k+w k");
        g("r rr rh", "ɹ");
        g("s ss", "s z ʃ ʒ");
        g("sc", "s ʃ");
        g("sh", "ʃ");
        g("sch", "ʃ");
        g("ssi si", "ʃ ʒ");
        g("ci ce", "ʃ");
        g("ti", "ʃ tʃ ʒ");
        g("te", "tʃ");
        g("ge gi", "dʒ");
        g("t", "t tʃ ʃ");
        g("tt", "t");
        g("th", "θ ð t");
        g("v vv", "v");
        g("w", "w");
        g("wh", "w h");
        g("x", "k+s g+z k+ʃ g+ʒ z");
        g("xi", "k+ʃ");
        g("z", "z s ʒ");
        g("zz", "z t+s");
        // Vocales con r que son un solo sonido
        g("er ir ur or ar yr ear our err irr urr orr arr eur oar ure", "ɝ ɚ");
        g("re", "ɚ");
        // u con /j/ delante
        g("u ew eu ue ui iew eau", "j+uː j+ʊ j+ə");
        g("ure", "j+ɚ j+ɝ");
        g("ur", "j+ɚ j+ɝ");
        g("i y", "j");
        g("u", "w");
        g("le", "ə+l");
        g("a", "æ eɪ ɑ ɔ ə ɛ ɪ ʌ");
        g("e", "ɛ iː ɪ ə eɪ ɑ");
        g("i", "ɪ aɪ iː ə");
        g("o", "ɑ oʊ ʌ ɔ uː ʊ ə ɪ");
        g("u", "ʌ uː ʊ ə ɪ ɛ");
        g("y", "iː aɪ ɪ ə");
        g("ai", "eɪ ɛ ə ɪ æ aɪ");
        g("ay", "eɪ ɛ iː aɪ");
        g("au", "ɔ ɑ æ oʊ aʊ");
        g("aw", "ɔ ɑ");
        g("ea", "iː ɛ eɪ ɪ ɑ");
        g("ee", "iː ɪ");
        g("ei", "iː eɪ aɪ ɛ ə ɪ");
        g("ey", "iː eɪ aɪ");
        g("eo", "iː ɛ ə");
        g("eu ew", "uː ʊ oʊ");
        g("eau", "oʊ");
        g("ie", "iː aɪ ɛ ɪ");
        g("ye", "aɪ");
        g("eye", "aɪ");
        g("oa", "oʊ ɔ");
        g("oe", "oʊ uː iː ʌ");
        g("oi oy", "ɔɪ ə");
        g("oo", "uː ʊ ʌ ɔ oʊ");
        g("ou", "aʊ ʌ uː ʊ oʊ ə ɔ");
        g("ow", "aʊ oʊ ɑ");
        g("ue", "uː");
        g("ui", "uː ɪ aɪ");
        g("uy", "aɪ");
        g("igh", "aɪ");
        g("eigh", "eɪ aɪ");
        g("aigh", "eɪ");
        g("augh", "ɔ ɑ");
        g("ough", "ɔ ɑ oʊ uː aʊ");
    }

    private static final class Trozo {
        final String letras, sonido; // sonido "" = muda

        Trozo(String l, String s) {
            letras = l;
            sonido = s;
        }
    }

    /** Las mejores lecturas desde (i, j): costo y, como mucho, unas pocas alternativas. */
    private static final class Mejor {
        int costo = NO;
        final List<List<Trozo>> l = new ArrayList<>();
    }

    /** "la «w» es muda; «ng» juntas forman un solo sonido, /ŋ/", "" si no hay nada que explicar, null si no es seguro. */
    static String explicar(String palabra, List<String> signos) {
        String w = palabra.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}]", "");
        if (w.isEmpty() || !w.matches("[a-z]+") || signos.isEmpty()) return null;
        List<String> s = new ArrayList<>();
        for (String x : signos) {
            if (x.equals("juː")) s.addAll(Arrays.asList("j", "uː"));
            else if (x.length() == 2 && x.endsWith("ɹ")) s.addAll(Arrays.asList(x.substring(0, 1), "ɹ"));
            else if (x.equals("ɾ") || x.equals("ʔ")) s.add("t");
            else s.add(x);
        }
        Mejor m = buscar(w, 0, s, 0, new HashMap<>());
        if (m.costo >= NO) return null;
        Set<String> textos = new LinkedHashSet<>();
        for (List<Trozo> t : m.l) textos.add(redactar(w, t));
        return textos.size() == 1 ? textos.iterator().next() : null;
    }

    private static Mejor buscar(String w, int i, List<String> s, int j, Map<Integer, Mejor> memoria) {
        Mejor r = memoria.get(i * 100 + j);
        if (r != null) return r;
        r = new Mejor();
        memoria.put(i * 100 + j, r);
        if (i == w.length()) {
            if (j == s.size()) {
                r.costo = 0;
                r.l.add(new ArrayList<>());
            }
            return r;
        }
        int muda = costoMuda(w, i);
        if (muda < NO) sumar(r, muda, new Trozo(w.substring(i, i + 1), ""), buscar(w, i + 1, s, j, memoria));
        if (w.startsWith("gh", i) && i > 0) { // straight, caught…: por si el grupo entero no está en la tabla
            sumar(r, 3, new Trozo("gh", ""), buscar(w, i + 2, s, j, memoria));
        }
        for (int n = 1; n <= 4 && i + n <= w.length(); n++) {
            String l = w.substring(i, i + n);
            List<String> ops = G.get(l);
            if (ops == null) continue;
            for (String op : new LinkedHashSet<>(ops)) {
                String[] p = op.split("\\+");
                if (j + p.length > s.size() || !Arrays.asList(p).equals(s.subList(j, j + p.length))) continue;
                int c = costo(w, i, l, op);
                if (c < NO) sumar(r, c, new Trozo(l, op), buscar(w, i + n, s, j + p.length, memoria));
            }
        }
        // n antes de k, g, x, c, q: /ŋ/ (think, finger)
        if (w.charAt(i) == 'n' && i + 1 < w.length() && "kgxcq".indexOf(w.charAt(i + 1)) >= 0
                && j < s.size() && s.get(j).equals("ŋ")) {
            sumar(r, 0, new Trozo("n", "ŋ"), buscar(w, i + 1, s, j + 1, memoria));
        }
        // r como sílaba propia (fire, hour)
        if (w.charAt(i) == 'r' && j < s.size() && s.get(j).equals("ɚ")) {
            sumar(r, 1, new Trozo("r", "ɚ"), buscar(w, i + 1, s, j + 1, memoria));
        }
        // one, once, someone
        if (w.startsWith("on", i) && j + 1 < s.size() && s.get(j).equals("w") && s.get(j + 1).equals("ʌ")) {
            sumar(r, 1, new Trozo("o", "w+ʌ"), buscar(w, i + 1, s, j + 2, memoria));
        }
        return r;
    }

    private static void sumar(Mejor r, int c, Trozo t, Mejor resto) {
        if (resto.costo >= NO) return;
        int total = c + resto.costo;
        if (total > r.costo) return;
        if (total < r.costo) {
            r.costo = total;
            r.l.clear();
        }
        for (List<Trozo> x : resto.l) {
            if (r.l.size() >= 6) return;
            List<Trozo> y = new ArrayList<>();
            y.add(t);
            y.addAll(x);
            r.l.add(y);
        }
    }

    private static boolean vocal(String w, int i) {
        return i >= 0 && i < w.length() && "aeiouy".indexOf(w.charAt(i)) >= 0;
    }

    private static int costo(String w, int i, String l, String op) {
        int fin = i + l.length();
        switch (l) {
            case "gu":
                return vocal(w, fin) ? 0 : NO; // guess, guard
            case "ti": case "ci": case "si": case "ssi": case "ce": case "te": case "ge": case "gi": case "xi":
                return vocal(w, fin) ? 0 : NO; // nation, ocean, righteous, region
            case "le":
                return fin == w.length() && !vocal(w, i - 1) ? 0 : NO; // table
            case "re":
                return fin == w.length() && !vocal(w, i - 1) ? 0 : NO; // centre
            case "ng":
                return 0;
            case "d":
                return op.equals("t") && !(fin == w.length() && i > 0 && w.charAt(i - 1) == 'e') ? NO : 0; // walked
            case "f":
                return op.equals("v") && !w.equals("of") ? NO : 0;
            case "u":
                return op.equals("w") && !(i > 0 && "gsq".indexOf(w.charAt(i - 1)) >= 0) ? NO : 0; // language
            case "i":
                return op.equals("j") && !vocal(w, fin) ? NO : 0; // onion
            case "qu":
                return 0;
            default:
                return 0;
        }
    }

    /** Lo que cuesta dar por muda la letra i; NO si en ese lugar no se conoce como muda. */
    private static int costoMuda(String w, int i) {
        char c = w.charAt(i);
        int n = w.length();
        String sig = w.substring(i + 1), ant = w.substring(0, i);
        switch (c) {
            case 'e':
                if (i == 0) return NO;
                if (i == n - 1) return n > 2 ? 1 : NO;      // time
                return 2;                                      // walked, homework, every
            case 'w':
                if (i == 0 && sig.startsWith("r")) return 1;   // wrong
                return ant.endsWith("s") && sig.matches("(er|ord).*") || w.startsWith("two") && i == 1 ? 1 : NO;
            case 'k':
                return sig.startsWith("n") && (i == 0 || !ant.endsWith("c")) ? 1 : NO; // knife
            case 'g':
                return sig.startsWith("n") ? 1 : NO;           // sign, gnat
            case 'b':
                return ant.endsWith("m") || sig.startsWith("t") ? 1 : NO; // climb, debt
            case 'p':
                return i == 0 && sig.matches("[snt].*") || sig.startsWith("b") || w.contains("eipt") && ant.endsWith("ei") ? 1 : NO;
            case 'l':
                return ant.matches(".*[ao]") && sig.matches("[kfmv].*") || ant.endsWith("ou") && sig.startsWith("d") ? 1 : NO;
            case 't':
                return ant.matches(".*[sf]") && sig.matches("(en|le|el|m).*") || ant.endsWith("r") && sig.startsWith("g") ? 1 : NO;
            case 'n':
                return ant.endsWith("m") && (i == n - 1 || sig.matches("(s|ed|ing)")) ? 1 : NO; // autumn
            case 's':
                return ant.matches("a?i") && sig.startsWith("l") ? 1 : NO; // island, aisle
            case 'd':
                return ant.endsWith("n") && sig.matches("[sfkmn].*") || w.startsWith("wedn") && i == 2 ? 2 : NO;
            case 'h':
                if (i == 0) return sig.matches("(o|e).*") ? 1 : NO; // hour, honest, heir
                return ant.endsWith("x") || ant.equals("g") ? 1 : 3; // exhibit, ghost, John
            default:
                return NO;
        }
    }

    private static String redactar(String w, List<Trozo> l) {
        Set<String> r = new LinkedHashSet<>();
        int pos = 0;
        for (Trozo t : l) {
            String a = "«\u2060" + t.letras + "\u2060»", s = t.sonido.replace("+", "");
            int sonidos = t.sonido.isEmpty() ? 0 : t.sonido.split("\\+").length;
            pos += t.letras.length();
            if (sonidos == 0) {
                r.add(t.letras.length() > 1 ? a + " son mudas"
                        : t.letras.equals("e") && pos == w.length() ? "la " + a + " final es muda" : "la " + a + " es muda");
            } else if (t.letras.length() > 1 && sonidos == 1) {
                r.add(a + " juntas forman un solo sonido, /" + s + "/");
            } else if (sonidos == 2 && t.letras.length() != 2) {
                String[] p = t.sonido.split("\\+");
                r.add(a + (t.letras.length() == 1 ? " son" : " juntas son") + " dos sonidos, /" + p[0] + "/ y /" + p[1] + "/");
            }
        }
        return String.join("; ", r);
    }
}
