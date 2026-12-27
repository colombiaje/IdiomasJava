package com.colombiaje.idiomas;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.SpannableString;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.tabs.TabLayout;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Repaso con repetición espaciada (método §7.3).
 * Lista con pestañas Lecturas / Canciones: para hoy (azul nueva, ámbar
 * pendiente), repasadas hoy (verde) y próximas (gris), con ↻ veces repasada.
 * Tarjeta: oración con hueco y significado en inglés; Mostrar; calificar
 * (Otra vez / Bien / Fácil, cada uno dice cuándo vuelve); Anterior / Siguiente.
 */
public class RepasoActivity extends AppCompatActivity {

    private static final int PEST_LECTURAS = 0, PEST_CANCIONES = 1;

    private int pestana = PEST_LECTURAS;
    private boolean enTarjeta = false;
    private final List<JSONObject> sesion = new ArrayList<>();
    private int idx = 0;
    private boolean mostrada = false;

    private TextView tvContexto, tvDefinicion, tvRespuesta, tvFuente, tvPista, tvProgreso, tvTitulo,
            tvPos, tvPregunta;
    private Button btnMostrar, btnOir, btnOtraVez, btnBien, btnFacil, btnAnterior, btnSiguiente;
    private View filaNotas;
    private TabLayout tabs;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private VozHumana voz;
    private VozAzure azure;
    private MediaPlayer mpVerso;
    private final Handler h = new Handler(Looper.getMainLooper());

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_repaso);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        aplicarMargenes();

        tvContexto = findViewById(R.id.tvContexto);
        tvDefinicion = findViewById(R.id.tvDefinicion);
        tvRespuesta = findViewById(R.id.tvRespuesta);
        tvFuente = findViewById(R.id.tvFuenteRep);
        tvPista = findViewById(R.id.tvPista);
        tvProgreso = findViewById(R.id.tvProgreso);
        tvTitulo = findViewById(R.id.tvTituloRep);
        tvPos = findViewById(R.id.tvPosRep);
        tvPregunta = findViewById(R.id.tvPregunta);
        btnMostrar = findViewById(R.id.btnMostrar);
        btnOir = findViewById(R.id.btnOirRep);
        btnOtraVez = findViewById(R.id.btnOtraVez);
        btnBien = findViewById(R.id.btnBien);
        btnFacil = findViewById(R.id.btnFacil);
        btnAnterior = findViewById(R.id.btnAnteriorRep);
        btnSiguiente = findViewById(R.id.btnSiguienteRep);
        filaNotas = findViewById(R.id.filaNotas);
        tabs = findViewById(R.id.tabsRep);

        voz = new VozHumana(this);
        azure = new VozAzure(this);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                tts.setSpeechRate(0.85f);
                ttsListo = true;
            }
        });

        findViewById(R.id.btnVolver).setOnClickListener(v -> atras());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                atras();
            }
        });
        btnMostrar.setOnClickListener(v -> mostrar());
        btnOir.setOnClickListener(v -> oir());
        btnOtraVez.setOnClickListener(v -> calificar(Vocabulario.OTRA_VEZ));
        btnBien.setOnClickListener(v -> calificar(Vocabulario.BIEN));
        btnFacil.setOnClickListener(v -> calificar(Vocabulario.FACIL));
        btnAnterior.setOnClickListener(v -> mover(-1));
        btnSiguiente.setOnClickListener(v -> mover(1));
        findViewById(R.id.btnAbrirTexto).setOnClickListener(v -> abrirEnTexto());
        findViewById(R.id.btnQuitarRep).setOnClickListener(v -> quitar());
        findViewById(R.id.btnRepasarHoy).setOnClickListener(v -> {
            List<JSONObject> hoy = deHoy(dePestana());
            if (!hoy.isEmpty()) abrirSesion(hoy, 0);
        });

        tabs.addTab(tabs.newTab());
        tabs.addTab(tabs.newTab());
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab t) {
                pestana = t.getPosition();
                mostrarLista();
            }

            @Override
            public void onTabUnselected(TabLayout.Tab t) { }

            @Override
            public void onTabReselected(TabLayout.Tab t) { }
        });
        // Abre en la pestaña que tenga algo para hoy (lecturas primero)
        List<JSONObject> todos = Vocabulario.todos(this);
        if (deHoy(filtrar(todos, PEST_LECTURAS)).isEmpty() && !deHoy(filtrar(todos, PEST_CANCIONES)).isEmpty()) {
            pestana = PEST_CANCIONES;
        }
        TabLayout.Tab t = tabs.getTabAt(pestana);
        if (t != null) t.select();

        new Thread(() -> Diccionario.cargar(getApplicationContext())).start();
        mostrarLista();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!enTarjeta) mostrarLista();
    }

    @Override
    protected void onPause() {
        super.onPause();
        detenerAudio();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (voz != null) voz.detener();
        if (azure != null) azure.liberar();
        if (mpVerso != null) {
            mpVerso.release();
            mpVerso = null;
        }
        super.onDestroy();
    }

    private void atras() {
        if (enTarjeta) {
            detenerAudio();
            enTarjeta = false;
            mostrarLista();
        } else {
            finish();
        }
    }

    // ---------- Datos ----------

    private static boolean esCancion(JSONObject o) {
        return o.optString("doc").startsWith(Canciones.PREFIJO_DOC);
    }

    private static List<JSONObject> filtrar(List<JSONObject> l, int pest) {
        List<JSONObject> r = new ArrayList<>();
        for (JSONObject o : l) if (esCancion(o) == (pest == PEST_CANCIONES)) r.add(o);
        return r;
    }

    private List<JSONObject> dePestana() {
        return filtrar(Vocabulario.todos(this), pestana);
    }

    private static boolean paraHoy(JSONObject o) {
        return o.optLong("prox") <= Vocabulario.finDelDia();
    }

    private static boolean repasadaHoy(JSONObject o) {
        return !paraHoy(o) && o.optLong("ult") >= Vocabulario.inicioDeHoy();
    }

    private static boolean nueva(JSONObject o) {
        return o.optInt("veces") == 0 && o.optInt("rep") == 0 && !o.has("ult");
    }

    /** Las de hoy, las más atrasadas primero. */
    private static List<JSONObject> deHoy(List<JSONObject> l) {
        List<JSONObject> r = new ArrayList<>();
        for (JSONObject o : l) if (paraHoy(o)) r.add(o);
        r.sort((a, b) -> Long.compare(a.optLong("prox"), b.optLong("prox")));
        return r;
    }

    // ---------- Lista ----------

    private void mostrarLista() {
        enTarjeta = false;
        findViewById(R.id.vistaLista).setVisibility(View.VISIBLE);
        findViewById(R.id.vistaTarjeta).setVisibility(View.GONE);
        tvTitulo.setText(R.string.rep_titulo);

        List<JSONObject> todos = Vocabulario.todos(this);
        tvProgreso.setText(getString(R.string.rep_hoy_total, deHoy(todos).size(), todos.size()));
        TabLayout.Tab t0 = tabs.getTabAt(0), t1 = tabs.getTabAt(1);
        if (t0 != null) t0.setText(getString(R.string.rep_tab_lecturas, deHoy(filtrar(todos, PEST_LECTURAS)).size()));
        if (t1 != null) t1.setText(getString(R.string.rep_tab_canciones, deHoy(filtrar(todos, PEST_CANCIONES)).size()));

        List<JSONObject> l = filtrar(todos, pestana);
        List<JSONObject> hoy = deHoy(l), hechas = new ArrayList<>(), proximas = new ArrayList<>();
        for (JSONObject o : l) {
            if (paraHoy(o)) continue;
            if (repasadaHoy(o)) hechas.add(o);
            else proximas.add(o);
        }
        hechas.sort((a, b) -> Long.compare(b.optLong("ult"), a.optLong("ult")));
        proximas.sort((a, b) -> Long.compare(a.optLong("prox"), b.optLong("prox")));

        Button btnHoy = findViewById(R.id.btnRepasarHoy);
        btnHoy.setText(hoy.isEmpty() ? getString(R.string.rep_nada_hoy)
                : getString(R.string.rep_repasar_hoy, hoy.size()));
        btnHoy.setEnabled(!hoy.isEmpty());

        // Orden de la lista = orden para Anterior / Siguiente al tocar un ítem
        List<JSONObject> orden = new ArrayList<>(hoy);
        orden.addAll(hechas);
        orden.addAll(proximas);

        LinearLayout lista = findViewById(R.id.listaRep);
        lista.removeAllViews();
        if (l.isEmpty()) {
            lista.addView(nota(getString(R.string.rep_vacio_tab)));
            return;
        }
        seccion(lista, R.string.rep_sec_hoy, hoy, orden);
        seccion(lista, R.string.rep_sec_hechas, hechas, orden);
        seccion(lista, R.string.rep_sec_proximas, proximas, orden);
        lista.addView(nota(getString(R.string.rep_ayuda_lista)));
    }

    private void seccion(LinearLayout lista, int titulo, List<JSONObject> items, List<JSONObject> orden) {
        if (items.isEmpty()) return;
        TextView sec = new TextView(this);
        sec.setText(titulo);
        sec.setTextSize(12);
        sec.setTextColor(getColor(R.color.dic_fuente));
        sec.setBackgroundColor(getColor(R.color.titulo_fondo));
        sec.setPadding(dp(14), dp(6), dp(14), dp(6));
        lista.addView(sec);
        for (JSONObject o : items) lista.addView(fila(o, orden));
    }

    private View fila(JSONObject o, List<JSONObject> orden) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.HORIZONTAL);
        f.setGravity(Gravity.CENTER_VERTICAL);
        f.setPadding(dp(14), dp(9), dp(14), dp(9));
        TypedValue tv = new TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
        f.setBackgroundResource(tv.resourceId);

        int color;
        String estado;
        if (paraHoy(o)) {
            boolean n = nueva(o);
            color = getColor(n ? R.color.rep_nueva : R.color.rep_pendiente);
            estado = getString(n ? R.string.rep_est_nueva
                    : o.optLong("prox") < Vocabulario.inicioDeHoy() ? R.string.rep_est_atrasada : R.string.rep_est_hoy);
        } else if (repasadaHoy(o)) {
            color = getColor(R.color.rep_hoy);
            estado = getString(R.string.rep_est_vuelve, fecha(o.optLong("prox")));
        } else {
            color = getColor(R.color.rep_proxima);
            estado = getString(R.string.rep_est_vuelve, fecha(o.optLong("prox")));
        }
        View punto = new View(this);
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        g.setColor(color);
        punto.setBackground(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(10), dp(10));
        lp.setMarginEnd(dp(10));
        f.addView(punto, lp);

        LinearLayout textos = new LinearLayout(this);
        textos.setOrientation(LinearLayout.VERTICAL);
        TextView t = new TextView(this);
        t.setText(o.optString("t"));
        t.setTextSize(15);
        t.setMaxLines(2);
        t.setTextColor(getColor(R.color.texto_lectura));
        TextView sub = new TextView(this);
        String docT = o.optString("docT", "");
        sub.setText(docT.isEmpty() ? estado : docT + " · " + estado);
        sub.setTextSize(11);
        sub.setMaxLines(1);
        sub.setTextColor(getColor(R.color.dic_fuente));
        textos.addView(t);
        textos.addView(sub);
        f.addView(textos, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));

        TextView veces = new TextView(this);
        veces.setText(getString(R.string.rep_veces, o.optInt("veces")));
        veces.setTextSize(12);
        veces.setTextColor(getColor(R.color.dic_fuente));
        veces.setPadding(dp(8), 0, 0, 0);
        f.addView(veces);

        f.setOnClickListener(v -> abrirSesion(orden, orden.indexOf(o)));
        return f;
    }

    private TextView nota(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(12);
        t.setGravity(Gravity.CENTER);
        t.setTextColor(getColor(R.color.dic_fuente));
        t.setPadding(dp(16), dp(14), dp(16), dp(14));
        return t;
    }

    private static String fecha(long ms) {
        return new SimpleDateFormat("EEE d MMM", new Locale("es")).format(new Date(ms));
    }

    // ---------- Tarjeta ----------

    private void abrirSesion(List<JSONObject> l, int inicio) {
        sesion.clear();
        sesion.addAll(l);
        idx = Math.max(0, Math.min(inicio, sesion.size() - 1));
        enTarjeta = true;
        findViewById(R.id.vistaLista).setVisibility(View.GONE);
        findViewById(R.id.vistaTarjeta).setVisibility(View.VISIBLE);
        tvTitulo.setText(pestana == PEST_CANCIONES ? R.string.rep_titulo_canciones : R.string.rep_titulo_lecturas);
        tvProgreso.setText("");
        mostrarTarjeta();
    }

    private JSONObject actual() {
        return enTarjeta && idx >= 0 && idx < sesion.size() ? sesion.get(idx) : null;
    }

    private void mostrarTarjeta() {
        detenerAudio();
        JSONObject a = actual();
        if (a == null) {
            Toast.makeText(this, R.string.rep_terminado, Toast.LENGTH_SHORT).show();
            enTarjeta = false;
            mostrarLista();
            return;
        }
        mostrada = false;
        tvPos.setText(getString(R.string.rep_pos, idx + 1, sesion.size(), a.optInt("veces")));
        btnAnterior.setEnabled(idx > 0);
        btnAnterior.setAlpha(idx > 0 ? 1f : 0.35f);
        btnSiguiente.setEnabled(idx < sesion.size() - 1);
        btnSiguiente.setAlpha(idx < sesion.size() - 1 ? 1f : 0.35f);

        boolean frase = "f".equals(a.optString("tipo"));
        boolean versoCancion = frase && esCancion(a);
        tvContexto.setText(conHueco(a.optString("ctx"), a.optString("t"), frase));
        String def = a.optString("def", "");
        if (def.isEmpty()) {
            tvDefinicion.setText("");
        } else {
            SpannableStringBuilder sb = new SpannableStringBuilder("Meaning: ").append(def);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvDefinicion.setText(sb);
        }
        tvFuente.setText(a.optString("docT", ""));
        tvPista.setText(versoCancion ? R.string.rep_pista_cancion
                : frase ? R.string.rep_pista_frase : R.string.rep_pista);
        tvRespuesta.setVisibility(View.GONE);
        // El verso de una canción se puede oír antes de mostrar (es la pista)
        btnOir.setVisibility(versoCancion ? View.VISIBLE : View.GONE);
        btnMostrar.setVisibility(View.VISIBLE);
        filaNotas.setVisibility(View.GONE);
        tvPregunta.setVisibility(View.GONE);
        findViewById(R.id.btnAbrirTexto).setVisibility(View.VISIBLE);
        findViewById(R.id.btnQuitarRep).setVisibility(View.VISIBLE);
    }

    /** Oración con la palabra o frase oculta (en frases queda la primera palabra como pista). */
    private static CharSequence conHueco(String ctx, String texto, boolean frase) {
        Matcher m = Pattern.compile(Pattern.quote(texto), Pattern.CASE_INSENSITIVE).matcher(ctx);
        if (!m.find()) return ctx;
        String hueco;
        if (frase) {
            String[] p = texto.trim().split("\\s+", 2);
            hueco = p[0] + " ______";
        } else {
            hueco = "______";
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(ctx.substring(0, m.start()));
        int i = sb.length();
        sb.append(hueco);
        sb.setSpan(new StyleSpan(Typeface.BOLD), i, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(ctx.substring(m.end()));
        return sb;
    }

    private static CharSequence resaltado(String ctx, String texto) {
        SpannableStringBuilder sb = new SpannableStringBuilder(ctx);
        Matcher m = Pattern.compile(Pattern.quote(texto), Pattern.CASE_INSENSITIVE).matcher(ctx);
        if (m.find()) {
            sb.setSpan(new BackgroundColorSpan(0x662F6F6B), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new StyleSpan(Typeface.BOLD), m.start(), m.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    private void mostrar() {
        JSONObject a = actual();
        if (a == null) return;
        mostrada = true;
        String t = a.optString("t");
        tvContexto.setText(resaltado(a.optString("ctx"), t));
        String ipa = "f".equals(a.optString("tipo")) || !Diccionario.listo() ? null : Diccionario.ipa(t);
        tvRespuesta.setText(ipa == null ? t : t + "   " + ipa);
        tvRespuesta.setVisibility(View.VISIBLE);
        tvPista.setText("");
        btnMostrar.setVisibility(View.GONE);
        btnOtraVez.setText(nota(R.string.rep_otra_vez, getString(R.string.rep_cuando_otra)));
        btnBien.setText(nota(R.string.rep_bien, cuando(a, Vocabulario.BIEN)));
        btnFacil.setText(nota(R.string.rep_facil, cuando(a, Vocabulario.FACIL)));
        tvPregunta.setVisibility(View.VISIBLE);
        filaNotas.setVisibility(View.VISIBLE);
        btnOir.setVisibility(View.VISIBLE);
        oir();
    }

    private String cuando(JSONObject a, int notaRep) {
        int d = Vocabulario.siguiente(a, notaRep)[0];
        return d == 1 ? getString(R.string.rep_cuando_dia) : getString(R.string.rep_cuando_dias, d);
    }

    /** Botón de dos renglones: la nota y, más pequeño, cuándo vuelve. */
    private CharSequence nota(int titulo, String cuando) {
        String t = getString(titulo);
        SpannableString s = new SpannableString(t + "\n" + cuando);
        s.setSpan(new RelativeSizeSpan(0.72f), t.length() + 1, s.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    private void mover(int dir) {
        int n = idx + dir;
        if (n < 0 || n >= sesion.size()) return;
        idx = n;
        mostrarTarjeta();
    }

    private void calificar(int notaRep) {
        JSONObject a = actual();
        if (a == null || !mostrada) return;
        int dias = Vocabulario.calificar(this, a.optString("t"), notaRep);
        if (dias == 0 && sesion.indexOf(a) == sesion.lastIndexOf(a)) {
            sesion.add(a); // Otra vez: vuelve al final de esta sesión
        }
        idx++;
        mostrarTarjeta();
    }

    // ---------- Audio ----------

    /** Palabra: grabación humana si existe. si no, Azure (si está en uso). Verso de canción: el original. Lo demás, voz de Android. */
    private void oir() {
        JSONObject a = actual();
        if (a == null) return;
        detenerAudio();
        String t = a.optString("t");
        if ("f".equals(a.optString("tipo")) && esCancion(a) && oirVerso(a)) return;
        String[] audio = "p".equals(a.optString("tipo")) && Diccionario.listo()
                ? Diccionario.audioDe(t) : null;
        if (audio != null) {
            voz.reproducir(audio[1], 1.0f, ok -> {
                if (!ok) azure.palabra(this, t, 1f, () -> hablar(t));
            });
        } else if ("p".equals(a.optString("tipo"))) {
            azure.palabra(this, t, 1f, () -> hablar(t));
        } else {
            hablar(t);
        }
    }

    /** Suena el verso desde la canción original; false si no se puede (otro equipo, sin tiempos). */
    private boolean oirVerso(JSONObject a) {
        String id = a.optString("doc").substring(Canciones.PREFIJO_DOC.length());
        Canciones.Cancion k = Canciones.obtener(this, id);
        if (k == null || !Canciones.audioDisponible(this, k)) return false;
        List<Canciones.Linea> l = Canciones.analizar(Canciones.letra(this, id));
        String t = Vocabulario.clave(a.optString("t"));
        int i = a.optInt("par", -1);
        if (i < 0 || i >= l.size() || !Vocabulario.clave(l.get(i).texto).equals(t)) {
            i = -1; // la letra cambió: buscar el verso por su texto
            for (int j = 0; j < l.size(); j++) {
                if (Vocabulario.clave(l.get(j).texto).equals(t)) {
                    i = j;
                    break;
                }
            }
        }
        if (i < 0 || l.get(i).ms < 0) return false; // ese verso aún no tiene tiempo
        final long ini = l.get(i).ms;
        long f = Canciones.finDe(l, i, -1);
        final long fin = f > ini ? f : ini + 8000;
        try {
            MediaPlayer mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setDataSource(this, Uri.parse(k.audio));
            mp.setOnPreparedListener(m -> {
                if (mpVerso != m) return;
                m.seekTo(ini, MediaPlayer.SEEK_CLOSEST);
                m.start();
                h.postDelayed(this::detenerAudio, Math.max(1000, Math.min(20000, fin - ini)));
            });
            mp.setOnCompletionListener(m -> detenerAudio());
            mpVerso = mp;
            mp.prepareAsync();
            return true;
        } catch (Exception e) {
            detenerAudio();
            return false;
        }
    }

    private void detenerAudio() {
        h.removeCallbacksAndMessages(null);
        if (mpVerso != null) {
            try {
                mpVerso.stop();
            } catch (Exception ignored) { }
            mpVerso.release();
            mpVerso = null;
        }
        if (voz != null) voz.detener();
        if (azure != null) azure.detener();
        if (tts != null) tts.stop();
    }

    private void hablar(String t) {
        if (ttsListo) tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "rep");
    }

    // ---------- Abrir y quitar ----------

    private void abrirEnTexto() {
        JSONObject a = actual();
        if (a == null) return;
        detenerAudio();
        String t = a.optString("t");
        int ini = a.optInt("ini", 0);
        String doc = a.optString("doc");
        if (doc.startsWith(Canciones.PREFIJO_DOC)) { // guardada desde una canción: abre en su línea
            String id = doc.substring(Canciones.PREFIJO_DOC.length());
            if (Canciones.obtener(this, id) == null) {
                Toast.makeText(this, R.string.can_no_esta, Toast.LENGTH_LONG).show();
                return;
            }
            startActivity(new Intent(this, CancionActivity.class)
                    .putExtra(CancionActivity.EXTRA_ID, id)
                    .putExtra(CancionActivity.EXTRA_LINEA, a.optInt("par", 0)));
            return;
        }
        startActivity(new Intent(this, LectorActivity.class)
                .putExtra(LectorActivity.EXTRA_DOC, doc)
                .putExtra(LectorActivity.EXTRA_IR_PARRAFO, a.optInt("par", -1))
                .putExtra(LectorActivity.EXTRA_IR_INI, ini)
                .putExtra(LectorActivity.EXTRA_IR_FIN, ini + t.length()));
    }

    private void quitar() {
        JSONObject a = actual();
        if (a == null) return;
        String t = a.optString("t");
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.voc_quitar, t))
                .setPositiveButton(R.string.voc_quitar_si, (d, w) -> {
                    Vocabulario.borrar(this, t);
                    for (int i = sesion.size() - 1; i >= 0; i--) {
                        if (sesion.get(i) == a) {
                            sesion.remove(i);
                            if (i < idx) idx--;
                        }
                    }
                    if (idx >= sesion.size()) idx = sesion.size() - 1;
                    if (sesion.isEmpty()) {
                        enTarjeta = false;
                        mostrarLista();
                    } else {
                        mostrarTarjeta();
                    }
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    // ---------- Utilidades ----------

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private void aplicarMargenes() {
        View raiz = findViewById(R.id.raiz);
        View enc = findViewById(R.id.encabezado);
        int top = enc.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(raiz, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(b.left, 0, b.right, b.bottom);
            enc.setPadding(enc.getPaddingLeft(), top + b.top, enc.getPaddingRight(), enc.getPaddingBottom());
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
