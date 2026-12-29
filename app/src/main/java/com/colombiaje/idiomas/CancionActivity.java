package com.colombiaje.idiomas;

import android.annotation.SuppressLint;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;
import com.google.android.material.button.MaterialButtonToggleGroup;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Reproductor de una canción (método §6.3 y §7.4). Pasos: 1 sin letra ·
 * 2 con letra · 3 frases (repetir línea, diccionario, guardar) · 4 reconocer
 * (letra oculta, se descubre al tocar) · 5 cantar (grabarse y comparar).
 * Si la letra no tiene tiempos, "Sincronizar tocando" los crea.
 */
public class CancionActivity extends AppCompatActivity {

    static final String EXTRA_ID = "cancion_id";
    static final String EXTRA_LINEA = "cancion_linea"; // abrir en esa línea (desde el repaso)

    private static final long TICK_MS = 100;
    private static final long REACCION_MS = 150; // al sincronizar, el toque llega algo tarde

    private Canciones.Cancion cancion;
    private final List<Canciones.Linea> lineas = new ArrayList<>();
    private final List<TextView> vistas = new ArrayList<>();
    private final List<View> controlesVerso = new ArrayList<>(); // ▶ 🔁 junto al verso elegido (Versos)
    private static final long PAUSA_ANTES_MS = 1000; // silencio para alistarse antes del verso
    private static final long COLA_MS = 300;         // al final, para que no corte la última palabra
    private static final long DESVANECER_MS = 800;   // la cola baja el volumen suavemente
    private int nivelRec = 3;                        // ④ Reconocer: 1 letras, 2 palabras, 3 todo
    private Runnable inicioDiferido;
    private boolean sinc;           // todos los versos tienen tiempo
    // Marcar un verso ahí mismo (dos toques: al empezar y al terminar)
    private int marcando = 0;       // 0 no · 1 espera el inicio · 2 espera el fin
    private int lineaMarca = -1;
    private long msAntes = -1, finAntes = -1;
    private static final int TRAS_REPETIR = 0, TRAS_CANTAR = 1, TRAS_SONAR = 2;
    private int trasMarcar = TRAS_REPETIR;
    private long marcadoEn = 0; // el toque que inicia el marcado no cuenta como "al empezar"
    private android.content.res.ColorStateList tintRepetir;
    private boolean[] revelada;     // paso 4

    private int paso = 1;
    private int lineaActual = -1;   // la que suena
    private int lineaSel = -1;      // la elegida al tocar
    private int palIni = -1, palFin = -1; // palabra elegida en lineaSel

    // Reproducción
    private MediaPlayer mp;
    private boolean preparado = false, arrastrando = false;
    private float velocidad = 1f;
    private boolean repetir = false;
    private int lineaRepetir = -1;
    private long repDesde = -1, repHasta = -1; // lo que repite 🔁 (verso o fragmento)
    private int fragIni = -1, fragFin = -1;      // fragmento de versos (pulsación larga)
    private boolean versoOido = false;           // ya sonó con ▶: queda solo 🔁
    private long segmentoFin = -1;
    private long segmentoHasta = -1; // fin real del verso/fragmento (sin la cola de 0,8 s)  // detener al llegar (Escuchar / Comparar)
    private Runnable alFinSegmento;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            actualizarPosicion();
            h.postDelayed(this, TICK_MS);
        }
    };

    // Sincronizar tocando
    private boolean sincronizando = false;
    private int sincIdx = 0;
    private long[] tiempos;          // -1 = línea saltada (no se canta)
    private boolean repetirAlGuardar = false; // se pidió sincronizar desde 🔁

    // Diccionario y voces
    private boolean modoIngles;
    private androidx.appcompat.widget.SwitchCompat swModo;
    private Button btnVerEspanol;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private VozHumana voz;
    private VozAzure azure;

    // Cantar
    private Grabadora grabadora;
    private boolean contando = false;

    private TextView tvGuia, tvTiempo, tvExplicacion, tvCantarEstado, tvSincInfo;
    private ScrollView scrollLetra;
    private LinearLayout contLetra;
    private SeekBar barra;
    private Button btnPlay, btnSincTocar, btnGuardarPalabra, btnGuardarLinea, btnCGrabar;
    private MaterialButton btnRepetir;

    private final ActivityResultLauncher<String> permisoMic =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), ok -> {
                if (ok) grabarme();
                else Toast.makeText(this, R.string.can_sin_microfono, Toast.LENGTH_LONG).show();
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cancion = Canciones.obtener(this, getIntent().getStringExtra(EXTRA_ID));
        if (cancion == null) {
            Toast.makeText(this, R.string.can_no_esta, Toast.LENGTH_LONG).show();
            finish();
            return;
        }
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_cancion);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        aplicarMargenes();

        tvGuia = findViewById(R.id.tvGuia);
        tvTiempo = findViewById(R.id.tvTiempo);
        tvExplicacion = findViewById(R.id.tvExplicacion);
        Sonidos.activarEnlaces(tvExplicacion); // tocar /ipa/ abre Sonidos (sin quitar la selección de texto)
        tvCantarEstado = findViewById(R.id.tvCantarEstado);
        tvSincInfo = findViewById(R.id.tvSincInfo);
        scrollLetra = findViewById(R.id.scrollLetra);
        // Espacio bajo el último verso para que también pueda subir a la vista (no quede tras el panel)
        scrollLetra.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            int extra = (int) ((b - t) * 0.6f);
            if (contLetra != null && contLetra.getPaddingBottom() != extra) {
                contLetra.setPadding(contLetra.getPaddingLeft(), contLetra.getPaddingTop(),
                        contLetra.getPaddingRight(), extra);
            }
        });
        contLetra = findViewById(R.id.contLetra);
        barra = findViewById(R.id.barra);
        btnPlay = findViewById(R.id.btnPlay);
        btnSincTocar = findViewById(R.id.btnSincTocar);
        btnGuardarPalabra = findViewById(R.id.btnGuardarPalabra);
        btnGuardarLinea = findViewById(R.id.btnGuardarLinea);
        btnCGrabar = findViewById(R.id.btnCGrabar);
        btnRepetir = findViewById(R.id.btnRepetir);
        ((TextView) findViewById(R.id.tvTitulo)).setText(cancion.titulo);

        // Modo inglés / español, el mismo del lector (y sus colores)
        android.content.SharedPreferences prefsModo = getSharedPreferences("lector_modo", MODE_PRIVATE);
        modoIngles = prefsModo.getBoolean("modo_ingles", false);
        swModo = findViewById(R.id.swModoIngles);
        btnVerEspanol = findViewById(R.id.btnVerEspanol);
        swModo.setChecked(modoIngles);
        swModo.setOnCheckedChangeListener((b, si) -> {
            modoIngles = si;
            prefsModo.edit().putBoolean("modo_ingles", si).apply();
            aplicarColoresModo();
            pintarTodo();
            String w = palabraElegida();
            if (w != null) mostrarExplicacion(w, lineaSel);
        });
        btnVerEspanol.setOnClickListener(v -> {
            String w = palabraElegida();
            if (w == null) return;
            tvExplicacion.setText(Sonidos.enlazar(this, Diccionario.explicar(this, w, true, true)));
            btnVerEspanol.setVisibility(View.GONE);
        });
        aplicarColoresModo();
        voz = new VozHumana(this);
        azure = new VozAzure(this);
        grabadora = new Grabadora(this);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                tts.setSpeechRate(0.85f);
                ttsListo = true;
            }
        });
        new Thread(() -> Diccionario.cargar(getApplicationContext())).start();

        cargarLetra();
        int lineaInicial = getIntent().getIntExtra(EXTRA_LINEA, -1);
        paso = lineaInicial >= 0 ? 3 : Math.max(1, Math.min(5, cancion.paso));
        if (lineaInicial >= 0 && lineaInicial < lineas.size()) lineaSel = lineaInicial;

        configurarControles();
        int[] ids = {R.id.btnPaso1, R.id.btnPaso2, R.id.btnPaso3, R.id.btnPaso4, R.id.btnPaso5};
        MaterialButtonToggleGroup grupo = findViewById(R.id.grupoPasos);
        grupo.check(ids[paso - 1]);
        grupo.addOnButtonCheckedListener((g, id, marcado) -> {
            if (!marcado) return;
            for (int i = 0; i < ids.length; i++) if (ids[i] == id) cambiarPaso(i + 1);
        });
        // ④ Reconocer: nivel recordado en el equipo
        android.content.SharedPreferences prefsCan = getSharedPreferences("canciones", MODE_PRIVATE);
        nivelRec = Math.max(1, Math.min(3, prefsCan.getInt("nivel_reconocer", 3)));
        int[] idsNivel = {R.id.btnNivel1, R.id.btnNivel2, R.id.btnNivel3};
        MaterialButtonToggleGroup grupoNivel = findViewById(R.id.grupoNivel);
        grupoNivel.check(idsNivel[nivelRec - 1]);
        grupoNivel.addOnButtonCheckedListener((g, id, marcado) -> {
            if (!marcado) return;
            for (int i = 0; i < idsNivel.length; i++) {
                if (idsNivel[i] != id) continue;
                nivelRec = i + 1;
                prefsCan.edit().putInt("nivel_reconocer", nivelRec).apply();
                revelada = new boolean[lineas.size()];
                pintarTodo();
            }
        });
        aplicarPaso();
        prepararAudio(lineaInicial);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (marcando > 0) cancelarMarcado();
        if (mp != null && preparado && mp.isPlaying()) pausar();
        if (grabadora.grabando()) terminarGrabacion();
        azure.detener();
        guardarEstado();
    }

    @Override
    protected void onDestroy() {
        h.removeCallbacksAndMessages(null);
        if (mp != null) {
            mp.release();
            mp = null;
        }
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (voz != null) voz.detener();
        if (azure != null) azure.liberar();
        if (grabadora != null) grabadora.liberar();
        super.onDestroy();
    }

    private void guardarEstado() {
        if (cancion == null) return;
        Canciones.Cancion k = Canciones.obtener(this, cancion.id);
        if (k == null) return;
        k.paso = paso;
        if (mp != null && preparado) k.posMs = mp.getCurrentPosition();
        Canciones.actualizar(this, k);
    }

    // ---------- Letra ----------

    private void cargarLetra() {
        lineas.clear();
        lineas.addAll(Canciones.analizar(Canciones.letra(this, cancion.id)));
        sinc = Canciones.tieneTiempos(lineas);
        revelada = new boolean[lineas.size()];
        construirVistas();
    }

    @SuppressLint("ClickableViewAccessibility")
    private void construirVistas() {
        contLetra.removeAllViews();
        vistas.clear();
        controlesVerso.clear();
        int padH = dp(18), padV = dp(5);
        for (int i = 0; i < lineas.size(); i++) {
            final int idx = i;
            TextView tv = new TextView(this);
            tv.setPadding(padH, padV, padH, padV);
            tv.setTextColor(getColor(R.color.texto_lectura));
            tv.setLineSpacing(0, 1.15f);
            final float[] toque = new float[2];
            tv.setOnTouchListener((v, e) -> {
                if (e.getAction() == MotionEvent.ACTION_DOWN) {
                    toque[0] = e.getX();
                    toque[1] = e.getY();
                }
                return false;
            });
            tv.setOnClickListener(v -> tocarLinea(idx, tv.getOffsetForPosition(toque[0], toque[1])));
            tv.setOnLongClickListener(v -> {
                if (paso != 3 || sincronizando || marcando > 0) return false;
                fijarFragmento(idx);
                return true;
            });

            LinearLayout fila = new LinearLayout(this);
            fila.setOrientation(LinearLayout.HORIZONTAL);
            fila.setGravity(android.view.Gravity.CENTER_VERTICAL);
            fila.addView(tv, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
            LinearLayout ctl = new LinearLayout(this);
            ctl.setOrientation(LinearLayout.HORIZONTAL);
            ctl.setPadding(0, 0, dp(8), 0);
            ctl.addView(botonVerso("▶", v -> {
                if (marcando > 0) marcarToque();
                else playVerso();
            }));
            ctl.addView(botonVerso("🔁", v -> {
                if (marcando > 0) cancelarMarcado();
                else volverAEscuchar();
            }));
            ctl.setVisibility(View.GONE);
            fila.addView(ctl);
            contLetra.addView(fila);
            vistas.add(tv);
            controlesVerso.add(ctl);
        }
        pintarTodo();
    }

    private MaterialButton botonVerso(String t, View.OnClickListener l) {
        MaterialButton b = new MaterialButton(this, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setInsetTop(0);
        b.setInsetBottom(0);
        b.setText(t);
        b.setTextSize(15);
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(0, 0, 0, 0);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(46), dp(40));
        lp.setMarginStart(dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    /** En Versos, ▶ y 🔁 aparecen solo junto al verso elegido. */
    private void actualizarControlesVerso() {
        boolean suena = preparado && mp != null && (mp.isPlaying() || inicioDiferido != null);
        for (int i = 0; i < controlesVerso.size(); i++) {
            LinearLayout c = (LinearLayout) controlesVerso.get(i);
            boolean ver = paso == 3 && !sincronizando && i == (marcando > 0 ? lineaMarca : ancla());
            c.setVisibility(ver ? View.VISIBLE : View.GONE);
            if (!ver) continue;
            Button play = (Button) c.getChildAt(0), rep = (Button) c.getChildAt(1);
            int durazno = getColor(R.color.practica_panel);
            if (marcando > 0) { // ⏱ recibe los dos toques; ✕ cancela
                play.setText("⏱");
                play.setBackgroundTintList(android.content.res.ColorStateList.valueOf(durazno));
                rep.setText("✕");
                play.setVisibility(View.VISIBLE);
                rep.setVisibility(View.VISIBLE);
                rep.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
            } else {
                // Secuencia: ▶ → (suena) ⏸ → (terminó) 🔁 → (suena) ⏸ 🔁 … hasta elegir otro verso
                play.setText(suena ? "⏸" : "▶");
                play.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
                play.setVisibility(!versoOido || suena || pausadoEnSegmento() ? View.VISIBLE : View.GONE);
                rep.setText("🔁");
                rep.setBackgroundTintList(android.content.res.ColorStateList.valueOf(0x00000000));
                rep.setVisibility(versoOido ? View.VISIBLE : View.GONE);
            }
        }
    }

    /** ▶ del verso: lo suena una vez (si no tiene tiempo, primero se marca); si ya suena, pausa. */
    private void playVerso() {
        if (!preparado) return;
        if (mp.isPlaying() || inicioDiferido != null) {
            if (repetir) btnRepetir.setChecked(false);
            pausar();
            return;
        }
        if (pausadoEnSegmento()) { // continúa desde donde quedó (misma palabra)
            reproducir();
            return;
        }
        if (fragIni >= 0) {
            if (!listoSel()) {
                Toast.makeText(this, R.string.can_fragmento_sin_tiempo, Toast.LENGTH_LONG).show();
                return;
            }
            sonarRango(desdeSel(), hastaSel(), this::versoTerminado);
            return;
        }
        int obj = lineaSel >= 0 ? lineaSel : lineaActual;
        if (obj < 0) return;
        if (completo(obj)) sonarLinea(obj, this::versoTerminado);
        else iniciarMarcado(obj, TRAS_SONAR, false);
    }

    /** 🔁: vuelve a sonar el verso (o fragmento) desde su inicio. */
    private void volverAEscuchar() {
        if (!preparado) return;
        if (fragIni >= 0 ? !listoSel() : !completo(lineaSel >= 0 ? lineaSel : lineaActual)) return;
        sonarRango(desdeSel(), hastaSel(), this::versoTerminado);
    }

    /** Otro verso o fragmento: ciclo nuevo (▶) y se olvida la pausa pendiente. */
    private void reiniciarCiclo() {
        versoOido = false;
        segmentoFin = -1;
        segmentoHasta = -1;
        alFinSegmento = null;
    }

    /** Se pausó a mitad del verso/fragmento: ▶ continúa desde ahí. */
    private boolean pausadoEnSegmento() {
        return !reproduciendo() && segmentoFin >= 0 && alFinSegmento != null;
    }

    private void versoTerminado() {
        versoOido = true;
        actualizarControlesVerso();
    }

    /** Verso donde van ▶ y 🔁: el primero del fragmento, o el elegido. */
    private int ancla() {
        return fragIni >= 0 ? fragIni : lineaSel;
    }

    private boolean enFragmento(int i) {
        return fragIni >= 0 && i >= fragIni && i <= fragFin;
    }

    private boolean listoSel() {
        if (fragIni >= 0) return completo(fragIni) && completo(fragFin);
        int i = lineaSel >= 0 ? lineaSel : lineaActual;
        return completo(i);
    }

    private long desdeSel() {
        return inicioDe(fragIni >= 0 ? fragIni : (lineaSel >= 0 ? lineaSel : lineaActual));
    }

    private long hastaSel() {
        return finDe(fragIni >= 0 ? fragFin : (lineaSel >= 0 ? lineaSel : lineaActual));
    }

    /** Pulsación larga: del verso elegido hasta este (o al revés) queda un fragmento. */
    private void fijarFragmento(int i) {
        if (repetir) btnRepetir.setChecked(false);
        pausar();
        int antes = lineaSel;
        if (lineaSel < 0 || lineaSel == i) {
            fragIni = fragFin = -1;
            lineaSel = i;
        } else {
            fragIni = Math.min(lineaSel, i);
            fragFin = Math.max(lineaSel, i);
            Toast.makeText(this, getString(R.string.can_fragmento, fragIni + 1, fragFin + 1), Toast.LENGTH_SHORT).show();
        }
        reiniciarCiclo();
        pintar(antes);
        pintarTodo();
        actualizarControlesVerso();
    }

    private void quitarFragmento() {
        if (fragIni < 0) return;
        fragIni = fragFin = -1;
        pintarTodo();
    }

    private void fijarRepeticion(long desde, long hasta) {
        repDesde = desde;
        repHasta = hasta;
    }

    private boolean reproduciendo() {
        return preparado && mp != null && (mp.isPlaying() || inicioDiferido != null);
    }

    /** Va al inicio exacto del verso, deja 1 s de silencio y empieza a sonar. */
    private void arrancarEn(long ms) {
        if (!preparado) return;
        cancelarInicio();
        if (mp.isPlaying()) mp.pause();
        mp.seekTo(Math.max(0, ms), MediaPlayer.SEEK_CLOSEST);
        inicioDiferido = () -> {
            inicioDiferido = null;
            reproducir();
        };
        h.postDelayed(inicioDiferido, PAUSA_ANTES_MS);
        btnPlay.setText("⏸");
        actualizarControlesVerso();
    }

    private void cancelarInicio() {
        if (inicioDiferido != null) {
            h.removeCallbacks(inicioDiferido);
            inicioDiferido = null;
        }
    }

    private void pintarTodo() {
        for (int i = 0; i < vistas.size(); i++) pintar(i);
    }

    /** Dibuja una línea según el paso, la que suena y la elegida. */
    private void pintar(int i) {
        if (i < 0 || i >= vistas.size()) return;
        TextView tv = vistas.get(i);
        String texto = lineas.get(i).texto;
        boolean oculta = paso == 4 && !revelada[i] && !sincronizando;
        SpannableString s = new SpannableString(oculta ? ocultar(texto, i, nivelRec) : texto);
        if (!oculta && !sincronizando && paso == 3 && i == lineaSel && palIni >= 0 && palFin <= texto.length()) {
            s.setSpan(new BackgroundColorSpan(getColor(modoIngles ? R.color.modo_ingles_borde : R.color.modo_es_borde)), palIni, palFin,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        tv.setText(s);
        tv.setTextSize(paso == 5 ? 24 : 19);

        boolean suena, siguienteSinc = false;
        if (sincronizando) {
            suena = false;
            siguienteSinc = i == sincIdx;
        } else {
            // En Versos el verso que suena solo se resalta mientras suena (al terminar,
            // el audio queda en el inicio del siguiente y parecía que cambiaba la selección)
            suena = i == lineaActual && (paso != 3 || reproduciendo());
        }
        if (marcando > 0 && i == lineaMarca) {
            tv.setBackgroundColor(getColor(R.color.practica_panel));
            tv.setTypeface(null, Typeface.BOLD);
            tv.setTextColor(getColor(R.color.texto_lectura));
        } else if (siguienteSinc) {
            tv.setBackgroundColor(getColor(R.color.practica_panel));
            tv.setTypeface(null, Typeface.BOLD);
            tv.setTextColor(getColor(R.color.texto_lectura));
        } else if (suena) {
            tv.setBackgroundColor(getColor(modoIngles ? R.color.modo_ingles_borde : R.color.modo_es_borde));
            tv.setTypeface(null, Typeface.BOLD);
            tv.setTextColor(getColor(R.color.encabezado_fondo));
        } else if (!sincronizando && (i == lineaSel || enFragmento(i)) && (paso == 3 || paso == 5)) {
            tv.setBackgroundColor(getColor(paso == 3 ? R.color.verso_elegido : R.color.titulo_fondo));
            tv.setTypeface(null, Typeface.NORMAL);
            tv.setTextColor(getColor(R.color.texto_lectura));
        } else {
            tv.setBackgroundColor(0);
            tv.setTypeface(null, Typeface.NORMAL);
            boolean yaSinc = sincronizando && i < sincIdx;
            if (sincronizando && i < sincIdx && tiempos[i] < 0) {
                tv.setTextColor(getColor(R.color.dic_fuente));
                tv.setText(tachado(texto));
                return;
            }
            tv.setTextColor(getColor(oculta || yaSinc ? R.color.dic_fuente : R.color.texto_lectura));
        }
    }

    /** Paso 4: las letras se cambian por rayas (se ve la forma de la frase). */
    private static String ocultar(String t, int linea, int nivel) {
        if (nivel >= 3) {
            StringBuilder sb = new StringBuilder(t.length());
            for (int k = 0; k < t.length(); k++) {
                char ch = t.charAt(k);
                sb.append(Character.isLetterOrDigit(ch) ? '_' : ch);
            }
            return sb.toString();
        }
        // Palabras del verso (letras y apóstrofos); siempre los mismos huecos para cada verso
        char[] c = t.toCharArray();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("[\\p{L}\\p{N}'’]+").matcher(t);
        List<int[]> pal = new ArrayList<>();
        while (m.find()) pal.add(new int[]{m.start(), m.end()});
        boolean alguno = false;
        int largo = -1;
        for (int w = 0; w < pal.size(); w++) {
            int a = pal.get(w)[0], b = pal.get(w)[1], n = b - a;
            if (largo < 0 || n > pal.get(largo)[1] - pal.get(largo)[0]) largo = w;
            int h = Math.abs(linea * 31 + w * 17 + 7);
            if (nivel == 1) {
                // faltan algunas letras en una de cada dos palabras de 4 letras o más (se conserva la primera)
                if (n < 4 || h % 2 != 0) continue;
                for (int k = a + 1; k < b; k++) {
                    if ((h + k) % 3 == 0 && c[k] != '\'' && c[k] != '’') {
                        c[k] = '_';
                        alguno = true;
                    }
                }
            } else {
                // falta una de cada tres palabras (de 3 letras o más)
                if (n < 3 || h % 3 != 0) continue;
                for (int k = a; k < b; k++) c[k] = '_';
                alguno = true;
            }
        }
        if (!alguno && largo >= 0) { // que siempre falte algo
            int a = pal.get(largo)[0], b = pal.get(largo)[1];
            if (nivel == 1) {
                for (int k = a + 1; k < b; k += 2) c[k] = '_';
            } else {
                for (int k = a; k < b; k++) c[k] = '_';
            }
        }
        return new String(c);
    }

    private void tocarLinea(int i, int offset) {
        if (sincronizando) return;
        if (marcando > 0) cancelarMarcado();
        int antes = lineaSel;
        switch (paso) {
            case 3:
                int anclaAntes = ancla();
                if (fragIni >= 0 && !enFragmento(i)) quitarFragmento();
                lineaSel = i;
                if (ancla() != anclaAntes) { // otro verso: el ciclo ▶ → ⏸ → 🔁 empieza de nuevo
                    reiniciarCiclo();
                    if (reproduciendo()) pausar();
                }
                elegirPalabra(i, offset);
                if (repetir && fragIni < 0) {
                    if (completo(i)) {
                        lineaRepetir = i;
                        fijarRepeticion(inicioDe(i), finDe(i));
                        arrancarEn(repDesde);
                    } else {
                        btnRepetir.setChecked(false);
                    }
                }
                break;
            case 4:
                revelada[i] = !revelada[i];
                break;
            case 5:
                lineaSel = i;
                irALinea(i);
                actualizarCantar();
                break;
            default: // 2
                lineaSel = i;
                if (repetir && completo(i)) {
                    lineaRepetir = i;
                    fijarRepeticion(inicioDe(i), finDe(i));
                }
                irALinea(i);
        }
        if (antes >= 0 && antes != i) pintar(antes);
        pintar(i);
        actualizarControlesVerso();
    }

    // ---------- Pasos ----------

    private void cambiarPaso(int p) {
        if (p == paso) return;
        if (marcando > 0) cancelarMarcado();
        if (grabadora.grabando()) terminarGrabacion();
        paso = p;
        palIni = palFin = -1;
        fragIni = fragFin = -1;
        reiniciarCiclo();
        if (paso == 3 && repetir) btnRepetir.setChecked(false); // en Versos 🔁 es "volver a escuchar"
        if (paso == 3 && preparado && mp.isPlaying()) pausar();
        if (paso == 4) revelada = new boolean[lineas.size()];
        aplicarPaso();
    }

    private void aplicarPaso() {
        String[] guias = getResources().getStringArray(R.array.can_guias);
        String guia = guias[paso - 1];
        if (!sinc && paso != 1) guia += " " + getString(R.string.can_guia_sin_tiempos);
        if (marcando > 0) guia = getString(marcando == 1 ? R.string.can_marcando : R.string.can_marcando_fin,
                lineas.get(lineaMarca).texto);
        tvGuia.setText(guia);
        boolean sinLetra = paso == 1 && !sincronizando;
        findViewById(R.id.tvSinLetra).setVisibility(sinLetra ? View.VISIBLE : View.GONE);
        scrollLetra.setVisibility(sinLetra ? View.INVISIBLE : View.VISIBLE);
        findViewById(R.id.panelDic).setVisibility(paso == 3 && !sincronizando ? View.VISIBLE : View.GONE);
        findViewById(R.id.filaNiveles).setVisibility(paso == 4 && !sincronizando ? View.VISIBLE : View.GONE);
        // En Versos, ▶ y 🔁 van junto al verso; abajo solo aparecen mientras se marca
        boolean abajo = paso != 3;
        btnPlay.setVisibility(abajo ? View.VISIBLE : View.GONE);
        btnRepetir.setVisibility(abajo ? View.VISIBLE : View.GONE);
        actualizarControlesVerso();
        findViewById(R.id.panelCantar).setVisibility(paso == 5 && !sincronizando ? View.VISIBLE : View.GONE);
        if (paso == 3) {
            if (lineaSel >= 0 && palIni < 0) tvExplicacion.setText(R.string.can_toca_palabra);
            actualizarBotonesGuardar();
        }
        if (paso == 5) actualizarCantar();
        pintarTodo();
        if (lineaSel >= 0) desplazarA(lineaSel);
        else if (lineaActual >= 0) desplazarA(lineaActual);
    }

    // ---------- Audio ----------

    private void prepararAudio(int lineaInicial) {
        try {
            mp = new MediaPlayer();
            mp.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build());
            mp.setDataSource(this, Uri.parse(cancion.audio));
            mp.setOnPreparedListener(m -> {
                preparado = true;
                barra.setMax(m.getDuration());
                long inicio = cancion.posMs;
                if (lineaInicial >= 0 && lineaInicial < lineas.size() && tiene(lineaInicial)) inicio = lineas.get(lineaInicial).ms;
                if (inicio > 0 && inicio < m.getDuration()) m.seekTo(inicio, MediaPlayer.SEEK_CLOSEST);
                actualizarPosicion();
                h.post(tick);
            });
            mp.setOnCompletionListener(m -> {
                if (repetir && repDesde >= 0) {
                    arrancarEn(repDesde);
                    return;
                }
                btnPlay.setText("▶");
                if (segmentoFin >= 0) terminarSegmento();
            });
            mp.setOnErrorListener((m, a, b) -> {
                Toast.makeText(this, R.string.can_audio_error, Toast.LENGTH_LONG).show();
                return true;
            });
            mp.prepareAsync();
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.can_audio_perdido, cancion.titulo), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    private void reproducir() {
        if (!preparado) return;
        voz.detener();
        azure.detener();
        grabadora.detenerReproduccion();
        if (tts != null) tts.stop();
        if (mp.getCurrentPosition() >= mp.getDuration() - 200) mp.seekTo(0);
        cancelarInicio();
        if (segmentoFin < 0 || mp.getCurrentPosition() < segmentoFin - DESVANECER_MS) mp.setVolume(1f, 1f);
        mp.start();
        aplicarVelocidad();
        btnPlay.setText("⏸");
        pintar(lineaActual);
        actualizarControlesVerso();
    }

    private void pausar() {
        if (!preparado) return;
        cancelarInicio();
        if (mp.isPlaying()) mp.pause();
        btnPlay.setText("▶");
        pintar(lineaActual);
        actualizarControlesVerso();
    }

    /** Más lenta sin cambiar el tono. Solo mientras suena (si no, la arranca). */
    private void aplicarVelocidad() {
        if (!preparado || !mp.isPlaying()) return;
        try {
            mp.setPlaybackParams(mp.getPlaybackParams().setSpeed(velocidad).setPitch(1f));
        } catch (Exception ignored) { }
    }

    private void irALinea(int i) {
        if (!preparado || !tiene(i)) return;
        mp.seekTo(lineas.get(i).ms, MediaPlayer.SEEK_CLOSEST);
        lineaActual = -2; // que el tick repinte
        actualizarPosicion();
    }

    private long inicioDe(int i) {
        return lineas.get(i).ms;
    }

    private long finDe(int i) {
        long f = Canciones.finDe(lineas, i, preparado ? mp.getDuration() : -1);
        return f < 0 ? Long.MAX_VALUE : f;
    }

    private boolean tiene(int i) {
        return i >= 0 && i < lineas.size() && lineas.get(i).ms >= 0;
    }

    /** Se conoce dónde empieza y dónde termina el verso (se puede repetir, oír o cantar). */
    private boolean completo(int i) {
        if (!tiene(i)) return false;
        Canciones.Linea l = lineas.get(i);
        if (l.fin > l.ms) return true;
        if (i == lineas.size() - 1) return true;
        return tiene(i + 1) && lineas.get(i + 1).ms > l.ms;
    }

    /** Verso que suena en pos (solo los que tienen tiempo); -1 si ninguno. */
    private int lineaEn(long pos) {
        int r = -1;
        for (int i = 0; i < lineas.size(); i++) {
            Canciones.Linea l = lineas.get(i);
            if (l.ms < 0 || l.ms > pos || pos >= finDe(i)) continue;
            if (r < 0 || l.ms >= lineas.get(r).ms) r = i;
        }
        return r;
    }

    private void actualizarPosicion() {
        if (!preparado || mp == null) return;
        long pos = mp.getCurrentPosition();
        if (!arrastrando) barra.setProgress((int) pos);
        tvTiempo.setText(getString(R.string.can_tiempo, reloj(pos), reloj(mp.getDuration())));
        if (sincronizando) return;
        if (inicioDiferido != null) return; // esperando el silencio previo: la posición aún no cuenta

        if (segmentoFin >= 0) { // volumen baja suavemente en el último tramo
            float v = Math.max(0f, Math.min(1f, (segmentoFin - pos) / (float) DESVANECER_MS));
            mp.setVolume(v, v);
        }
        if (segmentoFin >= 0 && pos >= segmentoFin) {
            pausar();
            terminarSegmento();
            return;
        }
        if (marcando == 0 && repetir && repDesde >= 0 && mp.isPlaying()
                && (pos >= repHasta || pos < repDesde - 1000)) {
            arrancarEn(repDesde);
            pos = repDesde;
        }
        // Durante la cola del final, el resaltado no pasa al verso siguiente
        long posVista = segmentoFin >= 0 && segmentoHasta > 0 ? Math.min(pos, segmentoHasta - 1) : pos;
        int idx = lineaEn(posVista);
        if (idx != lineaActual) {
            int antes = lineaActual;
            lineaActual = idx;
            pintar(antes);
            pintar(idx);
            if (idx >= 0 && paso != 1 && mp.isPlaying()) desplazarA(idx);
        }
    }

    private void terminarSegmento() {
        if (mp != null) mp.setVolume(1f, 1f);
        segmentoFin = -1;
        segmentoHasta = -1;
        Runnable r = alFinSegmento;
        alFinSegmento = null;
        if (r != null) r.run();
    }

    /** Suena la línea i y se detiene al terminarla. */
    private void sonarLinea(int i, Runnable alTerminar) {
        if (!preparado || !completo(i)) return;
        sonarRango(inicioDe(i), finDe(i), alTerminar);
    }

    /** Suena de desde a hasta (verso o fragmento) y se detiene. */
    private void sonarRango(long desde, long hasta, Runnable alTerminar) {
        if (!preparado || desde < 0) return;
        boolean rep = repetir;
        repetir = false; // el segmento manda
        segmentoFin = hasta + COLA_MS; // deja terminar la última palabra
        segmentoHasta = hasta;
        alFinSegmento = () -> {
            repetir = rep;
            if (alTerminar != null) alTerminar.run();
        };
        arrancarEn(desde);
        int primero = lineaEn(desde + 1);
        if (primero >= 0 && paso != 1) desplazarA(primero);
    }

    private void desplazarA(int i) {
        if (i < 0 || i >= vistas.size()) return;
        View v = vistas.get(i);
        // El verso va dentro de su fila (con ▶ 🔁): la posición se mide desde la letra, no desde la fila
        scrollLetra.post(() -> {
            int top = v.getTop();
            View p = (View) v.getParent();
            if (p != contLetra && p != null) top += p.getTop();
            scrollLetra.smoothScrollTo(0, Math.max(0, top - scrollLetra.getHeight() / 3));
        });
    }

    private static String reloj(long ms) {
        long s = Math.max(0, ms) / 1000;
        return String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private void configurarControles() {
        findViewById(R.id.btnVolver).setOnClickListener(v -> finish());
        btnPlay.setOnClickListener(v -> {
            if (!preparado) return;
            if (mp.isPlaying()) {
                pausar();
                return;
            }
            if (paso == 3 && marcando == 0 && !repetir) { // Versos: solo el verso elegido
                int obj = lineaSel >= 0 ? lineaSel : lineaActual;
                if (obj < 0) {
                    Toast.makeText(this, R.string.can_toca_linea, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (completo(obj)) sonarLinea(obj, null);
                else iniciarMarcado(obj, TRAS_SONAR, false);
                return;
            }
            segmentoFin = -1;
            alFinSegmento = null;
            reproducir();
        });
        findViewById(R.id.btnAnterior).setOnClickListener(v -> saltar(-1));
        findViewById(R.id.btnSiguiente).setOnClickListener(v -> saltar(1));
        btnRepetir.addOnCheckedChangeListener((b, marcado) -> {
            if (marcado == repetir) return;
            if (marcado && fragIni >= 0 && !listoSel()) {
                b.setChecked(false);
                Toast.makeText(this, R.string.can_fragmento_sin_tiempo, Toast.LENGTH_LONG).show();
                return;
            }
            if (marcado && fragIni < 0) {
                int obj = lineaSel >= 0 ? lineaSel : lineaActual;
                if (obj < 0) {
                    b.setChecked(false);
                    Toast.makeText(this, R.string.can_toca_linea, Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!completo(obj)) {
                    b.setChecked(false);
                    iniciarMarcado(obj, TRAS_REPETIR, false);
                    return;
                }
            }
            repetir = marcado;
            if (repetir) {
                lineaRepetir = fragIni >= 0 ? fragIni : (lineaSel >= 0 ? lineaSel : lineaActual);
                fijarRepeticion(desdeSel(), hastaSel());
                segmentoFin = -1;
                alFinSegmento = null;
                arrancarEn(repDesde);
            } else {
                lineaRepetir = -1;
                fijarRepeticion(-1, -1);
                if (paso == 3) pausar();
            }
            actualizarControlesVerso();
        });
        // Mientras se marca un verso, el mismo botón recibe los dos toques
        tintRepetir = btnRepetir.getBackgroundTintList();
        btnRepetir.setOnClickListener(v -> {
            if (marcando > 0) marcarToque();
        });
        btnRepetir.setOnLongClickListener(v -> {
            int obj = lineaSel >= 0 ? lineaSel : lineaActual;
            if (obj < 0 || sincronizando) return false;
            iniciarMarcado(obj, TRAS_REPETIR, true);
            return true;
        });
        ((MaterialButtonToggleGroup) findViewById(R.id.grupoVel)).addOnButtonCheckedListener((g, id, marcado) -> {
            if (!marcado) return;
            velocidad = id == R.id.btnVel075 ? 0.75f : 1f;
            aplicarVelocidad();
        });
        barra.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar s, int p, boolean usuario) {
                if (usuario) tvTiempo.setText(getString(R.string.can_tiempo, reloj(p),
                        reloj(preparado ? mp.getDuration() : 0)));
            }

            @Override
            public void onStartTrackingTouch(SeekBar s) {
                arrastrando = true;
            }

            @Override
            public void onStopTrackingTouch(SeekBar s) {
                arrastrando = false;
                if (preparado) mp.seekTo(s.getProgress());
            }
        });

        // Paso 3
        findViewById(R.id.btnOirPalabra).setOnClickListener(v -> oirPalabra());
        btnGuardarPalabra.setOnClickListener(v -> guardarPalabra());
        btnGuardarLinea.setOnClickListener(v -> guardarLinea());

        // Paso 5
        findViewById(R.id.tvCantarLimite).setOnClickListener(v -> Limites.mostrar(this, "cantar"));
        findViewById(R.id.btnCEscuchar).setOnClickListener(v -> {
            int i = lineaCanto();
            if (i < 0) return;
            tvCantarEstado.setText(R.string.can_c_escuchando);
            sonarLinea(i, () -> tvCantarEstado.setText(R.string.can_c_ahora_grabar));
        });
        btnCGrabar.setOnClickListener(v -> {
            if (grabadora.grabando()) {
                terminarGrabacion();
                return;
            }
            if (contando || lineaCanto() < 0) return;
            if (ContextCompat.checkSelfPermission(this, android.Manifest.permission.RECORD_AUDIO)
                    == PackageManager.PERMISSION_GRANTED) grabarme();
            else permisoMic.launch(android.Manifest.permission.RECORD_AUDIO);
        });
        findViewById(R.id.btnCComparar).setOnClickListener(v -> comparar());
        findViewById(R.id.btnCOirme).setOnClickListener(v -> {
            File f = archivoCanto();
            if (f == null || !grabadora.reproducir(f, null))
                Toast.makeText(this, R.string.can_c_sin_grabacion, Toast.LENGTH_SHORT).show();
        });

        // Sincronizar tocando
        findViewById(R.id.btnSincronizar).setOnClickListener(v -> pedirSincronizar());
        btnSincTocar.setOnClickListener(v -> marcarSinc());
        findViewById(R.id.btnSincDeshacer).setOnClickListener(v -> deshacerSinc());
        findViewById(R.id.btnSincSaltar).setOnClickListener(v -> saltarSinc());
        findViewById(R.id.btnSincCancelar).setOnClickListener(v -> salirSinc());
        findViewById(R.id.btnSincGuardar).setOnClickListener(v -> guardarSinc());
    }

    /** ⏮ ⏭: de línea en línea; sin tiempos, 5 segundos. */
    private void saltar(int dir) {
        if (!preparado) return;
        if (marcando > 0) { // ajustar el cálculo: 5 s atrás o adelante
            mp.seekTo(Math.max(0, Math.min(mp.getDuration(), mp.getCurrentPosition() + dir * 5000)));
            actualizarPosicion();
            return;
        }
        boolean alguno = false;
        for (Canciones.Linea l : lineas) alguno |= l.ms >= 0;
        if (!alguno && paso != 3 && paso != 5) {
            mp.seekTo(Math.max(0, Math.min(mp.getDuration(), mp.getCurrentPosition() + dir * 5000)));
            actualizarPosicion();
            return;
        }
        quitarFragmento();
        reiniciarCiclo();
        int base = lineaSel >= 0 && (paso == 3 || paso == 5) ? lineaSel : lineaActual;
        if (base < 0) base = dir > 0 ? -1 : 1;
        int i = Math.max(0, Math.min(lineas.size() - 1, base + dir));
        int antes = lineaSel;
        if (paso == 3 || paso == 5) {
            lineaSel = i;
            palIni = palFin = -1;
            pintar(antes);
            if (paso == 5) actualizarCantar();
            if (paso == 3) {
                tvExplicacion.setText(R.string.can_toca_palabra);
                actualizarBotonesGuardar();
            }
        }
        if (repetir && completo(i)) {
            lineaRepetir = i;
            fijarRepeticion(inicioDe(i), finDe(i));
        }
        boolean sonaba = mp.isPlaying() || inicioDiferido != null;
        irALinea(i);
        if (paso == 3 && sonaba) pausar(); // en Versos el nuevo verso empieza con ▶
        pintar(i);
        desplazarA(i);
        actualizarControlesVerso();
    }

    // ---------- Paso 3: diccionario y guardar ----------

    private void elegirPalabra(int linea, int offset) {
        String t = lineas.get(linea).texto;
        palIni = palFin = -1;
        if (offset >= 0 && offset <= t.length()) {
            int a = Math.min(offset, t.length() - 1), b;
            if (a >= 0 && !esLetra(t.charAt(a)) && a > 0 && esLetra(t.charAt(a - 1))) a--;
            if (a >= 0 && esLetra(t.charAt(a))) {
                while (a > 0 && esLetra(t.charAt(a - 1))) a--;
                b = a;
                while (b < t.length() && esLetra(t.charAt(b))) b++;
                // sin apóstrofos al borde
                while (b > a && t.charAt(b - 1) == '\'') b--;
                while (a < b && t.charAt(a) == '\'') a++;
                if (b > a) {
                    palIni = a;
                    palFin = b;
                }
            }
        }
        actualizarBotonesGuardar();
        decirVoz("");
        if (palIni < 0) {
            tvExplicacion.setText(R.string.can_toca_palabra);
            btnVerEspanol.setVisibility(View.GONE);
            return;
        }
        mostrarExplicacion(t.substring(palIni, palFin), linea);
    }

    private static boolean esLetra(char c) {
        return Character.isLetter(c) || c == '\'' || c == '’';
    }

    private void mostrarExplicacion(String w, int linea) {
        tvExplicacion.setText(Sonidos.enlazar(this, Diccionario.explicar(this, w, modoIngles, !modoIngles)));
        btnVerEspanol.setVisibility(modoIngles && Diccionario.listo() && Diccionario.tieneEspanol(w)
                ? View.VISIBLE : View.GONE);
        ((ScrollView) findViewById(R.id.scrollExplicacion)).scrollTo(0, 0);
        if (Diccionario.listo() && Diccionario.necesitaConsulta(w)) {
            final int a = palIni;
            new Thread(() -> {
                Diccionario.EnLinea r = Diccionario.consultarEnLinea(w);
                runOnUiThread(() -> {
                    if (isFinishing() || r == Diccionario.EnLinea.EN_CURSO) return;
                    if (lineaSel != linea || palIni != a) return; // ya tocó otra
                    if (r == Diccionario.EnLinea.SIN_RED) tvExplicacion.setText(R.string.dic_sin_red);
                    else tvExplicacion.setText(Sonidos.enlazar(this, Diccionario.explicar(this, w, modoIngles, !modoIngles)));
                });
            }).start();
        }
    }

    private String palabraElegida() {
        if (lineaSel < 0 || palIni < 0) return null;
        return lineas.get(lineaSel).texto.substring(palIni, palFin);
    }

    private void oirPalabra() {
        String w = palabraElegida();
        if (w == null) {
            Toast.makeText(this, R.string.can_toca_palabra, Toast.LENGTH_SHORT).show();
            return;
        }
        pausar();
        azure.detener();
        if (tts != null) tts.stop();
        final float ritmo = velocidad < 1f ? 0.75f : 1f;
        String[] audio = Azure.grabacion(this, w);
        if (audio == null) {
            voz.detener();
            conAzure(w, ritmo);
            return;
        }
        voz.reproducir(audio[1], ritmo, ok -> {
            if (ok) decirVoz(getString(R.string.audio_humano, audio[0]));
            else conAzure(w, ritmo);
        });
    }

    private void conAzure(String w, float ritmo) {
        azure.palabra(this, w, ritmo,
                () -> decirVoz(getString(R.string.voz_az_suena, Azure.nombreVoz(Azure.voz(this)))),
                () -> { }, () -> hablar(w));
    }

    /** Dice qué voz suena (humana, Azure o Android), como en el lector. */
    private void decirVoz(String s) {
        TextView v = findViewById(R.id.tvVozPalabra);
        v.setText(s);
        v.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void hablar(String t) {
        if (!ttsListo) {
            Toast.makeText(this, R.string.voz_no_lista, Toast.LENGTH_SHORT).show();
            return;
        }
        decirVoz(getString(R.string.audio_android_frase));
        tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "cancion");
    }

    private String docId() {
        return Canciones.PREFIJO_DOC + cancion.id;
    }

    private String docTitulo() {
        return "🎵 " + cancion.titulo;
    }

    private void guardarPalabra() {
        String w = palabraElegida();
        if (w == null) {
            Toast.makeText(this, R.string.can_toca_palabra, Toast.LENGTH_SHORT).show();
            return;
        }
        if (Vocabulario.existe(this, w)) {
            Vocabulario.borrar(this, w);
        } else {
            String def = Diccionario.definicion(w);
            Vocabulario.guardar(this, w, false, lineas.get(lineaSel).texto, def == null ? "" : def,
                    docId(), docTitulo(), lineaSel, palIni);
            Toast.makeText(this, getString(R.string.voc_guardado_palabra, w), Toast.LENGTH_SHORT).show();
        }
        actualizarBotonesGuardar();
    }

    private void guardarLinea() {
        if (lineaSel < 0) {
            Toast.makeText(this, R.string.can_toca_linea, Toast.LENGTH_SHORT).show();
            return;
        }
        String t = lineas.get(lineaSel).texto;
        if (Vocabulario.existe(this, t)) {
            Vocabulario.borrar(this, t);
        } else {
            Vocabulario.guardar(this, t, true, t, "", docId(), docTitulo(), lineaSel, 0);
            Toast.makeText(this, getString(R.string.voc_guardado_palabra, t), Toast.LENGTH_SHORT).show();
        }
        actualizarBotonesGuardar();
    }

    private void actualizarBotonesGuardar() {
        String w = palabraElegida();
        btnGuardarPalabra.setText(w != null && Vocabulario.existe(this, w)
                ? R.string.can_guardada_palabra : R.string.can_guardar_palabra);
        btnGuardarLinea.setText(lineaSel >= 0 && Vocabulario.existe(this, lineas.get(lineaSel).texto)
                ? R.string.can_guardada_linea : R.string.can_guardar_linea);
    }

    // ---------- Paso 5: cantar ----------

    private int lineaCanto() {
        int i = lineaSel >= 0 ? lineaSel : lineaActual;
        if (i < 0) {
            Toast.makeText(this, R.string.can_toca_linea, Toast.LENGTH_SHORT).show();
            return -1;
        }
        if (!completo(i)) {
            iniciarMarcado(i, TRAS_CANTAR, false);
            return -1;
        }
        return i;
    }

    private File archivoCanto() {
        int i = lineaSel >= 0 ? lineaSel : lineaActual;
        if (i < 0) return null;
        return grabadora.archivo("cancion_" + cancion.id, i, 0, 0);
    }

    private void actualizarCantar() {
        if (contando || grabadora.grabando()) return;
        int i = lineaSel >= 0 ? lineaSel : lineaActual;
        if (i < 0) {
            tvCantarEstado.setText(R.string.can_toca_linea);
            return;
        }
        if (!completo(i)) {
            tvCantarEstado.setText(getString(R.string.can_c_sin_tiempo, i + 1));
            return;
        }
        int s = Grabadora.segundos(archivoCanto());
        tvCantarEstado.setText(s > 0 ? getString(R.string.can_c_grabada, i + 1, s)
                : getString(R.string.can_c_linea, i + 1));
    }

    private void grabarme() {
        int i = lineaCanto();
        if (i < 0) return;
        pausar();
        segmentoFin = -1;
        alFinSegmento = null;
        voz.detener();
        azure.detener();
        grabadora.detenerReproduccion();
        contando = true;
        btnCGrabar.setEnabled(false);
        cuenta(3, i);
    }

    private void cuenta(int n, int linea) {
        if (isFinishing()) return;
        if (n > 0) {
            tvCantarEstado.setText(getString(R.string.can_c_cuenta, n));
            h.postDelayed(() -> cuenta(n - 1, linea), 700);
            return;
        }
        contando = false;
        btnCGrabar.setEnabled(true);
        File f = archivoCanto();
        if (f == null || !grabadora.empezar(f, () -> runOnUiThread(this::terminarGrabacion))) {
            tvCantarEstado.setText(R.string.can_c_error);
            return;
        }
        btnCGrabar.setText(R.string.can_c_termine);
        vistas.get(linea).setTextColor(getColor(R.color.grabar_rojo));
        tvCantarEstado.setText(R.string.can_c_grabando);
        // Parada automática: duración de la línea + 3 s (máx. 30 s)
        long dur = Math.min(30000, Math.max(3000, finDe(linea) - inicioDe(linea)) + 3000);
        final File esta = f;
        h.postDelayed(() -> {
            if (grabadora.grabando() && esta.equals(archivoCanto())) terminarGrabacion();
        }, dur);
    }

    private void terminarGrabacion() {
        if (!grabadora.grabando()) return;
        boolean ok = grabadora.parar();
        btnCGrabar.setText(R.string.can_c_grabar);
        pintarTodo();
        if (ok) actualizarCantar();
        else tvCantarEstado.setText(R.string.can_c_corta);
    }

    /** Original de la línea, pausa, y la propia grabación. */
    private void comparar() {
        int i = lineaCanto();
        if (i < 0) return;
        File f = archivoCanto();
        if (f == null || !f.exists()) {
            Toast.makeText(this, R.string.can_c_sin_grabacion, Toast.LENGTH_SHORT).show();
            return;
        }
        tvCantarEstado.setText(R.string.can_c_comparando);
        sonarLinea(i, () -> h.postDelayed(() -> {
            if (isFinishing()) return;
            grabadora.reproducir(f, () -> runOnUiThread(this::actualizarCantar));
        }, 700));
    }

    // ---------- Sincronizar tocando ----------

    private void pedirSincronizar() {
        if (lineas.isEmpty() || !preparado) return;
        if (sincronizando) return;
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.can_sincronizar)
                .setMessage(sinc ? R.string.can_sinc_reemplazar : R.string.can_sinc_explicar)
                .setPositiveButton(R.string.can_sinc_empezar, (d, w) -> empezarSinc())
                .setNegativeButton(android.R.string.cancel, null).show());
    }

    // ---------- Marcar un verso ahí mismo ----------

    /**
     * El verso i no tiene tiempo (o se quiere corregir): suena la canción un poco antes
     * y el botón 🔁 pide dos toques, al empezar y al terminar. Luego repite o deja cantar.
     */
    private void iniciarMarcado(int i, int despues, boolean deNuevo) {
        if (!preparado || i < 0 || i >= lineas.size()) return;
        if (marcando > 0) cancelarMarcado();
        repetir = false;
        lineaRepetir = -1;
        fijarRepeticion(-1, -1);
        quitarFragmento();
        reiniciarCiclo();
        btnRepetir.setChecked(false);
        segmentoFin = -1;
        alFinSegmento = null;
        Canciones.Linea l = lineas.get(i);
        msAntes = l.ms;
        finAntes = l.fin;
        if (deNuevo) {
            l.ms = -1;
            l.fin = -1;
        }
        int antes = lineaSel;
        lineaSel = i;
        lineaMarca = i;
        trasMarcar = despues;
        marcadoEn = android.os.SystemClock.uptimeMillis();
        marcando = l.ms >= 0 ? 2 : 1;
        btnRepetir.setCheckable(false);
        actualizarMarcado();
        pintar(antes);
        pintar(i);
        desplazarA(i);
        if (l.ms >= 0) {
            arrancarEn(l.ms); // ya tiene inicio: solo falta el fin
        } else {
            mp.seekTo((int) Math.max(0, estimarInicio(i) - 2000));
            reproducir();
        }
    }

    /**
     * Dónde empieza (aprox.) un verso sin tiempo: entre los versos marcados más cercanos,
     * o repartiendo la canción en partes iguales si no hay ninguno.
     */
    private long estimarInicio(int i) {
        int n = lineas.size();
        long dur = preparado ? mp.getDuration() : 0;
        int a = -1, b = -1;
        for (int k = i - 1; k >= 0 && a < 0; k--) if (tiene(k)) a = k;
        for (int k = i + 1; k < n && b < 0; k++) if (tiene(k)) b = k;
        if (a >= 0 && b >= 0) {
            long ta = lineas.get(a).ms, tb = lineas.get(b).ms;
            return ta + (tb - ta) * (i - a) / (b - a);
        }
        if (a >= 0) {
            long ta = lineas.get(a).ms;
            long porVerso = Math.max(2000, (dur - ta) / Math.max(1, n - a));
            return ta + porVerso * (i - a);
        }
        if (b >= 0) {
            long tb = lineas.get(b).ms;
            long porVerso = Math.max(2000, tb / Math.max(1, b));
            return Math.max(0, tb - porVerso * (b - i));
        }
        return n > 0 ? dur * i / n : 0;
    }

    /** Último tiempo conocido antes del verso i (fin o inicio), 0 si ninguno. */
    private long referenciaAntes(int i) {
        long r = 0;
        for (int k = 0; k < i; k++) {
            Canciones.Linea l = lineas.get(k);
            if (l.ms >= 0) r = Math.max(r, l.fin > l.ms ? l.fin : l.ms);
        }
        return r;
    }

    private void marcarToque() {
        if (marcando == 0 || !preparado) return;
        // El mismo toque que abrió el marcado llega aquí también: se ignora (y un doble toque)
        if (android.os.SystemClock.uptimeMillis() - marcadoEn < 700) return;
        Canciones.Linea l = lineas.get(lineaMarca);
        long t = Math.max(0, mp.getCurrentPosition() - (long) (REACCION_MS * velocidad));
        if (marcando == 1) {
            l.ms = t;
            l.fin = -1;
            marcando = 2;
            actualizarMarcado();
            return;
        }
        if (t <= l.ms + 300) {
            Toast.makeText(this, R.string.can_marca_corta, Toast.LENGTH_SHORT).show();
            return;
        }
        l.fin = t;
        marcando = 0;
        btnRepetir.setCheckable(true);
        guardarTiempos();
        int i = lineaMarca;
        lineaMarca = -1;
        lineaActual = -2;
        actualizarMarcado();
        Toast.makeText(this, R.string.can_marca_lista, Toast.LENGTH_SHORT).show();
        lineaSel = i;
        if (trasMarcar == TRAS_REPETIR) {
            btnRepetir.setChecked(true); // empieza a repetirse
        } else if (trasMarcar == TRAS_SONAR) {
            sonarLinea(i, this::versoTerminado); // suena el verso una vez
        } else {
            pausar();
            mp.seekTo(l.ms, MediaPlayer.SEEK_CLOSEST);
            actualizarCantar();
        }
        pintarTodo();
    }

    private void cancelarMarcado() {
        if (marcando == 0) return;
        if (lineaMarca >= 0 && lineaMarca < lineas.size()) {
            lineas.get(lineaMarca).ms = msAntes;
            lineas.get(lineaMarca).fin = finAntes;
        }
        marcando = 0;
        int i = lineaMarca;
        lineaMarca = -1;
        btnRepetir.setCheckable(true);
        pausar();
        actualizarMarcado();
        pintar(i);
    }

    private void actualizarMarcado() {
        ((Button) findViewById(R.id.btnAnterior)).setText(marcando > 0 ? "« 5 s" : "⏮");
        ((Button) findViewById(R.id.btnSiguiente)).setText(marcando > 0 ? "5 s »" : "⏭");
        if (marcando == 0) {
            btnRepetir.setText(R.string.can_repetir);
            btnRepetir.setBackgroundTintList(tintRepetir);
        } else {
            btnRepetir.setText(marcando == 1 ? R.string.can_marcar_inicio : R.string.can_marcar_fin);
            btnRepetir.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                    getColor(R.color.practica_panel)));
        }
        aplicarPaso();
    }

    /** Guarda la letra con los tiempos actuales (versos con y sin tiempo). */
    private void guardarTiempos() {
        Canciones.Cancion k = Canciones.obtener(this, cancion.id);
        if (k != null) {
            Canciones.guardarLetra(this, k, Canciones.aLrc(lineas));
            Canciones.actualizar(this, k);
        }
        sinc = Canciones.tieneTiempos(lineas);
    }

    private void empezarSinc() {
        if (marcando > 0) cancelarMarcado();
        if (grabadora.grabando()) terminarGrabacion();
        sincronizando = true;
        sincIdx = 0;
        tiempos = new long[lineas.size()];
        repetir = false;
        btnRepetir.setChecked(false);
        segmentoFin = -1;
        alFinSegmento = null;
        findViewById(R.id.filaPasos).setVisibility(View.GONE);
        findViewById(R.id.filaControles).setVisibility(View.GONE);
        findViewById(R.id.filaSinc).setVisibility(View.VISIBLE);
        aplicarPaso();
        actualizarSinc();
        mp.seekTo(0);
        reproducir();
    }

    private void actualizarSinc() {
        int n = lineas.size();
        tvSincInfo.setText(getString(R.string.can_sinc_info, sincIdx, n));
        if (sincIdx < n) {
            btnSincTocar.setEnabled(true);
            btnSincTocar.setText(getString(R.string.can_sinc_tocar, lineas.get(sincIdx).texto));
        } else {
            btnSincTocar.setEnabled(false);
            btnSincTocar.setText(R.string.can_sinc_listo);
        }
        findViewById(R.id.btnSincGuardar).setEnabled(sincIdx == n);
        findViewById(R.id.btnSincSaltar).setEnabled(sincIdx < n);
        findViewById(R.id.btnSincDeshacer).setEnabled(sincIdx > 0);
        pintarTodo();
        desplazarA(Math.min(sincIdx, n - 1));
    }

    private void marcarSinc() {
        if (!sincronizando || sincIdx >= lineas.size() || !preparado) return;
        long t = Math.max(0, mp.getCurrentPosition() - (long) (REACCION_MS * velocidad));
        long previo = ultimoTiempo(sincIdx);
        if (previo >= 0) t = Math.max(t, previo + 1);
        tiempos[sincIdx++] = t;
        actualizarSinc();
    }

    /** Línea que no se canta (título, autor, [Chorus]…): se quita al guardar. */
    private void saltarSinc() {
        if (!sincronizando || sincIdx >= lineas.size()) return;
        tiempos[sincIdx++] = -1;
        actualizarSinc();
    }

    /** Último tiempo marcado antes de la línea i (-1 si ninguno). */
    private long ultimoTiempo(int i) {
        for (int k = i - 1; k >= 0; k--) if (tiempos[k] >= 0) return tiempos[k];
        return -1;
    }

    private static CharSequence tachado(String t) {
        SpannableString s = new SpannableString(t);
        s.setSpan(new android.text.style.StrikethroughSpan(), 0, t.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return s;
    }

    /** Vuelve una línea atrás y retrocede la canción para volver a marcarla. */
    private void deshacerSinc() {
        if (sincIdx == 0) return;
        sincIdx--;
        long t = tiempos[sincIdx] >= 0 ? tiempos[sincIdx] : ultimoTiempo(sincIdx);
        mp.seekTo((int) Math.max(0, t - 3000));
        actualizarSinc();
    }

    private void guardarSinc() {
        if (sincIdx < lineas.size()) return;
        // Quitar las líneas saltadas y reubicar lo guardado desde esta canción
        int n = lineas.size();
        int[] mapa = new int[n];
        List<Canciones.Linea> quedan = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            mapa[i] = quedan.size();
            if (tiempos[i] >= 0) {
                lineas.get(i).ms = tiempos[i];
                lineas.get(i).fin = -1;
                quedan.add(lineas.get(i));
            }
        }
        if (quedan.isEmpty()) {
            Toast.makeText(this, R.string.can_letra_vacia, Toast.LENGTH_LONG).show();
            return;
        }
        for (int i = 0; i < n; i++) mapa[i] = Math.min(mapa[i], quedan.size() - 1);
        boolean saltadas = quedan.size() < n;
        lineas.clear();
        lineas.addAll(quedan);
        if (saltadas) Vocabulario.reubicarCancion(this, docId(), mapa);
        Canciones.Cancion k = Canciones.obtener(this, cancion.id);
        if (k != null) {
            Canciones.guardarLetra(this, k, Canciones.aLrc(lineas));
            Canciones.actualizar(this, k);
        }
        sinc = true;
        revelada = new boolean[lineas.size()];
        lineaSel = -1;
        palIni = palFin = -1;
        if (saltadas) construirVistas();
        Toast.makeText(this, R.string.can_sinc_guardado, Toast.LENGTH_SHORT).show();
        salirSinc();
        if (repetirAlGuardar) btnRepetir.setChecked(true); // vuelve a lo que se estaba haciendo
        repetirAlGuardar = false;
    }

    private void salirSinc() {
        sincronizando = false;
        if (!sinc) repetirAlGuardar = false;
        pausar();
        findViewById(R.id.filaSinc).setVisibility(View.GONE);
        findViewById(R.id.filaPasos).setVisibility(View.VISIBLE);
        findViewById(R.id.filaControles).setVisibility(View.VISIBLE);
        lineaActual = -2;
        aplicarPaso();
        actualizarPosicion();
    }

    /** Colores según el modo (inglés: petróleo; español: terracota), como en el lector. */
    private void aplicarColoresModo() {
        int lectura = getColor(modoIngles ? R.color.modo_ingles_lectura : R.color.modo_es_lectura);
        int panel = getColor(modoIngles ? R.color.modo_ingles_panel : R.color.modo_es_panel);
        int borde = getColor(modoIngles ? R.color.modo_ingles_borde : R.color.modo_es_borde);
        int acento = getColor(modoIngles ? R.color.modo_ingles_acento : R.color.modo_es_acento);
        findViewById(R.id.raiz).setBackgroundColor(lectura);
        for (int id : new int[]{R.id.filaPasos, R.id.tvGuia, R.id.filaNiveles, R.id.filaTiempo, R.id.filaControles, R.id.panelDic}) {
            findViewById(id).setBackgroundColor(panel);
        }
        findViewById(R.id.lineaPanelDic).setBackgroundColor(borde);
        tvGuia.setTextColor(acento);
        ((TextView) findViewById(R.id.tvSinLetra)).setTextColor(acento);
        int[][] estados = {{android.R.attr.state_checked}, {}};
        swModo.setThumbTintList(new android.content.res.ColorStateList(estados, new int[]{0xFFFFFFFF, acento}));
        swModo.setTrackTintList(new android.content.res.ColorStateList(estados, new int[]{acento, borde}));
        swModo.setText(modoIngles ? R.string.modo_ingles : R.string.modo_espanol);
        swModo.setTextColor(acento);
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
