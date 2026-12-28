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
import android.text.TextUtils;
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
    private boolean en; // capa inglés o español: el mismo interruptor "Modo inglés" del resto de la app
    private boolean sonandoCtx = false;
    private com.google.android.material.switchmaterial.SwitchMaterial sw;

    private TextView tvContexto, tvDefinicion, tvRespuesta, tvFuente, tvPista, tvProgreso, tvTitulo,
            tvPos, tvPregunta;
    private Button btnMostrar, btnOir, btnOtraVez, btnBien, btnFacil, btnAnterior, btnSiguiente;
    private View filaNotas;
    private TabLayout tabs;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private Button btnOirCtx;
    private TextView tvEspanol, tvVoz;
    private Button btnPracticar;
    private com.google.android.material.button.MaterialButtonToggleGroup grupoVel;
    private int velocidad = 2; // 0 lento, 1 medio, 2 normal
    private Runnable trasTts;  // qué hacer cuando la voz de Android termina el modelo
    private PracticaRepaso practica;
    private final androidx.activity.result.ActivityResultLauncher<String> permisoMic =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts
                    .RequestPermission(), si -> {
                if (si) practica.grabar();
                else Toast.makeText(this, tr(R.string.grab_sin_permiso, R.string.grab_sin_permiso_en), Toast.LENGTH_LONG).show();
            });
    private VozHumana voz;
    private VozAzure azure;
    private MediaPlayer mpVerso;
    private final Handler h = new Handler(Looper.getMainLooper());

    private String tr(int es, int ingles, Object... x) {
        return getString(en ? ingles : es, x);
    }

    private boolean modoGuardado() {
        return getSharedPreferences("lector_modo", MODE_PRIVATE).getBoolean("modo_ingles", false);
    }

    /** Colores y textos fijos de la capa elegida. */
    private void pintarCapa() {
        int fondo = getColor(en ? R.color.modo_ingles_lectura : R.color.modo_es_lectura);
        int acento = getColor(en ? R.color.modo_ingles_acento : R.color.modo_es_acento);
        findViewById(R.id.raiz).setBackgroundColor(fondo);
        findViewById(R.id.barraPos).setBackgroundColor(getColor(en ? R.color.modo_ingles_panel : R.color.modo_es_panel));
        pintarAzure();
        sw.setText(en ? R.string.modo_ingles : R.string.modo_espanol);
        sw.setTextColor(acento);
        tvPista.setTextColor(acento);
        tvPregunta.setTextColor(acento);
        btnAnterior.setText(tr(R.string.rep_anterior, R.string.rep_anterior_en));
        btnSiguiente.setText(tr(R.string.rep_siguiente, R.string.rep_siguiente_en));
        btnMostrar.setText(tr(R.string.rep_mostrar, R.string.rep_mostrar_en));
        tvPregunta.setText(tr(R.string.rep_pregunta, R.string.rep_pregunta_en));
        ((Button) findViewById(R.id.btnLentoRep)).setText(tr(R.string.vel_lento, R.string.vel_lento_en));
        ((Button) findViewById(R.id.btnMedioRep)).setText(tr(R.string.vel_medio, R.string.vel_medio_en));
        ((Button) findViewById(R.id.btnNormalRep)).setText(R.string.vel_normal);
        btnPracticar.setText(tr(R.string.rep_practicar, R.string.rep_practicar_en));
        ((Button) findViewById(R.id.btnAbrirTexto)).setText(tr(R.string.rep_abrir, R.string.rep_abrir_en));
        ((Button) findViewById(R.id.btnQuitarRep)).setText(tr(R.string.rep_borrar, R.string.rep_borrar_en));
    }

    private void pintarAzure() {
        PanelAzure.pintarInterruptor(this, findViewById(R.id.btnModoAzure), en);
        boolean con = Azure.activado(this) && Azure.hayClave(this);
        findViewById(R.id.btnEvaluarRep).setAlpha(con ? 1f : 0.5f);
        findViewById(R.id.panelPractica).setBackgroundColor(
                getColor(con ? R.color.practica_azure_panel : R.color.practica_panel));
    }

    /** Cambia la capa sin perder la tarjeta ni si ya se mostró la respuesta. */
    private void cambiarCapa(boolean si) {
        en = si;
        getSharedPreferences("lector_modo", MODE_PRIVATE).edit().putBoolean("modo_ingles", si).apply();
        detenerAudio();
        pintarCapa();
        if (!enTarjeta) {
            mostrarLista();
            return;
        }
        boolean antes = mostrada;
        tituloTarjeta();
        mostrarTarjeta();
        if (antes) pintarRespuesta();
    }

    private void tituloTarjeta() {
        tvTitulo.setText(pestana == PEST_CANCIONES ? tr(R.string.rep_titulo_canciones, R.string.rep_titulo_canciones_en)
                : tr(R.string.rep_titulo_lecturas, R.string.rep_titulo_lecturas_en));
    }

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
        btnOirCtx = findViewById(R.id.btnOirCtx);
        tvEspanol = findViewById(R.id.tvEspanolRep);
        tvVoz = findViewById(R.id.tvVozRep);
        btnPracticar = findViewById(R.id.btnPracticarRep);
        grupoVel = findViewById(R.id.grupoVelRep);
        velocidad = getSharedPreferences("repaso", MODE_PRIVATE).getInt("velocidad", 2);
        grupoVel.check(velocidad == 0 ? R.id.btnLentoRep : velocidad == 1 ? R.id.btnMedioRep : R.id.btnNormalRep);
        grupoVel.addOnButtonCheckedListener((g, id, si) -> {
            if (!si) return;
            velocidad = id == R.id.btnLentoRep ? 0 : id == R.id.btnMedioRep ? 1 : 2;
            getSharedPreferences("repaso", MODE_PRIVATE).edit().putInt("velocidad", velocidad).apply();
            detenerAudio();
        });
        practica = new PracticaRepaso(this, new PracticaRepaso.Anfitrion() {
            @Override
            public void callarTodo() {
                detenerAudio();
            }

            @Override
            public void modelo(boolean completo, Runnable alTerminar) {
                if (completo) contexto(alTerminar);
                else RepasoActivity.this.modelo(alTerminar);
            }

            @Override
            public void pedirMicrofono() {
                if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                        == android.content.pm.PackageManager.PERMISSION_GRANTED) practica.grabar();
                else permisoMic.launch(android.Manifest.permission.RECORD_AUDIO);
            }

            @Override
            public void azureCambio() {
                pintarAzure();
            }

            @Override
            public boolean ingles() {
                return en;
            }

            @Override
            public void cambio(boolean abierta) {
                int resto = abierta || !mostrada ? View.GONE : View.VISIBLE; // practicar o calificar, no las dos
                tvPregunta.setVisibility(resto);
                filaNotas.setVisibility(resto);
                findViewById(R.id.btnAbrirTexto).setVisibility(abierta ? View.GONE : View.VISIBLE);
                findViewById(R.id.btnQuitarRep).setVisibility(abierta ? View.GONE : View.VISIBLE);
                btnPracticar.setVisibility(resto); // el panel se cierra con su ✕
            }
        });
        btnPracticar.setOnClickListener(v -> {
            JSONObject a = actual();
            if (a == null || !mostrada) return;
            detenerAudio();
            practica.abrir(a.optString("t"), !"f".equals(a.optString("tipo")), a.optString("ctx").trim(), esCancion(a));
        });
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
                tts.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                    @Override
                    public void onStart(String id) { }

                    @Override
                    public void onDone(String id) {
                        runOnUiThread(() -> {
                            Runnable r = trasTts;
                            trasTts = null;
                            if (r != null) r.run();
                        });
                    }

                    @Override
                    public void onError(String id) {
                        onDone(id);
                    }
                });
                ttsListo = true;
            }
        });

        en = modoGuardado();
        sw = findViewById(R.id.swModo);
        sw.setChecked(en);
        pintarCapa();
        sw.setOnCheckedChangeListener((v, si) -> cambiarCapa(si));
        btnOirCtx.setOnClickListener(v -> oirContexto());
        findViewById(R.id.btnModoAzure).setOnClickListener(v -> {
            if (practica.ocupada()) return;
            PanelAzure.cambiarInterruptor(this, en, () -> {
                detenerAudio();
                pintarAzure();
            });
        });

        findViewById(R.id.btnVolver).setOnClickListener(v -> atras());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                atras();
            }
        });
        btnMostrar.setOnClickListener(v -> mostrar());
        // El hueco de la oración es el botón: un toque muestra la palabra y otro la oculta
        tvContexto.setOnClickListener(v -> {
            if (mostrada) mostrarTarjeta();
            else mostrar();
        });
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
        pintarAzure();
        if (modoGuardado() != en) sw.setChecked(!en); // cambió en el lector o en Canciones
        if (!enTarjeta) mostrarLista();
    }

    @Override
    protected void onPause() {
        super.onPause();
        practica.pausar();
        detenerAudio();
    }

    @Override
    protected void onDestroy() {
        if (practica != null) practica.liberar();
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
        if (practica != null) practica.cerrar();
        enTarjeta = false;
        findViewById(R.id.vistaLista).setVisibility(View.VISIBLE);
        findViewById(R.id.vistaTarjeta).setVisibility(View.GONE);
        tvTitulo.setText(tr(R.string.rep_titulo, R.string.rep_titulo_en));

        List<JSONObject> todos = Vocabulario.todos(this);
        tvProgreso.setText(tr(R.string.rep_hoy_total, R.string.rep_hoy_total_en, deHoy(todos).size(), todos.size()));
        TabLayout.Tab t0 = tabs.getTabAt(0), t1 = tabs.getTabAt(1);
        if (t0 != null) t0.setText(tr(R.string.rep_tab_lecturas, R.string.rep_tab_lecturas_en, deHoy(filtrar(todos, PEST_LECTURAS)).size()));
        if (t1 != null) t1.setText(tr(R.string.rep_tab_canciones, R.string.rep_tab_canciones_en, deHoy(filtrar(todos, PEST_CANCIONES)).size()));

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
        btnHoy.setText(hoy.isEmpty() ? tr(R.string.rep_nada_hoy, R.string.rep_nada_hoy_en)
                : tr(R.string.rep_repasar_hoy, R.string.rep_repasar_hoy_en, hoy.size()));
        btnHoy.setEnabled(!hoy.isEmpty());

        // Orden de la lista = orden para Anterior / Siguiente al tocar un ítem
        List<JSONObject> orden = new ArrayList<>(hoy);
        orden.addAll(hechas);
        orden.addAll(proximas);

        LinearLayout lista = findViewById(R.id.listaRep);
        lista.removeAllViews();
        if (l.isEmpty()) {
            lista.addView(nota(tr(R.string.rep_vacio_tab, R.string.rep_vacio_tab_en)));
            return;
        }
        seccion(lista, en ? R.string.rep_sec_hoy_en : R.string.rep_sec_hoy, hoy, orden);
        seccion(lista, en ? R.string.rep_sec_hechas_en : R.string.rep_sec_hechas, hechas, orden);
        seccion(lista, en ? R.string.rep_sec_proximas_en : R.string.rep_sec_proximas, proximas, orden);
        lista.addView(nota(tr(R.string.rep_ayuda_lista, R.string.rep_ayuda_lista_en)));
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
            estado = n ? tr(R.string.rep_est_nueva, R.string.rep_est_nueva_en)
                    : o.optLong("prox") < Vocabulario.inicioDeHoy() ? tr(R.string.rep_est_atrasada, R.string.rep_est_atrasada_en)
                    : tr(R.string.rep_est_hoy, R.string.rep_est_hoy_en);
        } else if (repasadaHoy(o)) {
            color = getColor(R.color.rep_hoy);
            estado = tr(R.string.rep_est_vuelve, R.string.rep_est_vuelve_en, fecha(o.optLong("prox")));
        } else {
            color = getColor(R.color.rep_proxima);
            estado = tr(R.string.rep_est_vuelve, R.string.rep_est_vuelve_en, fecha(o.optLong("prox")));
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

    private String fecha(long ms) {
        return new SimpleDateFormat(en ? "EEE, MMM d" : "EEE d MMM", en ? Locale.US : new Locale("es")).format(new Date(ms));
    }

    // ---------- Tarjeta ----------

    private void abrirSesion(List<JSONObject> l, int inicio) {
        sesion.clear();
        sesion.addAll(l);
        idx = Math.max(0, Math.min(inicio, sesion.size() - 1));
        enTarjeta = true;
        findViewById(R.id.vistaLista).setVisibility(View.GONE);
        findViewById(R.id.vistaTarjeta).setVisibility(View.VISIBLE);
        tituloTarjeta();
        tvProgreso.setText("");
        mostrarTarjeta();
    }

    private JSONObject actual() {
        return enTarjeta && idx >= 0 && idx < sesion.size() ? sesion.get(idx) : null;
    }

    private void mostrarTarjeta() {
        practica.cerrar();
        detenerAudio();
        JSONObject a = actual();
        if (a == null) {
            Toast.makeText(this, tr(R.string.rep_terminado, R.string.rep_terminado_en), Toast.LENGTH_SHORT).show();
            enTarjeta = false;
            mostrarLista();
            return;
        }
        mostrada = false;
        tvPos.setText(tr(R.string.rep_pos, R.string.rep_pos_en, idx + 1, sesion.size(), a.optInt("veces")));
        btnAnterior.setEnabled(idx > 0);
        btnAnterior.setAlpha(idx > 0 ? 1f : 0.35f);
        btnSiguiente.setEnabled(idx < sesion.size() - 1);
        btnSiguiente.setAlpha(idx < sesion.size() - 1 ? 1f : 0.35f);

        boolean frase = "f".equals(a.optString("tipo"));
        boolean versoCancion = frase && esCancion(a);
        CharSequence hueco = conHueco(a.optString("ctx"), a.optString("t"), frase);
        tvContexto.setText(hueco == null ? a.optString("ctx") : hueco);
        String def = a.optString("def", "");
        if (def.isEmpty()) {
            tvDefinicion.setText("");
        } else {
            SpannableStringBuilder sb = new SpannableStringBuilder(
                    tr(R.string.rep_significado, R.string.rep_significado_en));
            int fin = sb.length();
            sb.append(" ").append(def);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, fin, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvDefinicion.setText(sb);
        }
        tvFuente.setText(a.optString("docT", ""));
        tvPista.setText(versoCancion ? tr(R.string.rep_pista_cancion, R.string.rep_pista_cancion_en)
                : frase ? tr(R.string.rep_pista_frase, R.string.rep_pista_frase_en)
                : tr(R.string.rep_pista, R.string.rep_pista_en));
        tvVoz.setText("");
        tvEspanol.setVisibility(View.GONE);
        btnOir.setText(versoCancion ? tr(R.string.rep_oir_verso, R.string.rep_oir_verso_en)
                : frase ? tr(R.string.rep_oir_frase, R.string.rep_oir_frase_en)
                : tr(R.string.rep_oir_palabra, R.string.rep_oir_palabra_en));
        btnOirCtx.setVisibility(View.GONE); // antes de mostrar daría la respuesta
        tvRespuesta.setVisibility(View.GONE);
        // El verso de una canción se puede oír antes de mostrar (es la pista)
        btnOir.setVisibility(versoCancion ? View.VISIBLE : View.GONE);
        btnPracticar.setVisibility(View.GONE);
        grupoVel.setVisibility(versoCancion ? View.VISIBLE : View.GONE);
        btnMostrar.setVisibility(hueco == null ? View.VISIBLE : View.GONE); // solo si no hay hueco que tocar
        filaNotas.setVisibility(View.GONE);
        tvPregunta.setVisibility(View.GONE);
        findViewById(R.id.btnAbrirTexto).setVisibility(View.VISIBLE);
        findViewById(R.id.btnQuitarRep).setVisibility(View.VISIBLE);
    }

    /** Oración con el botón Mostrar en el lugar de lo oculto (en frases queda la primera palabra como pista); null si no está. */
    private CharSequence conHueco(String ctx, String texto, boolean frase) {
        Matcher m = Pattern.compile(Pattern.quote(texto), Pattern.CASE_INSENSITIVE).matcher(ctx);
        if (!m.find()) return null;
        SpannableStringBuilder sb = new SpannableStringBuilder(ctx.substring(0, m.start()));
        if (frase) {
            int p = sb.length();
            sb.append(texto.trim().split("\\s+", 2)[0]);
            sb.setSpan(new StyleSpan(Typeface.BOLD), p, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(" ");
        }
        int i = sb.length();
        // Espacios de no separación: el botón no se parte entre dos renglones
        sb.append("\u00A0\u00A0").append(tr(R.string.rep_mostrar, R.string.rep_mostrar_en)).append("\u00A0\u00A0");
        sb.setSpan(new BackgroundColorSpan(getColor(R.color.encabezado_fondo)), i, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFFFFF), i, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
        pintarRespuesta();
        oir();
    }

    private void pintarRespuesta() {
        JSONObject a = actual();
        if (a == null) return;
        mostrada = true;
        String t = a.optString("t");
        tvContexto.setText(resaltado(a.optString("ctx"), t));
        String ipa = "f".equals(a.optString("tipo")) || !Diccionario.listo() ? null : Diccionario.ipa(t);
        tvRespuesta.setText(ipa == null ? t : TextUtils.concat(t, "   ", Sonidos.signos(this, ipa)));
        tvRespuesta.setVisibility(View.VISIBLE);
        tvPista.setText(tr(R.string.rep_ocultar, R.string.rep_ocultar_en));
        btnMostrar.setVisibility(View.GONE);
        btnOtraVez.setText(nota(en ? R.string.rep_otra_vez_en : R.string.rep_otra_vez, tr(R.string.rep_cuando_otra, R.string.rep_cuando_otra_en)));
        btnBien.setText(nota(en ? R.string.rep_bien_en : R.string.rep_bien, cuando(a, Vocabulario.BIEN)));
        btnFacil.setText(nota(en ? R.string.rep_facil_en : R.string.rep_facil, cuando(a, Vocabulario.FACIL)));
        tvPregunta.setVisibility(View.VISIBLE);
        filaNotas.setVisibility(View.VISIBLE);
        btnOir.setVisibility(View.VISIBLE);
        btnPracticar.setVisibility(View.VISIBLE);
        grupoVel.setVisibility(View.VISIBLE);
        String ctx = a.optString("ctx").trim();
        btnOirCtx.setVisibility(ctx.isEmpty() || ctx.equalsIgnoreCase(t) ? View.GONE : View.VISIBLE);
        pintarPlay(false);
        // Capa español: los equivalentes solo después de recordar la palabra en inglés
        String es = en || "f".equals(a.optString("tipo")) || !Diccionario.listo() ? "" : Diccionario.espanol(t);
        tvEspanol.setText(es.isEmpty() ? "" : getString(R.string.rep_espanol, es));
        tvEspanol.setVisibility(es.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** ▶ Verso / ▶ Oración; mientras suena, el mismo botón la detiene. */
    private void pintarPlay(boolean suena) {
        sonandoCtx = suena;
        JSONObject a = actual();
        if (a == null) return;
        btnOirCtx.setText(suena ? tr(R.string.rep_parar, R.string.rep_parar_en)
                : esCancion(a) ? tr(R.string.rep_play_verso, R.string.rep_play_verso_en)
                : tr(R.string.rep_play_oracion, R.string.rep_play_oracion_en));
    }

    private String cuando(JSONObject a, int notaRep) {
        int d = Vocabulario.siguiente(a, notaRep)[0];
        return d == 1 ? tr(R.string.rep_cuando_dia, R.string.rep_cuando_dia_en) : tr(R.string.rep_cuando_dias, R.string.rep_cuando_dias_en, d);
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

    /** Verso u oración completa donde se guardó la palabra; solo suena al tocar su botón. */
    private void oirContexto() {
        JSONObject a = actual();
        if (a == null || practica.ocupada()) return;
        boolean parar = sonandoCtx;
        detenerAudio();
        if (parar) return;
        pintarPlay(true);
        contexto(() -> pintarPlay(false));
    }

    /** Verso original de la canción si se puede; si no, y en lecturas, Azure o Android. */
    private void contexto(Runnable alTerminar) {
        JSONObject a = actual();
        if (a == null) return;
        String ctx = a.optString("ctx").trim();
        if (esCancion(a) && oirVerso(a, ctx, alTerminar)) return;
        azure.palabra(this, ctx, ritmoFrase(), this::decirAzure, alTerminar, () -> {
            trasTts = alTerminar;
            hablar(ctx, "rep");
        });
    }

    /** Un solo audio para las tres velocidades: ir más lento no gasta otra vez. */
    private float ritmoPalabra() {
        return velocidad == 0 ? 0.5f : velocidad == 1 ? 0.75f : 1f;
    }

    private float ritmoFrase() {
        return velocidad == 0 ? 0.6f : velocidad == 1 ? 0.8f : 1f;
    }

    private void decirAzure() {
        tvVoz.setText(tr(R.string.voz_az_suena, R.string.voz_az_suena_en, Azure.nombreVoz(Azure.voz(this))));
    }

    private void oir() {
        JSONObject a = actual();
        if (a == null || practica.ocupada()) return;
        detenerAudio();
        modelo(() -> { });
    }

    /** Voz modelo: verso guardado, el original; palabra, grabación humana si existe; lo demás, Azure si está en uso, o Android. */
    private void modelo(Runnable alTerminar) {
        JSONObject a = actual();
        if (a == null) return;
        String t = a.optString("t");
        boolean palabra = "p".equals(a.optString("tipo"));
        if (!palabra && esCancion(a) && oirVerso(a, t, alTerminar)) return;
        float ritmo = palabra ? ritmoPalabra() : ritmoFrase();
        Runnable sintetica = () -> azure.palabra(this, t, ritmo, this::decirAzure, alTerminar, () -> {
            trasTts = alTerminar;
            hablar(t, "rep");
        });
        String[] audio = palabra && Diccionario.listo() ? Diccionario.audioDe(t) : null;
        if (audio == null) {
            sintetica.run();
            return;
        }
        voz.reproducir(audio[1], ritmo, ok -> {
            if (ok) tvVoz.setText(tr(R.string.audio_humano, R.string.audio_humano_en, audio[0]));
            else sintetica.run();
        }, alTerminar);
    }

    /** Suena el verso desde la canción original; false si no se puede (otro equipo, sin tiempos). */
    private boolean oirVerso(JSONObject a, String verso, Runnable alTerminar) {
        String id = a.optString("doc").substring(Canciones.PREFIJO_DOC.length());
        Canciones.Cancion k = Canciones.obtener(this, id);
        if (k == null || !Canciones.audioDisponible(this, k)) return false;
        List<Canciones.Linea> l = Canciones.analizar(Canciones.letra(this, id));
        String t = Vocabulario.clave(verso);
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
        final float ritmo = ritmoFrase();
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
                float r = 1f;
                try {
                    if (ritmo != 1f) m.setPlaybackParams(m.getPlaybackParams().setSpeed(ritmo).setPitch(1f));
                    r = ritmo;
                } catch (Exception ignored) { } // el equipo no permite cambiarla: suena normal
                h.postDelayed(() -> finVerso(m, alTerminar), (long) (Math.max(1000, Math.min(20000, fin - ini)) / r));
            });
            mp.setOnCompletionListener(m -> finVerso(m, alTerminar));
            mp.setOnErrorListener((m, q, x) -> {
                finVerso(m, alTerminar);
                return true;
            });
            mpVerso = mp;
            mp.prepareAsync();
            tvVoz.setText(tr(R.string.rep_voz_original, R.string.rep_voz_original_en));
            return true;
        } catch (Exception e) {
            pararVerso();
            return false;
        }
    }

    private void finVerso(MediaPlayer m, Runnable alTerminar) {
        if (mpVerso != m) return; // ya se detuvo
        pararVerso();
        alTerminar.run();
    }

    private void pararVerso() {
        if (mpVerso == null) return;
        try {
            mpVerso.stop();
        } catch (Exception ignored) { }
        mpVerso.release();
        mpVerso = null;
    }

    private void detenerAudio() {
        h.removeCallbacksAndMessages(null);
        trasTts = null;
        if (practica != null) practica.callar();
        pararVerso();
        if (voz != null) voz.detener();
        if (azure != null) azure.detener();
        if (tts != null) tts.stop();
        if (sonandoCtx) pintarPlay(false);
    }

    private void hablar(String t, String id) {
        if (!ttsListo) {
            Runnable r = trasTts;
            trasTts = null;
            if (r != null) r.run();
            return;
        }
        tvVoz.setText(tr(R.string.audio_android_frase, R.string.audio_android_frase_en));
        tts.setSpeechRate(velocidad == 0 ? 0.3f : velocidad == 1 ? 0.55f : 0.85f); // como en el lector
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, id);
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
                .setMessage(tr(R.string.voc_quitar, R.string.voc_quitar_en, t))
                .setPositiveButton(tr(R.string.voc_quitar_si, R.string.rep_borrar_en), (d, w) -> {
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
                .setNegativeButton(tr(android.R.string.cancel, R.string.rep_cancelar_en), null).show();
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
