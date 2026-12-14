package com.colombiaje.idiomas;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.util.Xml;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDDocumentInformation;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Convierte archivos (TXT, EPUB, PDF con texto, DOCX, HTML) o un texto/enlace
 * compartido en un documento de la biblioteca: título + lista de párrafos.
 * Todo ocurre dentro del equipo, salvo cuando se comparte un enlace web.
 */
public class Importador {

    public static class Resultado {
        public String titulo, autor = "", formato;
        public final List<String> parrafos = new ArrayList<>();
    }

    /** Error con mensaje para mostrar al usuario. */
    public static class ErrorImportacion extends Exception {
        public ErrorImportacion(String m) {
            super(m);
        }
    }

    private static final int MAX_BYTES = 60 * 1024 * 1024;

    // ---------- Entrada desde un archivo ----------

    public static Resultado desdeUri(Context ctx, Uri uri, String mimeDado) throws Exception {
        ContentResolver cr = ctx.getContentResolver();
        String nombre = nombreArchivo(cr, uri);
        String mime = mimeDado != null ? mimeDado : cr.getType(uri);
        String tipo = tipo(nombre, mime);
        byte[] datos;
        try (InputStream in = cr.openInputStream(uri)) {
            if (in == null) throw new ErrorImportacion("No se pudo abrir el archivo.");
            datos = leerTodo(in);
        }
        Resultado r;
        switch (tipo) {
            case "pdf": r = pdf(ctx, datos); break;
            case "epub": r = epub(datos); break;
            case "docx": r = docx(datos); break;
            case "html": r = html(decodificar(datos), null); break;
            case "doc":
                throw new ErrorImportacion("El formato .doc antiguo no se puede leer. "
                        + "Guárdelo como .docx o PDF e inténtelo de nuevo.");
            case "txt": r = txt(decodificar(datos)); break;
            default:
                throw new ErrorImportacion("Formato no reconocido: " + nombre);
        }
        r.formato = tipo.toUpperCase(Locale.ROOT);
        if (r.titulo == null || r.titulo.trim().isEmpty()) r.titulo = sinExtension(nombre);
        validar(r);
        return r;
    }

    // ---------- Entrada desde texto compartido (o un enlace) ----------

    public static Resultado desdeTexto(String texto, String asunto) throws Exception {
        String t = texto.trim();
        if (t.matches("(?s)^https?://\\S+$")) {
            Document d = Jsoup.connect(t)
                    .userAgent("Mozilla/5.0 (Android) Cratilo/0.1")
                    .timeout(20000).get();
            Resultado r = html(null, d);
            r.formato = "WEB";
            validar(r);
            return r;
        }
        Resultado r = txt(t);
        r.formato = "TEXTO";
        if (asunto != null && !asunto.trim().isEmpty()) r.titulo = asunto.trim();
        else r.titulo = recortar(r.parrafos.isEmpty() ? "Texto compartido" : r.parrafos.get(0), 60);
        validar(r);
        return r;
    }

    // ---------- Formatos ----------

    /** TXT: párrafos separados por línea en blanco; une líneas cortadas. Quita encabezados de Gutenberg. */
    static Resultado txt(String s) {
        Resultado r = new Resultado();
        s = s.replace("\r\n", "\n").replace('\r', '\n');
        int ini = s.indexOf("*** START OF");
        if (ini >= 0) {
            int fl = s.indexOf('\n', ini);
            if (fl > 0) s = s.substring(fl + 1);
        }
        int fin = s.indexOf("*** END OF");
        if (fin > 0) s = s.substring(0, fin);

        String[] lineas = s.split("\n", -1);
        int vacias = 0;
        for (String l : lineas) if (l.trim().isEmpty()) vacias++;
        boolean unaPorLinea = vacias < Math.max(2, lineas.length / 100);
        StringBuilder p = new StringBuilder();
        for (String l : lineas) {
            String x = l.trim();
            if (x.isEmpty() || unaPorLinea) {
                if (unaPorLinea && !x.isEmpty()) p.append(x);
                agregar(r.parrafos, p);
                continue;
            }
            unirLinea(p, x);
        }
        agregar(r.parrafos, p);
        return r;
    }

    /** HTML: párrafos, títulos y elementos de lista en orden del documento. */
    static Resultado html(String fuente, Document dado) {
        Document d = dado != null ? dado : Jsoup.parse(fuente);
        Resultado r = new Resultado();
        r.titulo = d.title();
        d.select("script, style, nav, header, footer, aside, noscript, form, figure").remove();
        bloques(d.body() != null ? d.body() : d, r.parrafos);
        recortarGutenberg(r.parrafos);
        return r;
    }

    /** Quita lo anterior a "*** START OF …" y desde "*** END OF …" (cabecera y licencia). */
    static void recortarGutenberg(List<String> ps) {
        int fin = -1;
        for (int i = 0; i < ps.size(); i++) {
            if (ps.get(i).contains("*** END OF")) {
                fin = i;
                break;
            }
        }
        if (fin >= 0) ps.subList(fin, ps.size()).clear();
        int ini = -1;
        for (int i = 0; i < ps.size(); i++) {
            if (ps.get(i).contains("*** START OF")) {
                ini = i;
                break;
            }
        }
        if (ini >= 0) ps.subList(0, ini + 1).clear();
    }

    /** Marca de salto de línea (<br>) que sobrevive a la normalización de espacios de jsoup. */
    private static final String SALTO = "\u2028";

    private static void bloques(Element raiz, List<String> out) {
        // Los <br> separan versos o líneas: cada uno queda como su propio párrafo
        for (Element br : raiz.select("br")) br.replaceWith(new org.jsoup.nodes.TextNode(SALTO));
        raiz.select("#pg-header, #pg-footer, .pg-boilerplate").remove(); // Gutenberg
        Elements els = raiz.select("p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, dd, dt");
        for (Element e : els) {
            // Evita duplicar: si contiene otros bloques, se toman los de adentro
            if (e.select("p, h1, h2, h3, h4, h5, h6, li, blockquote, pre, dd, dt").size() > 1) continue;
            for (String linea : e.text().split(SALTO)) {
                String t = linea.trim();
                if (!t.isEmpty()) out.add(t);
            }
        }
        if (out.isEmpty()) {
            for (String l : raiz.wholeText().split("\n\\s*\n")) {
                String t = l.replace(SALTO, " ").replaceAll("\\s+", " ").trim();
                if (!t.isEmpty()) out.add(t);
            }
        }
    }

    /** EPUB: lee el índice (OPF) y recorre los capítulos en orden. */
    static Resultado epub(byte[] datos) throws Exception {
        Map<String, byte[]> zip = descomprimir(datos);
        byte[] cont = zip.get("META-INF/container.xml");
        if (cont == null) throw new ErrorImportacion("El EPUB está dañado (sin container.xml).");
        String rutaOpf = Jsoup.parse(new String(cont, StandardCharsets.UTF_8), "",
                org.jsoup.parser.Parser.xmlParser()).select("rootfile").attr("full-path");
        byte[] opfBytes = zip.get(rutaOpf);
        if (opfBytes == null) throw new ErrorImportacion("El EPUB está dañado (sin índice).");
        Document opf = Jsoup.parse(new String(opfBytes, StandardCharsets.UTF_8), "",
                org.jsoup.parser.Parser.xmlParser());
        String base = rutaOpf.contains("/") ? rutaOpf.substring(0, rutaOpf.lastIndexOf('/') + 1) : "";

        Resultado r = new Resultado();
        Element t = opf.selectFirst("dc|title, title");
        if (t != null) r.titulo = t.text();
        Element a = opf.selectFirst("dc|creator, creator");
        if (a != null) r.autor = a.text();

        Map<String, String> manifiesto = new HashMap<>();
        for (Element it : opf.select("manifest > item")) manifiesto.put(it.attr("id"), it.attr("href"));
        for (Element ref : opf.select("spine > itemref")) {
            String href = manifiesto.get(ref.attr("idref"));
            if (href == null) continue;
            String ruta = normalizar(base + URLDecoder.decode(href.split("#")[0], "UTF-8"));
            byte[] cap = zip.get(ruta);
            if (cap == null) continue;
            Document d = Jsoup.parse(new String(cap, StandardCharsets.UTF_8));
            d.select("script, style, nav").remove();
            if (d.body() != null) bloques(d.body(), r.parrafos);
        }
        recortarGutenberg(r.parrafos);
        return r;
    }

    /** DOCX: cada <w:p> es un párrafo; el texto está en <w:t>. */
    static Resultado docx(byte[] datos) throws Exception {
        Map<String, byte[]> zip = descomprimir(datos);
        byte[] doc = zip.get("word/document.xml");
        if (doc == null) throw new ErrorImportacion("El DOCX está dañado (sin document.xml).");
        Resultado r = new Resultado();
        byte[] core = zip.get("docProps/core.xml");
        if (core != null) {
            Document c = Jsoup.parse(new String(core, StandardCharsets.UTF_8), "",
                    org.jsoup.parser.Parser.xmlParser());
            Element t = c.selectFirst("dc|title, title");
            if (t != null) r.titulo = t.text();
            Element a = c.selectFirst("dc|creator, creator");
            if (a != null) r.autor = a.text();
        }
        XmlPullParser xp = Xml.newPullParser();
        xp.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false);
        xp.setInput(new ByteArrayInputStream(doc), "UTF-8");
        StringBuilder p = new StringBuilder();
        boolean enTexto = false;
        for (int ev = xp.getEventType(); ev != XmlPullParser.END_DOCUMENT; ev = xp.next()) {
            if (ev == XmlPullParser.START_TAG) {
                String n = xp.getName();
                if ("w:t".equals(n)) enTexto = true;
                else if ("w:tab".equals(n) || "w:br".equals(n)) p.append(' ');
            } else if (ev == XmlPullParser.END_TAG) {
                String n = xp.getName();
                if ("w:t".equals(n)) enTexto = false;
                else if ("w:p".equals(n)) {
                    String t = p.toString().replaceAll("\\s+", " ").trim();
                    if (!t.isEmpty()) r.parrafos.add(t);
                    p.setLength(0);
                }
            } else if (ev == XmlPullParser.TEXT && enTexto) {
                p.append(xp.getText());
            }
        }
        return r;
    }

    /** PDF con texto: extrae por página, quita números de página y encabezados repetidos, une líneas. */
    static Resultado pdf(Context ctx, byte[] datos) throws Exception {
        PDFBoxResourceLoader.init(ctx.getApplicationContext());
        Resultado r = new Resultado();
        List<List<String>> paginas = new ArrayList<>();
        try (PDDocument doc = PDDocument.load(datos)) {
            if (doc.isEncrypted()) throw new ErrorImportacion("El PDF está protegido con clave.");
            PDDocumentInformation info = doc.getDocumentInformation();
            if (info != null) {
                r.titulo = info.getTitle();
                if (info.getAuthor() != null) r.autor = info.getAuthor();
            }
            PDFTextStripper st = new PDFTextStripper();
            st.setSortByPosition(true);
            st.setParagraphEnd("\n\n");
            int n = doc.getNumberOfPages();
            for (int i = 1; i <= n; i++) {
                st.setStartPage(i);
                st.setEndPage(i);
                String t = st.getText(doc).replace("\r\n", "\n").replace('\r', '\n');
                List<String> lineas = new ArrayList<>();
                for (String l : t.split("\n", -1)) lineas.add(l.trim());
                paginas.add(lineas);
            }
        }
        // Encabezados/pies repetidos: primeras/últimas líneas iguales en muchas páginas
        Map<String, Integer> frecuencia = new LinkedHashMap<>();
        for (List<String> pg : paginas) {
            for (String l : bordes(pg)) {
                String k = l.replaceAll("\\d+", "#");
                frecuencia.put(k, frecuencia.getOrDefault(k, 0) + 1);
            }
        }
        int umbral = Math.max(3, paginas.size() / 3);
        Pattern soloNumero = Pattern.compile("^(page\\s*)?[\\divxlcIVXLC]+(\\s*(of|/)\\s*\\d+)?$",
                Pattern.CASE_INSENSITIVE);

        StringBuilder p = new StringBuilder();
        for (List<String> pg : paginas) {
            List<String> b = bordes(pg);
            for (String l : pg) {
                if (l.isEmpty()) {
                    agregar(r.parrafos, p);
                    continue;
                }
                if (soloNumero.matcher(l).matches()) continue;
                if (b.contains(l) && paginas.size() > 3
                        && frecuencia.getOrDefault(l.replaceAll("\\d+", "#"), 0) >= umbral) continue;
                unirLinea(p, l);
            }
        }
        agregar(r.parrafos, p);
        if (r.parrafos.isEmpty()) {
            throw new ErrorImportacion("Este PDF no tiene texto (parece escaneado o de imágenes). "
                    + "La lectura de imágenes (OCR) se agregará más adelante.");
        }
        return r;
    }

    // ---------- Utilidades ----------

    /** Primeras y últimas 2 líneas no vacías de una página. */
    private static List<String> bordes(List<String> pg) {
        List<String> nv = new ArrayList<>();
        for (String l : pg) if (!l.isEmpty()) nv.add(l);
        List<String> b = new ArrayList<>();
        for (int i = 0; i < Math.min(2, nv.size()); i++) b.add(nv.get(i));
        for (int i = Math.max(0, nv.size() - 2); i < nv.size(); i++) b.add(nv.get(i));
        return b;
    }

    /** Une una línea al párrafo; si la anterior terminaba en guion de corte, sin espacio. */
    private static void unirLinea(StringBuilder p, String x) {
        if (p.length() == 0) {
            p.append(x);
            return;
        }
        int u = p.length() - 1;
        if (p.charAt(u) == '-' && u > 0 && Character.isLetter(p.charAt(u - 1))
                && !x.isEmpty() && Character.isLowerCase(x.charAt(0))) {
            p.setLength(u);
            p.append(x);
        } else {
            p.append(' ').append(x);
        }
    }

    private static void agregar(List<String> out, StringBuilder p) {
        String t = p.toString().replaceAll("\\s+", " ").trim();
        if (!t.isEmpty()) out.add(t);
        p.setLength(0);
    }

    private static void validar(Resultado r) throws ErrorImportacion {
        if (r.parrafos.isEmpty()) throw new ErrorImportacion("No se encontró texto para leer.");
        if (r.titulo == null || r.titulo.trim().isEmpty()) r.titulo = "Documento";
        r.titulo = recortar(r.titulo.trim(), 120);
    }

    static String tipo(String nombre, String mime) {
        String n = nombre == null ? "" : nombre.toLowerCase(Locale.ROOT);
        String m = mime == null ? "" : mime.toLowerCase(Locale.ROOT);
        if (n.endsWith(".pdf") || m.equals("application/pdf")) return "pdf";
        if (n.endsWith(".epub") || m.equals("application/epub+zip")) return "epub";
        if (n.endsWith(".docx") || m.contains("wordprocessingml")) return "docx";
        if (n.endsWith(".doc") || m.equals("application/msword")) return "doc";
        if (n.endsWith(".html") || n.endsWith(".htm") || n.endsWith(".xhtml")
                || m.contains("html")) return "html";
        if (n.endsWith(".txt") || n.endsWith(".md") || m.startsWith("text/")) return "txt";
        return "?";
    }

    private static String nombreArchivo(ContentResolver cr, Uri uri) {
        try (Cursor c = cr.query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                String n = c.getString(0);
                if (n != null) return n;
            }
        } catch (Exception ignored) { }
        String s = uri.getLastPathSegment();
        return s == null ? "documento" : s;
    }

    private static String sinExtension(String n) {
        int i = n.lastIndexOf('.');
        return (i > 0 ? n.substring(0, i) : n).replace('_', ' ');
    }

    private static String recortar(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max).trim() + "…";
    }

    /** UTF-8 si es válido; si no, Windows-1252 (común en TXT antiguos). */
    static String decodificar(byte[] b) {
        int ini = (b.length >= 3 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB
                && (b[2] & 0xFF) == 0xBF) ? 3 : 0;
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(b, ini, b.length - ini)).toString();
        } catch (CharacterCodingException e) {
            return new String(b, Charset.forName("windows-1252"));
        }
    }

    private static Map<String, byte[]> descomprimir(byte[] datos) throws Exception {
        Map<String, byte[]> m = new HashMap<>();
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(datos))) {
            ZipEntry e;
            long total = 0;
            while ((e = z.getNextEntry()) != null) {
                if (e.isDirectory()) continue;
                byte[] b = leerTodo(z);
                total += b.length;
                if (total > 4L * MAX_BYTES) throw new ErrorImportacion("El archivo es demasiado grande.");
                m.put(normalizar(e.getName()), b);
            }
        }
        return m;
    }

    /** Resuelve "a/b/../c" → "a/c". */
    private static String normalizar(String ruta) {
        List<String> partes = new ArrayList<>();
        for (String s : ruta.replace('\\', '/').split("/")) {
            if (s.isEmpty() || s.equals(".")) continue;
            if (s.equals("..")) {
                if (!partes.isEmpty()) partes.remove(partes.size() - 1);
            } else partes.add(s);
        }
        return String.join("/", partes);
    }

    private static byte[] leerTodo(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        long total = 0;
        while ((n = in.read(buf)) != -1) {
            total += n;
            if (total > MAX_BYTES) throw new ErrorImportacion("El archivo es demasiado grande (más de 60 MB).");
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
