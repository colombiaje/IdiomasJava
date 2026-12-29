package com.colombiaje.idiomas;

import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.transition.TransitionManager;
import android.view.GestureDetector;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.button.MaterialButtonToggleGroup;


import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lector (fase 1): muestra el Timeo por párrafos.
 * - Tocar una palabra: se resalta y se pronuncia.
 * - Frase / Párrafo: se resalta el tramo y, mientras suena, se marca la
 *   cláusula que se está leyendo (y la palabra, si el motor de voz lo informa).
 * - Al volver a entrar queda resaltado lo último y la lista se ubica allí.
 */
public class LectorActivity extends AppCompatActivity {

    public static final String EXTRA_DOC = "doc";
    private static final String PREFS = "lector";
    // Claves por documento: <id>_parrafo, ... (para el Timeo: timeo_parrafo, como antes)
    private String docId = Biblioteca.ID_TIMEO;
    private String K_PARRAFO, K_INICIO, K_FIN, K_PALABRA_INI, K_PALABRA_FIN;
    private static final String K_VELOCIDAD = "velocidad"; // id del botón elegido

    private static final int COLOR_TRAMO = 0x40FFC107;    // frase/párrafo
    private static final int COLOR_PALABRA = 0x80FFC107;  // palabra elegida
    private static final int COLOR_CLAUSULA = 0x70FF9800; // cláusula que suena
    private static final int COLOR_LEYENDO = 0xC0FF9800;  // palabra que suena
    private static final int COLOR_MARCA = 0x8066BB6A;    // inicio de selección libre (verde)
    private static final int COLOR_HALLAZGO = 0x5542A5F5;  // coincidencias de búsqueda (azul claro)
    private static final int COLOR_HALLAZGO_ACTUAL = 0xB01E88E5; // coincidencia actual

    private final List<String> parrafos = new ArrayList<>();
    private LinearLayoutManager layoutManager;
    private ParrafoAdapter adapter;

    private TextToSpeech tts;
    private boolean ttsListo = false;

    private TextView tvPalabra;
    private TextView tvExplicacion;
    private TextView tvFuenteAudio;
    private boolean modoIngles;
    public static final String EXTRA_IR_PARRAFO = "ir_parrafo", EXTRA_IR_INI = "ir_ini", EXTRA_IR_FIN = "ir_fin";
    private String tituloDoc = "";
    private Button btnGuardarVoc;
    private androidx.appcompat.widget.SwitchCompat swModoIngles;
    // Practicar pronunciación (método §7.2): elegir → ① escuchar → ② grabarme → ③ comparar
    private static final int COLOR_GRABANDO = 0x66E53935;  // texto que se está grabando
    private Grabadora grabadora;
    private boolean practicando = false, grabandoTexto = false;
    private Runnable trasNativa;         // ③ Comparar: qué hacer al terminar la voz nativa
    private Runnable cuenta;             // cuenta regresiva 3·2·1 en curso
    private long inicioGrabacion;
    private TextView tvGuia, tvCrono;
    private final androidx.activity.result.ActivityResultLauncher<String> permisoMic =
            registerForActivityResult(new androidx.activity.result.contract.ActivityResultContracts
                    .RequestPermission(), si -> {
                if (si) grabarme();
                else Toast.makeText(this, R.string.grab_sin_permiso, Toast.LENGTH_LONG).show();
            });
    private android.widget.Button btnVerEspanol;
    private VozHumana vozHumana;
    private VozAzure vozAzure;
    private long azureVozDesde = 0; // tras un fallo, no se reintenta antes de esta hora
    private android.widget.ScrollView scrollExplicacion;
    private MaterialButtonToggleGroup grupoVelocidad;

    // Estado del resaltado (todo dentro del mismo párrafo)
    private int selParrafo = -1;
    private int palIni = -1, palFin = -1;       // palabra elegida
    private int tramoIni = -1, tramoFin = -1;   // frase o párrafo leído
    private int clIni = -1, clFin = -1;         // cláusula que suena ahora
    private int leyIni = -1, leyFin = -1;       // palabra que suena ahora
    // Selección libre: mantener pulsada la palabra inicial, luego tocar la final
    private int marcaParrafo = -1, marcaIni = -1, marcaFin = -1;
    private boolean tramoLibre = false;
    /** true solo si en esta visita el usuario cambió lo resaltado (evita pisar la posición del otro equipo). */
    private boolean posicionCambiada = false;

    // Búsqueda: coincidencias {párrafo, inicio, fin}
    private final List<int[]> hallazgos = new ArrayList<>();
    private int hallazgoActual = -1;
    private android.widget.EditText etBuscar;
    private TextView tvConteo;

    // Panel de consulta: bajo (inicial) o subido
    private boolean panelSubido = false;
    private int altoPanelBajo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_lector);
        aplicarMargenesDelSistema();
        prepararManija();
        prepararBuscador();

        tvPalabra = findViewById(R.id.tvPalabra);
        tvExplicacion = findViewById(R.id.tvExplicacion);
        Sonidos.activarEnlaces(tvExplicacion); // tocar /ipa/ abre Sonidos (sin quitar la selección de texto)
        tvFuenteAudio = findViewById(R.id.tvFuenteAudio);
        // Modo inglés (método): explicación en inglés y español oculto tras un toque
        android.content.SharedPreferences prefsModo = getSharedPreferences("lector_modo", MODE_PRIVATE);
        modoIngles = prefsModo.getBoolean("modo_ingles", false);
        btnVerEspanol = findViewById(R.id.btnVerEspanol);
        androidx.appcompat.widget.SwitchCompat swModo = findViewById(R.id.swModoIngles);
        swModoIngles = swModo;
        swModo.setChecked(modoIngles);
        aplicarColoresModo(swModo);
        swModo.setOnCheckedChangeListener((b, si) -> {
            modoIngles = si;
            prefsModo.edit().putBoolean("modo_ingles", si).apply();
            aplicarColoresModo(swModo);
            mostrarExplicacion();
        });
        btnVerEspanol.setOnClickListener(v -> {
            if (selParrafo < 0 || palIni < 0) return;
            String w = parrafos.get(selParrafo).substring(palIni, palFin);
            tvExplicacion.setText(Sonidos.enlazar(this, Diccionario.explicar(this, w, true, true)));
            btnVerEspanol.setVisibility(View.GONE);
        });
        vozHumana = new VozHumana(this);
        vozAzure = new VozAzure(this);
        findViewById(R.id.btnVoz).setOnClickListener(v -> PanelAzure.elegirVoz(this, () -> {
            azureVozDesde = 0;
            detener();
            pintarModoAzure();
        }));
        scrollExplicacion = findViewById(R.id.scrollExplicacion);
        // El diccionario se carga en segundo plano (varios MB)
        new Thread(() -> {
            Diccionario.cargar(getApplicationContext());
            runOnUiThread(this::mostrarExplicacion);
        }).start();
        grupoVelocidad = findViewById(R.id.grupoVelocidad);
        int vel = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(K_VELOCIDAD, 2);
        grupoVelocidad.check(vel == 0 ? R.id.btnLento : vel == 1 ? R.id.btnMedio : R.id.btnNormal);
        findViewById(R.id.btnSalir).setOnClickListener(v -> finish());
        Button btnPalabra = findViewById(R.id.btnPalabra);
        Button btnFrase = findViewById(R.id.btnFrase);
        Button btnParrafo = findViewById(R.id.btnParrafo);
        Button btnDetener = findViewById(R.id.btnDetener);

        btnPalabra.setOnClickListener(v -> leerPalabra());
        btnFrase.setOnClickListener(v -> {
            leerFrase();
            actualizarBotonGuardar();
        });
        btnParrafo.setOnClickListener(v -> {
            leerParrafo();
            actualizarBotonGuardar();
        });
        btnDetener.setOnClickListener(v -> detener());

        btnGuardarVoc = findViewById(R.id.btnGuardarVoc);
        btnGuardarVoc.setOnClickListener(v -> guardarVocabulario());
        grabadora = new Grabadora(this);
        grabadora.limpiarAntiguas(); // las de la build 29 pudieron grabar la voz de la app
        tvGuia = findViewById(R.id.tvGuia);
        tvCrono = findViewById(R.id.tvCrono);
        findViewById(R.id.btnPracticar).setOnClickListener(v -> entrarPractica());
        findViewById(R.id.btnSalirPractica).setOnClickListener(v -> salirPractica());
        ((com.google.android.material.button.MaterialButtonToggleGroup) findViewById(R.id.grupoUnidad))
                .addOnButtonCheckedListener((g, id, marcado) -> {
                    if (marcado && practicando && !grabandoTexto) {
                        detener();
                        aplicarUnidadPractica();
                    }
                });
        findViewById(R.id.btnEscuchar).setOnClickListener(v ->
                Limites.primeraVez(this, idVoz(), this::escucharNativa));
        findViewById(R.id.btnGrabarme).setOnClickListener(v -> {
            if (androidx.core.content.ContextCompat.checkSelfPermission(this,
                    android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED) grabarme();
            else permisoMic.launch(android.Manifest.permission.RECORD_AUDIO);
        });
        // Un margen al final: si no, se pierde la última consonante
        findViewById(R.id.btnTermine).setOnClickListener(v ->
                manejador.postDelayed(this::terminarGrabacion, 300));
        findViewById(R.id.btnCompararPaso).setOnClickListener(v ->
                Limites.primeraVez(this, "comparar", this::comparar));
        findViewById(R.id.btnEvaluar).setOnClickListener(v -> evaluar());
        findViewById(R.id.btnModoAzure).setOnClickListener(v -> cambiarModoAzure());
        findViewById(R.id.btnConsumo).setOnClickListener(v -> PanelAzure.consumo(this, this::pintarModoAzure));
        findViewById(R.id.btnLimites).setOnClickListener(v -> Limites.mostrar(this, "evaluar", "comparar", idVoz()));
        pintarModoAzure();
        findViewById(R.id.btnOirme).setOnClickListener(v -> oirme());

        cargarTexto();

        RecyclerView lista = findViewById(R.id.listaParrafos);
        layoutManager = new LinearLayoutManager(this);
        lista.setLayoutManager(layoutManager);
        adapter = new ParrafoAdapter();
        lista.setAdapter(adapter);

        abrirEnPosicion();
        iniciarVoz();
    }

    // ---- Texto ----

    private void cargarTexto() {
        String id = getIntent().getStringExtra(EXTRA_DOC);
        if (id != null) docId = id;
        K_PARRAFO = docId + "_parrafo";
        K_INICIO = docId + "_inicio";
        K_FIN = docId + "_fin";
        K_PALABRA_INI = docId + "_palabra_ini";
        K_PALABRA_FIN = docId + "_palabra_fin";
        try {
            Biblioteca.Documento d = Biblioteca.cargar(this, docId);
            parrafos.addAll(d.parrafos);
            tituloDoc = d.titulo;
            TextView tit = findViewById(R.id.tvTituloObra);
            tit.setText(d.autor == null || d.autor.isEmpty() ? d.titulo : d.titulo + " (" + d.autor + ")");
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.error_texto, e.getMessage()),
                    Toast.LENGTH_LONG).show();
        }
    }

    /**
     * Frase = tramo entre signos que cierran una idea: . ? ! ; :
     * (en Jowett muchas oraciones ocupan un párrafo entero unidas por ';').
     */
    private static int[] rangoFrase(String t, int offset) {
        int ini = offset;
        while (ini > 0 && !esCorte(t, ini - 1)) ini--;
        int fin = offset;
        while (fin < t.length() && !esCorte(t, fin)) fin++;
        if (fin < t.length()) fin++; // incluye el signo
        while (ini < fin && Character.isWhitespace(t.charAt(ini))) ini++;
        while (fin > ini && Character.isWhitespace(t.charAt(fin - 1))) fin--;
        return new int[]{ini, fin};
    }

    private static boolean esCorte(String t, int i) {
        char c = t.charAt(i);
        if (c == ';' || c == '?' || c == '!') return true;
        if (c == '.' || c == ':') {
            // Solo si sigue espacio o fin de texto
            return i + 1 >= t.length() || Character.isWhitespace(t.charAt(i + 1));
        }
        return false;
    }

    // ---- Acciones ----

    private void seleccionarPalabra(int parrafo, int inicio, int fin) {
        if (grabandoTexto || cuenta != null) return; // mientras se graba no cambia el texto
        marcarCambio();
        int anterior = selParrafo;
        selParrafo = parrafo;
        palIni = inicio;
        palFin = fin;
        tramoIni = tramoFin = -1;
        tramoLibre = false;
        leyIni = leyFin = -1;
        tvPalabra.setText(parrafos.get(parrafo).substring(inicio, fin));
        mostrarExplicacion();
        if (anterior >= 0 && anterior != parrafo) adapter.notifyItemChanged(anterior);
        adapter.notifyItemChanged(parrafo);
        if (practicando) {
            aplicarUnidadPractica(); // en práctica, tocar el texto solo elige, sin sonido
            return;
        }
        leerPalabra();
    }

    // ---- Guardar para repasar (método §7.3) ----

    /** Frase resaltada (no el párrafo entero, máx. 150 car.) o, si no, la palabra tocada. */
    private int[] textoAGuardar() {
        if (selParrafo < 0 || palIni < 0) return null;
        int len = parrafos.get(selParrafo).length();
        if (tramoIni >= 0 && tramoFin <= len && tramoFin - tramoIni < len && tramoFin - tramoIni <= 150
                && !(tramoIni == palIni && tramoFin == palFin)) {
            return new int[]{tramoIni, tramoFin, 1};
        }
        return new int[]{palIni, palFin, 0};
    }

    private void actualizarBotonGuardar() {
        int[] r = textoAGuardar();
        if (btnGuardarVoc == null || r == null) return;
        String t = parrafos.get(selParrafo).substring(r[0], r[1]);
        btnGuardarVoc.setText(Vocabulario.existe(this, t) ? R.string.voc_guardada : R.string.voc_guardar);
    }

    private void guardarVocabulario() {
        int[] r = textoAGuardar();
        if (r == null) {
            Toast.makeText(this, R.string.toque_palabra, Toast.LENGTH_SHORT).show();
            return;
        }
        String par = parrafos.get(selParrafo);
        String t = par.substring(r[0], r[1]).trim();
        if (Vocabulario.existe(this, t)) {
            new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setMessage(getString(R.string.voc_quitar, t))
                    .setPositiveButton(R.string.voc_quitar_si, (d, w) -> {
                        Vocabulario.borrar(this, t);
                        actualizarBotonGuardar();
                    })
                    .setNegativeButton(android.R.string.cancel, null).show();
            return;
        }
        // Contexto: la oración; si es muy larga, el trozo de práctica con sus vecinos
        int[] o = rangoFrase(par, r[0]);
        if (o[1] - o[0] > 220) {
            int[] u = rangoClausula(par, r[0]);
            int[] antes = u[0] > o[0] ? rangoClausula(par, Math.max(o[0], u[0] - 2)) : u;
            int[] despues = u[1] < o[1] ? rangoClausula(par, Math.min(o[1] - 1, u[1] + 1)) : u;
            o = new int[]{Math.min(antes[0], u[0]), Math.max(despues[1], u[1])};
        }
        if (r[0] < o[0] || r[1] > o[1]) o = new int[]{Math.min(o[0], r[0]), Math.max(o[1], r[1])};
        String def = r[2] == 0 && Diccionario.listo() ? Diccionario.definicion(t) : null;
        Vocabulario.guardar(this, t, r[2] == 1, par.substring(o[0], o[1]).trim(), def,
                docId, tituloDoc, selParrafo, r[0]);
        actualizarBotonGuardar();
        Toast.makeText(this, getString(R.string.voc_guardado_palabra, t), Toast.LENGTH_SHORT).show();
    }

    private void mostrarExplicacion() {
        if (selParrafo < 0 || palIni < 0) return;
        actualizarBotonGuardar();
        String w = parrafos.get(selParrafo).substring(palIni, palFin);
        tvExplicacion.setText(Sonidos.enlazar(this, Diccionario.explicar(this, w, modoIngles, !modoIngles)));
        actualizarBotonEspanol(w);
        scrollExplicacion.scrollTo(0, 0);
        if (Diccionario.listo() && Diccionario.necesitaConsulta(w)) {
            // No está en el equipo: se busca en Wiktionary y se muestra al llegar
            final int p = selParrafo, a = palIni, b = palFin;
            new Thread(() -> {
                Diccionario.EnLinea r = Diccionario.consultarEnLinea(w);
                runOnUiThread(() -> {
                    if (isFinishing() || r == Diccionario.EnLinea.EN_CURSO) return;
                    if (selParrafo != p || palIni != a || palFin != b) return; // ya tocó otra
                    if (r == Diccionario.EnLinea.SIN_RED) {
                        tvExplicacion.setText(R.string.dic_sin_red);
                    } else {
                        tvExplicacion.setText(Sonidos.enlazar(this, Diccionario.explicar(this, w, modoIngles, !modoIngles)));
                        actualizarBotonEspanol(w);
                    }
                    scrollExplicacion.scrollTo(0, 0);
                });
            }).start();
        }
    }

    /** Fondo de la lectura, del panel e interruptor según el modo (inglés: petróleo; español: terracota). */
    private void aplicarColoresModo(androidx.appcompat.widget.SwitchCompat sw) {
        boolean azure = Azure.activado(this) && Azure.hayClave(this); // en Practicar: lila encendido, durazno apagado
        int lectura = getColor(practicando ? (azure ? R.color.practica_azure_lectura : R.color.practica_lectura)
                : modoIngles ? R.color.modo_ingles_lectura : R.color.modo_es_lectura);
        int panel = getColor(practicando ? (azure ? R.color.practica_azure_panel : R.color.practica_panel)
                : modoIngles ? R.color.modo_ingles_panel : R.color.modo_es_panel);
        int borde = getColor(practicando ? (azure ? R.color.practica_azure_borde : R.color.practica_borde)
                : modoIngles ? R.color.modo_ingles_borde : R.color.modo_es_borde);
        int acento = getColor(modoIngles ? R.color.modo_ingles_acento : R.color.modo_es_acento);
        findViewById(R.id.listaParrafos).setBackgroundColor(lectura);
        findViewById(R.id.raiz).setBackgroundColor(lectura);
        View vPanel = findViewById(R.id.panel);
        android.graphics.drawable.Drawable fondo = vPanel.getBackground();
        if (fondo instanceof android.graphics.drawable.LayerDrawable) {
            android.graphics.drawable.LayerDrawable capas =
                    (android.graphics.drawable.LayerDrawable) fondo.mutate();
            android.graphics.drawable.Drawable b0 = capas.getDrawable(0);
            android.graphics.drawable.Drawable b1 = capas.getDrawable(1);
            if (b0 instanceof android.graphics.drawable.GradientDrawable) {
                ((android.graphics.drawable.GradientDrawable) b0.mutate()).setColor(borde);
            }
            if (b1 instanceof android.graphics.drawable.GradientDrawable) {
                ((android.graphics.drawable.GradientDrawable) b1.mutate()).setColor(panel);
            }
            vPanel.invalidate();
        }
        int[][] estados = {{android.R.attr.state_checked}, {}};
        sw.setThumbTintList(new android.content.res.ColorStateList(estados, new int[]{0xFFFFFFFF, acento}));
        sw.setTrackTintList(new android.content.res.ColorStateList(estados, new int[]{acento, borde}));
        sw.setText(modoIngles ? R.string.modo_ingles : R.string.modo_espanol);
        sw.setTextColor(acento);
        btnVerEspanol.setTextColor(acento);
    }

    private void actualizarBotonEspanol(String w) {
        btnVerEspanol.setVisibility(modoIngles && Diccionario.listo() && Diccionario.tieneEspanol(w)
                ? View.VISIBLE : View.GONE);
    }

    private boolean haySeleccion() {
        if (selParrafo < 0 || palIni < 0) {
            Toast.makeText(this, R.string.toque_palabra, Toast.LENGTH_SHORT).show();
            return false;
        }
        return true;
    }

    private void leerPalabra() {
        if (!haySeleccion()) return;
        tramoIni = tramoFin = -1;
        tramoLibre = false;
        adapter.notifyItemChanged(selParrafo);
        final int p = selParrafo, a = palIni, b = palFin;
        String[] audio = Azure.grabacion(this, parrafos.get(p).substring(a, b));
        if (audio == null) {
            tvFuenteAudio.setText(Azure.vozEnPalabras(this) ? R.string.audio_android_frase : R.string.audio_sintetico);
            hablar(p, a, b);
            return;
        }
        if (tts != null) tts.stop();
        vozAzure.detener();
        tvFuenteAudio.setText(getString(R.string.audio_cargando, audio[0]));
        vozHumana.reproducir(audio[1], velocidadHumana(), ok -> {
            if (ok) {
                tvFuenteAudio.setText(getString(R.string.audio_humano, audio[0]));
            } else {
                tvFuenteAudio.setText(R.string.audio_sin_red);
                hablar(p, a, b);
            }
        });
    }

    /** Grabación humana: se reproduce más lenta sin cambiar el tono. */
    private float velocidadHumana() {
        int id = grupoVelocidad.getCheckedButtonId();
        if (id == R.id.btnLento) return 0.5f;
        if (id == R.id.btnMedio) return 0.75f;
        return 1.0f;
    }

    private void leerFrase() {
        if (!haySeleccion()) return;
        marcarCambio();
        if (tramoLibre && tramoIni >= 0) {
            adapter.notifyItemChanged(selParrafo);
            hablar(selParrafo, tramoIni, tramoFin);
            return;
        }
        int[] r = rangoFrase(parrafos.get(selParrafo), palIni);
        tramoIni = r[0];
        tramoFin = r[1];
        adapter.notifyItemChanged(selParrafo);
        hablar(selParrafo, tramoIni, tramoFin);
    }

    private void leerParrafo() {
        if (!haySeleccion()) return;
        marcarCambio();
        tramoLibre = false;
        tramoIni = 0;
        tramoFin = parrafos.get(selParrafo).length();
        adapter.notifyItemChanged(selParrafo);
        hablar(selParrafo, tramoIni, tramoFin);
    }

    private void detener() {
        trasNativa = null;
        if (tts != null) tts.stop();
        if (vozAzure != null) vozAzure.detener();
        if (vozHumana != null) vozHumana.detener();
        if (grabadora != null) grabadora.detenerReproduccion();
        limpiarLectura();
    }

    // ---- Practicar pronunciación (método §7.2) ----

    private void entrarPractica() {
        if (!haySeleccion()) return;
        detener();
        practicando = true;
        aplicarColoresModo(swModoIngles);
        findViewById(R.id.filaPracticar).setVisibility(View.GONE);
        findViewById(R.id.filaLectura).setVisibility(View.GONE);
        findViewById(R.id.contPractica).setVisibility(View.VISIBLE);
        aplicarUnidadPractica();
    }

    /** En Frase o Párrafo el diccionario no aplica: se oculta para ver más texto. */
    private void mostrarDiccionarioEnPractica(boolean si) {
        int v = si ? View.VISIBLE : View.GONE;
        scrollExplicacion.setVisibility(v);
        ((View) tvFuenteAudio.getParent()).setVisibility(v);
        if (!si) btnVerEspanol.setVisibility(View.GONE);
    }

    private boolean practicaPalabra() {
        return ((com.google.android.material.button.MaterialButtonToggleGroup)
                findViewById(R.id.grupoUnidad)).getCheckedButtonId() == R.id.btnUnidadPalabra;
    }

    /**
     * Frase para practicar, de una extensión manejable (unos 20-55 caracteres,
     * 4 a 10 palabras): la frase normal se parte en comas, punto y coma, dos
     * puntos y rayas; los trozos aún largos, antes de una conjunción o relativo
     * (and, but, or, that, which, who…); los trozos muy cortos se unen al vecino.
     */
    private static final int PRACTICA_MAX = 55, PRACTICA_MIN = 20;
    private static final java.util.regex.Pattern CONECTOR = java.util.regex.Pattern.compile(
            "\\s(?=(and|but|or|nor|that|which|who|whom|whose|when|where|while|because|for|so|yet|if|as|though|although|without|with)\\s)",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    /** Si no hay conector y el trozo pasa de 75 caracteres: antes de una preposición o un espacio. */
    private static final java.util.regex.Pattern PREPOSICION = java.util.regex.Pattern.compile(
            "\\s(?=(of|in|to|from|on|at|by|into|upon|over|under|among|through|about|after|before|against|between)\\s)",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    private static final java.util.regex.Pattern ESPACIO = java.util.regex.Pattern.compile("\\s");

    private static int[] rangoClausula(String t, int offset) {
        int[] f = rangoFrase(t, offset);
        List<int[]> trozos = new ArrayList<>();
        int a = f[0];
        for (int i = f[0]; i < f[1]; i++) {
            char c = t.charAt(i);
            if ((c == ',' || c == ';' || c == ':' || c == '\u2014') && i + 1 < f[1]) {
                trozos.add(new int[]{a, i + 1});
                a = i + 1;
                while (a < f[1] && Character.isWhitespace(t.charAt(a))) a++;
                i = a - 1;
            }
        }
        if (a < f[1]) trozos.add(new int[]{a, f[1]});
        // Partir los trozos todavía largos antes de un conector, lo más cerca del medio
        List<int[]> cortos = new ArrayList<>();
        for (int[] tr : trozos) partirLargo(t, tr[0], tr[1], cortos);
        // Unir los muy cortos con el vecino si no se pasa del máximo
        List<int[]> unidos = new ArrayList<>();
        for (int[] tr : cortos) {
            int[] ult = unidos.isEmpty() ? null : unidos.get(unidos.size() - 1);
            boolean corto = ult != null && (ult[1] - ult[0] < PRACTICA_MIN || tr[1] - tr[0] < PRACTICA_MIN);
            if (corto && tr[1] - ult[0] <= PRACTICA_MAX + 20) ult[1] = tr[1];
            else unidos.add(new int[]{tr[0], tr[1]});
        }
        for (int[] u : unidos) if (offset < u[1]) return u;
        return unidos.isEmpty() ? f : unidos.get(unidos.size() - 1);
    }

    /** Posición del patrón más cercana al medio, dejando al menos PRACTICA_MIN a cada lado. */
    private static int mejorCorte(java.util.regex.Pattern p, String t, int a, int b) {
        java.util.regex.Matcher m = p.matcher(t);
        m.region(a, b);
        int mejor = -1, medio = (a + b) / 2;
        while (m.find()) {
            int corte = m.start();
            if (corte - a < PRACTICA_MIN || b - corte < PRACTICA_MIN) continue;
            if (mejor < 0 || Math.abs(corte - medio) < Math.abs(mejor - medio)) mejor = corte;
        }
        return mejor;
    }

    private static void partirLargo(String t, int a, int b, List<int[]> out) {
        if (b - a <= PRACTICA_MAX) {
            out.add(new int[]{a, b});
            return;
        }
        int mejor = mejorCorte(CONECTOR, t, a, b);
        if (mejor < 0 && b - a > 75) mejor = mejorCorte(PREPOSICION, t, a, b);
        if (mejor < 0 && b - a > 75) mejor = mejorCorte(ESPACIO, t, a, b);
        if (mejor < 0) {
            out.add(new int[]{a, b}); // sin conector útil: se deja entero
            return;
        }
        int sig = mejor;
        while (sig < b && Character.isWhitespace(t.charAt(sig))) sig++;
        partirLargo(t, a, mejor, out);
        partirLargo(t, sig, b, out);
    }

    private void salirPractica() {
        cancelarCuenta();
        if (grabandoTexto) terminarGrabacion();
        detener();
        practicando = false;
        aplicarColoresModo(swModoIngles);
        mostrarDiccionarioEnPractica(true);
        mostrarExplicacion();
        findViewById(R.id.contPractica).setVisibility(View.GONE);
        findViewById(R.id.filaLectura).setVisibility(View.VISIBLE);
        findViewById(R.id.filaPracticar).setVisibility(View.VISIBLE);
        tramoIni = tramoFin = -1;
        if (selParrafo >= 0) adapter.notifyItemChanged(selParrafo);
    }

    /** Resalta la frase o el párrafo elegido (sin sonido) y prepara los pasos. */
    private void aplicarUnidadPractica() {
        if (selParrafo < 0 || palIni < 0) return;
        int unidad = ((com.google.android.material.button.MaterialButtonToggleGroup)
                findViewById(R.id.grupoUnidad)).getCheckedButtonId();
        String t = parrafos.get(selParrafo);
        tramoLibre = false;
        if (unidad == R.id.btnUnidadParrafo) {
            tramoIni = 0;
            tramoFin = t.length();
        } else if (unidad == R.id.btnUnidadPalabra) {
            tramoIni = palIni;
            tramoFin = palFin;
        } else {
            int[] r = rangoClausula(t, palIni);
            tramoIni = r[0];
            tramoFin = r[1];
        }
        boolean palabra = unidad == R.id.btnUnidadPalabra;
        mostrarDiccionarioEnPractica(palabra);
        if (palabra) mostrarExplicacion();
        adapter.notifyItemChanged(selParrafo);
        actualizarPasos();
        actualizarBotonGuardar();
    }

    private java.io.File archivoPractica() {
        return grabadora.archivo(docId, selParrafo, tramoIni, tramoFin);
    }

    private void actualizarPasos() {
        java.io.File f = archivoPractica();
        boolean hay = f.exists();
        findViewById(R.id.btnCompararPaso).setEnabled(hay);
        findViewById(R.id.btnOirme).setEnabled(hay);
        findViewById(R.id.btnEvaluar).setEnabled(hay && !evaluando);
        tvGuia.setText(hay ? getString(R.string.guia_ya_grabada, Grabadora.segundos(f))
                : getString(R.string.guia_inicio));
    }

    /** Si el texto elegido se perdió, lo vuelve a elegir; false (con aviso) si no hay palabra tocada. */
    private boolean hayTramo() {
        if (tramoIni < 0) aplicarUnidadPractica();
        if (tramoIni < 0) tvGuia.setText(R.string.guia_sin_texto);
        return tramoIni >= 0;
    }

    private void escucharNativa() {
        if (!hayTramo()) return;
        detener();
        tvGuia.setText(R.string.guia_escuchando);
        sonarNativa(this::actualizarPasos);
    }

    /** Voz nativa del texto elegido: en Palabra, la grabación humana si existe; si no, TTS. */
    private void sonarNativa(Runnable despues) {
        final int p = selParrafo, a = tramoIni, b = tramoFin;
        String[] audio = practicaPalabra() ? Azure.grabacion(this, parrafos.get(p).substring(a, b)) : null;
        if (audio == null) {
            hablar(p, a, b);
            trasNativa = despues;
            return;
        }
        tvFuenteAudio.setText(getString(R.string.audio_cargando, audio[0]));
        vozHumana.reproducir(audio[1], velocidadHumana(), ok -> {
            if (ok) {
                tvFuenteAudio.setText(getString(R.string.audio_humano, audio[0]));
            } else {
                tvFuenteAudio.setText(R.string.audio_sin_red);
                hablar(p, a, b);
                trasNativa = despues;
            }
        }, despues);
    }

    /** ② Detiene toda voz, cuenta 3·2·1 y entonces graba (para no perder el comienzo). */
    private void grabarme() {
        if (!practicando || grabandoTexto || cuenta != null || evaluando || !hayTramo()) return;
        detener();
        fijarBotonesPractica(false);
        grabadora.preparar(archivoPractica(), () -> runOnUiThread(this::terminarGrabacion));
        // Palabra: evento corto, cuenta breve (1, 0,5 s); frase y párrafo: 3·2·1 cada 0,6 s
        final boolean palabra = practicaPalabra();
        final int[] n = {palabra ? 1 : 3};
        cuenta = new Runnable() {
            @Override
            public void run() {
                if (n[0] > 0) {
                    tvGuia.setText(getString(R.string.guia_cuenta, n[0]));
                    n[0]--;
                    manejador.postDelayed(this, palabra ? 500 : 600);
                    return;
                }
                cuenta = null;
                empezarGrabacionPractica();
            }
        };
        cuenta.run();
    }

    private void cancelarCuenta() {
        if (cuenta != null) {
            manejador.removeCallbacks(cuenta);
            grabadora.descartar();
            cuenta = null;
            fijarBotonesPractica(true);
            if (practicando) actualizarPasos();
        }
    }

    private void empezarGrabacionPractica() {
        if (!grabadora.empezarPreparado()) {
            fijarBotonesPractica(true);
            Toast.makeText(this, R.string.grab_error, Toast.LENGTH_SHORT).show();
            actualizarPasos();
            return;
        }
        grabandoTexto = true;
        inicioGrabacion = System.currentTimeMillis();
        findViewById(R.id.filaPasos).setVisibility(View.GONE);
        findViewById(R.id.filaGrabando).setVisibility(View.VISIBLE);
        tvGuia.setText(practicaPalabra() ? R.string.guia_grabando_palabra : R.string.guia_grabando);
        adapter.notifyItemChanged(selParrafo);
        getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        cronometro.run();
        // Palabra: se detiene sola cuando la voz termina (también se puede tocar ■ Terminé antes)
        if (practicaPalabra()) {
            nivelMin = Integer.MAX_VALUE;
            nivelMax = 0;
            ultimaVoz = 0;
            grabadora.nivel(); // la primera lectura solo inicia la medida
            manejador.postDelayed(paradaPalabra, 100);
        }
    }

    private static final int SILENCIO_FINAL_MS = 1000, SIN_VOZ_MS = 5000, MAX_PALABRA_MS = 8000;
    private int nivelMin, nivelMax;
    private long ultimaVoz; // última vez que se oyó voz (0 = todavía no)

    /**
     * Antes se cortaba siempre a los 2,5 s, aunque la palabra no hubiera terminado. Ahora: 1 s de
     * silencio después de la voz; 5 s si no se oye nada; 8 s como máximo (ruido constante).
     */
    private final Runnable paradaPalabra = new Runnable() {
        @Override
        public void run() {
            if (!grabandoTexto) return;
            long ahora = System.currentTimeMillis(), va = ahora - inicioGrabacion;
            int n = grabadora.nivel();
            if (n > 0) nivelMin = Math.min(nivelMin, n);
            nivelMax = Math.max(nivelMax, n);
            int fondo = nivelMin == Integer.MAX_VALUE ? 0 : Math.min(nivelMin, 2000);
            if (n > Math.max(500, Math.max(fondo * 3, nivelMax / 12))) ultimaVoz = ahora;
            if (va >= MAX_PALABRA_MS || (ultimaVoz > 0 ? ahora - ultimaVoz >= SILENCIO_FINAL_MS : va >= SIN_VOZ_MS)) {
                terminarGrabacion();
                return;
            }
            manejador.postDelayed(this, 100);
        }
    };

    private final Runnable cronometro = new Runnable() {
        @Override
        public void run() {
            if (!grabandoTexto) return;
            long s = (System.currentTimeMillis() - inicioGrabacion) / 1000;
            tvCrono.setText(String.format(Locale.ROOT, "● %d:%02d", s / 60, s % 60));
            manejador.postDelayed(this, 500);
        }
    };

    private void terminarGrabacion() {
        if (!grabandoTexto) return;
        long dur = System.currentTimeMillis() - inicioGrabacion;
        if (dur < 1000) { // una palabra corta: se graba al menos 1 s para que quede válida
            manejador.postDelayed(this::terminarGrabacion, 1000 - dur);
            return;
        }
        grabandoTexto = false;
        manejador.removeCallbacks(cronometro);
        manejador.removeCallbacks(paradaPalabra);
        boolean ok = grabadora.parar();
        getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        findViewById(R.id.filaGrabando).setVisibility(View.GONE);
        findViewById(R.id.filaPasos).setVisibility(View.VISIBLE);
        fijarBotonesPractica(true);
        if (selParrafo >= 0) adapter.notifyItemChanged(selParrafo);
        actualizarPasos();
        if (ok) tvGuia.setText(R.string.guia_comparar);
        else Toast.makeText(this, R.string.grab_muy_corta, Toast.LENGTH_SHORT).show();
    }

    /** Mientras cuenta o graba, no se puede cambiar de texto ni reproducir nada. */
    private void fijarBotonesPractica(boolean activos) {
        for (int id : new int[]{R.id.btnEscuchar, R.id.btnGrabarme, R.id.btnUnidadFrase,
                R.id.btnUnidadParrafo, R.id.btnUnidadPalabra, R.id.btnSalirPractica}) {
            findViewById(id).setEnabled(activos);
        }
        if (!activos) {
            findViewById(R.id.btnCompararPaso).setEnabled(false);
            findViewById(R.id.btnOirme).setEnabled(false);
            findViewById(R.id.btnEvaluar).setEnabled(false);
        }
    }

    /** ③ Voz nativa, pausa breve y luego mi voz. */
    private void comparar() {
        if (grabandoTexto || !hayTramo()) return;
        java.io.File f = archivoPractica();
        if (!f.exists()) return;
        detener();
        tvGuia.setText(R.string.guia_comparando);
        sonarNativa(() -> manejador.postDelayed(() -> {
            if (!practicando || cuenta != null || grabandoTexto) return; // ya empezó a grabar otra vez
            tvGuia.setText(R.string.guia_tu_voz);
            grabadora.reproducir(f, this::actualizarPasos);
        }, 700));
    }

    private void oirme() {
        java.io.File f = archivoPractica();
        if (!f.exists() || grabandoTexto) return;
        detener();
        tvGuia.setText(R.string.guia_tu_voz);
        grabadora.reproducir(f, this::actualizarPasos);
    }

    // ---- ④ Evaluar con Azure (adición: lo demás funciona igual sin él) ----

    private boolean evaluando = false;

    /** Voz modelo que suena en ① según lo elegido (para mostrar sus límites). */
    private String idVoz() {
        if (!practicaPalabra()) return Azure.hablaAzure(this) ? "voz_azure" : "voz_android";
        String sintetica = Azure.hablaAzure(this) ? "voz_azure" : "voz_android";
        if (selParrafo < 0 || tramoIni < 0) return sintetica;
        return Azure.grabacion(this, parrafos.get(selParrafo).substring(tramoIni, tramoFin)) != null
                ? "voz_humana" : sintetica;
    }

    private void pintarModoAzure() {
        boolean con = Azure.activado(this) && Azure.hayClave(this);
        PanelAzure.pintarInterruptor(this, findViewById(R.id.btnModoAzure), false);
        if (practicando) aplicarColoresModo(swModoIngles);
        findViewById(R.id.btnEvaluar).setAlpha(con ? 1f : 0.5f);
        ((Button) findViewById(R.id.btnVoz)).setText(getString(R.string.voz_boton,
                Azure.hablaAzure(this) ? Azure.nombreVoz(Azure.voz(this)) : "Android"));
    }

    private void cambiarModoAzure() {
        if (grabandoTexto || cuenta != null || evaluando) return;
        PanelAzure.cambiarInterruptor(this, false, () -> {
            azureVozDesde = 0;
            detener();
            pintarModoAzure();
        });
    }

    private void evaluar() {
        if (evaluando || grabandoTexto || cuenta != null || !hayTramo()) return;
        if (!Azure.hayClave(this)) {
            PanelAzure.pedirClave(this, this::pintarModoAzure);
            return;
        }
        if (!Azure.activado(this)) {
            PanelAzure.encenderParaEvaluar(this, false, () -> {
                pintarModoAzure();
                evaluar();
            });
            return;
        }
        SharedPreferences sp = getSharedPreferences("azure", MODE_PRIVATE);
        if (!sp.getBoolean("acepta_envio", false)) {
            Cerrar.en(new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(R.string.az_envio_titulo)
                    .setMessage(R.string.az_envio)
                    .setPositiveButton(R.string.az_envio_si, (d, w) -> {
                        sp.edit().putBoolean("acepta_envio", true).apply();
                        Limites.primeraVez(this, "evaluar", this::enviarAEvaluar);
                    })
                    .setNegativeButton(android.R.string.cancel, null).show());
            return;
        }
        Limites.primeraVez(this, "evaluar", this::enviarAEvaluar);
    }

    private void enviarAEvaluar() {
        java.io.File f = archivoPractica();
        if (evaluando || !f.exists()) return;
        detener();
        evaluando = true;
        findViewById(R.id.btnEvaluar).setEnabled(false);
        findViewById(R.id.btnGrabarme).setEnabled(false); // no reemplazar la grabación mientras se envía
        tvGuia.setText(R.string.az_evaluando);
        String texto = parrafos.get(selParrafo).substring(tramoIni, tramoFin)
                .replaceAll("[\\s\u2014]+", " ").trim();
        final boolean esPalabra = practicaPalabra();
        new Thread(() -> {
            Azure.Evaluacion e = null;
            Azure.Fallo fallo = null;
            try {
                e = Azure.evaluar(getApplicationContext(), f, texto, esPalabra);
            } catch (Azure.Fallo x) {
                fallo = x;
            }
            final Azure.Evaluacion ev = e;
            final Azure.Fallo fa = fallo;
            runOnUiThread(() -> {
                evaluando = false;
                if (isFinishing() || isDestroyed()) return;
                findViewById(R.id.btnGrabarme).setEnabled(true);
                avisarConsumo(false);
                if (!practicando) return;
                boolean mismo = f.equals(archivoPractica());
                actualizarPasos();
                if (fa != null) {
                    // Cuota de evaluar agotada: solo se detiene la evaluación; la voz tiene su propia cuota
                    String m = fa.detalle == null ? getString(fa.texto) : getString(fa.texto, fa.detalle);
                    if (mismo) tvGuia.setText(m);
                    else Toast.makeText(this, m, Toast.LENGTH_LONG).show();
                } else if (mismo) {
                    PanelAzure.resultado(this, ev, texto, esPalabra);
                }
            });
        }).start();
    }

    private void avisarConsumo(boolean voz) {
        int n = ConsumoAzure.avisoNuevo(this, voz);
        if (n > 0) {
            Cerrar.en(new androidx.appcompat.app.AlertDialog.Builder(this).setTitle(R.string.az_con_titulo)
                    .setMessage(getString(voz ? R.string.az_aviso_voz : R.string.az_aviso, n))
                    .setPositiveButton(R.string.lim_entendido, null).show());
        }
    }

    private void limpiarLectura() {
        leyIni = leyFin = -1;
        clIni = clFin = -1;
        if (selParrafo >= 0) adapter.notifyItemChanged(selParrafo);
    }

    // ---- Toques sobre el texto ----

    /** Límites de la palabra en la posición dada, o null si no hay letra. */
    private static int[] palabraEn(String t, int off) {
        if (off < 0 || off >= t.length()) return null;
        BreakIterator it = BreakIterator.getWordInstance(Locale.US);
        it.setText(t);
        int fin = it.following(off);
        int ini = it.previous();
        if (fin == BreakIterator.DONE) fin = t.length();
        if (ini == BreakIterator.DONE) ini = 0;
        return tieneLetra(t, ini, fin) ? new int[]{ini, fin} : null;
    }

    private void tocar(int parrafo, int off) {
        int[] w = palabraEn(parrafos.get(parrafo), off);
        if (w == null) return;
        if (marcaParrafo >= 0) {
            int mp = marcaParrafo;
            int a = Math.min(marcaIni, w[0]), b = Math.max(marcaFin, w[1]);
            marcaParrafo = marcaIni = marcaFin = -1;
            if (mp == parrafo) {
                selParrafo = parrafo;
                tramoIni = a;
                tramoFin = b;
                tramoLibre = true;
                marcarCambio();
                tvPalabra.setText(R.string.seleccion_libre);
                adapter.notifyItemChanged(parrafo);
                hablar(parrafo, a, b);
                return;
            }
            adapter.notifyItemChanged(mp);
            Toast.makeText(this, R.string.seleccion_mismo_parrafo, Toast.LENGTH_SHORT).show();
        }
        seleccionarPalabra(parrafo, w[0], w[1]);
    }

    private void mantenerPulsado(int parrafo, int off) {
        marcarCambio();
        int[] w = palabraEn(parrafos.get(parrafo), off);
        if (w == null) return;
        int anterior = selParrafo;
        marcaParrafo = parrafo;
        marcaIni = w[0];
        marcaFin = w[1];
        selParrafo = parrafo;
        palIni = w[0];
        palFin = w[1];
        tramoIni = tramoFin = -1;
        tramoLibre = false;
        tvPalabra.setText(parrafos.get(parrafo).substring(w[0], w[1]));
        mostrarExplicacion();
        if (anterior >= 0 && anterior != parrafo) adapter.notifyItemChanged(anterior);
        adapter.notifyItemChanged(parrafo);
        Toast.makeText(this, R.string.seleccion_inicio, Toast.LENGTH_SHORT).show();
    }

    // ---- Buscador ----

    private void prepararBuscador() {
        View barra = findViewById(R.id.barraBusqueda);
        etBuscar = findViewById(R.id.etBuscar);
        tvConteo = findViewById(R.id.tvConteo);
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);

        findViewById(R.id.btnBuscar).setOnClickListener(v -> {
            barra.setVisibility(View.VISIBLE);
            etBuscar.requestFocus();
            etBuscar.selectAll(); // lo que se escriba reemplaza la búsqueda anterior, no se le suma
            etBuscar.post(() -> imm.showSoftInput(etBuscar, 0));
        });
        findViewById(R.id.btnCerrarBusqueda).setOnClickListener(v -> {
            imm.hideSoftInputFromWindow(etBuscar.getWindowToken(), 0);
            etBuscar.setText("");
            barra.setVisibility(View.GONE);
        });
        findViewById(R.id.btnSiguiente).setOnClickListener(v -> irAHallazgo(hallazgoActual + 1));
        findViewById(R.id.btnAnterior).setOnClickListener(v -> irAHallazgo(hallazgoActual - 1));
        etBuscar.setOnEditorActionListener((v, actionId, ev) -> {
            imm.hideSoftInputFromWindow(etBuscar.getWindowToken(), 0);
            // Texto recién escrito: queda en el resultado que ya se ve; si se repite la tecla, el siguiente
            irAHallazgo(busquedaNueva ? hallazgoActual : hallazgoActual + 1);
            busquedaNueva = false;
            etBuscar.clearFocus(); // al volver a tocar el campo se selecciona todo
            return true;
        });
        etBuscar.setSelectAllOnFocus(true);
        etBuscar.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int d) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int d) { }
            @Override
            public void afterTextChanged(android.text.Editable e) {
                buscar(e.toString());
            }
        });
    }

    private boolean busquedaNueva = false;
    private int[] origenBusqueda; // {párrafo, letra} donde se estaba leyendo al empezar a escribir

    /** Primera letra visible de la lectura. */
    private int[] primeraVisible() {
        int p = Math.max(0, layoutManager.findFirstVisibleItemPosition());
        View v = layoutManager.findViewByPosition(p);
        if (!(v instanceof TextView) || ((TextView) v).getLayout() == null) return new int[]{p, 0};
        TextView tv = (TextView) v;
        android.text.Layout l = tv.getLayout();
        int y = Math.max(0, -tv.getTop() - tv.getTotalPaddingTop());
        return new int[]{p, l.getLineStart(l.getLineForVertical(y))};
    }

    /** Comillas y apóstrofos tipográficos como los del teclado (misma longitud). */
    private static String paraBuscar(String s) {
        return s.toLowerCase(Locale.ROOT).replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"');
    }

    /** Busca sin distinguir mayúsculas; marca todas y va a la primera desde donde se estaba leyendo. */
    private void buscar(String q) {
        java.util.Set<Integer> tocados = new java.util.HashSet<>();
        for (int[] h : hallazgos) tocados.add(h[0]);
        hallazgos.clear();
        hallazgoActual = -1;
        busquedaNueva = true;
        String b = paraBuscar(q.trim());
        if (b.length() < 2) origenBusqueda = null;
        else if (origenBusqueda == null) origenBusqueda = primeraVisible();
        if (b.length() >= 2) {
            for (int p = 0; p < parrafos.size(); p++) {
                String t = paraBuscar(parrafos.get(p));
                int i = t.indexOf(b);
                while (i >= 0) {
                    hallazgos.add(new int[]{p, i, i + b.length()});
                    tocados.add(p);
                    i = t.indexOf(b, i + b.length());
                }
            }
        }
        for (int p : tocados) adapter.notifyItemChanged(p);
        if (hallazgos.isEmpty()) {
            tvConteo.setText(b.length() >= 2 ? getString(R.string.buscar_sin_resultados) : "");
            return;
        }
        // Primera coincidencia desde donde se estaba leyendo (no desde donde llevó la letra anterior)
        int k = 0;
        while (k < hallazgos.size() && (hallazgos.get(k)[0] < origenBusqueda[0]
                || hallazgos.get(k)[0] == origenBusqueda[0] && hallazgos.get(k)[1] < origenBusqueda[1])) k++;
        irAHallazgo(k < hallazgos.size() ? k : 0);
    }

    private void irAHallazgo(int k) {
        if (hallazgos.isEmpty()) return;
        int n = hallazgos.size();
        k = ((k % n) + n) % n; // da la vuelta
        int anterior = hallazgoActual >= 0 && hallazgoActual < n ? hallazgos.get(hallazgoActual)[0] : -1;
        hallazgoActual = k;
        int p = hallazgos.get(k)[0];
        if (anterior >= 0 && anterior != p) adapter.notifyItemChanged(anterior);
        adapter.notifyItemChanged(p);
        tvConteo.setText(getString(R.string.buscar_conteo, k + 1, n));
        if (mostrarLetra(p, hallazgos.get(k)[1])) return;
        // El párrafo no está en pantalla: primero se trae y luego se baja hasta la palabra
        layoutManager.scrollToPositionWithOffset(p, 0);
        final int este = k;
        final View lista = findViewById(R.id.listaParrafos);
        lista.post(() -> {
            if (hallazgoActual == este && este < hallazgos.size() && hallazgos.get(este)[0] == p) {
                mostrarLetra(p, hallazgos.get(este)[1]);
            }
        });
    }

    /** Deja a la vista el renglón de esa letra (los párrafos pueden ser más largos que la pantalla). */
    private boolean mostrarLetra(int p, int letra) {
        View v = layoutManager.findViewByPosition(p);
        if (!(v instanceof TextView) || ((TextView) v).getLayout() == null) return false;
        TextView tv = (TextView) v;
        android.text.Layout l = tv.getLayout();
        int y = tv.getTotalPaddingTop() + l.getLineTop(l.getLineForOffset(Math.min(letra, l.getText().length())));
        int alto = findViewById(R.id.listaParrafos).getHeight();
        layoutManager.scrollToPositionWithOffset(p, alto / 4 - y);
        return true;
    }

    // ---- Pantalla: barras del sistema y panel ----

    /** El encabezado va detrás de la barra de estado y el panel detrás de la de navegación. */
    private void aplicarMargenesDelSistema() {
        View raiz = findViewById(R.id.raiz);
        View encabezado = findViewById(R.id.encabezado);
        View panel = findViewById(R.id.panel);
        int encTop = encabezado.getPaddingTop();
        int panelBottom = panel.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(raiz, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(b.left, 0, b.right, 0);
            encabezado.setPadding(encabezado.getPaddingLeft(), encTop + b.top,
                    encabezado.getPaddingRight(), encabezado.getPaddingBottom());
            panel.setPadding(panel.getPaddingLeft(), panel.getPaddingTop(),
                    panel.getPaddingRight(), panelBottom + b.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    /** Manija del panel: deslizar hacia arriba lo sube, hacia abajo lo baja; tocar alterna. */
    private void prepararManija() {
        View manija = findViewById(R.id.manija);
        altoPanelBajo = scrollAlto();
        final float[] y0 = new float[1];
        manija.setOnTouchListener((v, e) -> {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    y0[0] = e.getRawY();
                    return true;
                case MotionEvent.ACTION_UP:
                    float dy = e.getRawY() - y0[0];
                    float umbral = 24 * getResources().getDisplayMetrics().density;
                    if (dy < -umbral) subirPanel(true);
                    else if (dy > umbral) subirPanel(false);
                    else subirPanel(!panelSubido);
                    v.performClick();
                    return true;
                default:
                    return true;
            }
        });
    }

    private int scrollAlto() {
        View sv = findViewById(R.id.scrollExplicacion);
        return sv.getLayoutParams().height;
    }

    private void subirPanel(boolean subir) {
        if (subir == panelSubido) return;
        panelSubido = subir;
        View raiz = findViewById(R.id.raiz);
        ViewGroup.LayoutParams lp = scrollExplicacion.getLayoutParams();
        lp.height = subir ? (int) (raiz.getHeight() * 0.55f) : altoPanelBajo;
        TransitionManager.beginDelayedTransition((ViewGroup) raiz);
        scrollExplicacion.setLayoutParams(lp);
    }

    // ---- Voz ----

    /*
     * Velocidad. Medición de Jorge (build 10, mismo párrafo largo):
     * 0.3 → 40 s, 0.5 → 35 s, 1.0 → 23 s. El motor de voz no baja de cierto
     * ritmo aunque se le pida menos (0.3 debió dar ~77 s), así que para Lento
     * y Medio se agregan pausas en comas y cortes de frase. Normal se baja a 0.85
     * para un ritmo de diálogo.
     */
    private float velocidad() {
        int id = grupoVelocidad.getCheckedButtonId();
        if (id == R.id.btnLento) return 0.3f;
        if (id == R.id.btnMedio) return 0.55f;
        return 0.85f;
    }

    /** Silencio (ms) que se agrega después de cada coma o corte de frase. */
    private int pausaMs() {
        int id = grupoVelocidad.getCheckedButtonId();
        if (id == R.id.btnLento) return 700;
        if (id == R.id.btnMedio) return 300;
        return 0;
    }

    private int nivelVelocidad() {
        int id = grupoVelocidad.getCheckedButtonId();
        return id == R.id.btnLento ? 0 : id == R.id.btnMedio ? 1 : 2;
    }

    private void iniciarVoz() {
        tts = new TextToSpeech(this, status -> {
            if (status != TextToSpeech.SUCCESS) {
                Toast.makeText(this, R.string.voz_no_disponible, Toast.LENGTH_LONG).show();
                return;
            }
            int r = tts.setLanguage(Locale.US);
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                Toast.makeText(this, R.string.voz_falta_ingles, Toast.LENGTH_LONG).show();
                try {
                    startActivity(new Intent(TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA));
                } catch (Exception ignored) { }
                return;
            }
            tts.setOnUtteranceProgressListener(new Progreso());
            ttsListo = true;
        });
    }

    /**
     * Pronuncia el tramo [ini, fin) del párrafo, una cláusula por enunciado
     * (cortes en . ? ! ; :). Así se puede resaltar la cláusula que suena
     * (onStart, lo reportan todos los motores) y, si el motor lo informa,
     * también la palabra (onRangeStart).
     */
    private void hablar(int parrafo, int ini, int fin) {
        boolean esPalabra = esUnaPalabra(parrafo, ini, fin);
        if (Azure.hablaAzure(this) && System.currentTimeMillis() >= azureVozDesde) {
            hablarAzure(parrafo, ini, fin);
        } else {
            hablarAndroid(parrafo, ini, fin);
            if (!esPalabra && ttsListo) tvFuenteAudio.setText(R.string.audio_android_frase);
        }
    }

    /** Lo elegido es una sola palabra (una frase abierta desde Repaso también llega en palIni..palFin). */
    private boolean esUnaPalabra(int parrafo, int ini, int fin) {
        return ini == palIni && fin == palFin
                && !parrafos.get(parrafo).substring(ini, fin).trim().matches("(?s).*\\s.*");
    }

    /** Voz neuronal de Azure (frases, párrafos y palabras sin voz humana); si falla, sigue la de Android desde ese punto. */
    private void hablarAzure(int parrafo, int ini, int fin) {
        trasNativa = null;
        if (tts != null) tts.stop();
        vozHumana.detener();
        vozAzure.detener();
        leyIni = leyFin = -1;
        clIni = clFin = -1;
        final String texto = parrafos.get(parrafo);
        final List<int[]> trozos = trozosAzure(texto, ini, fin);
        final List<String> textos = new ArrayList<>();
        for (int[] t : trozos) textos.add(texto.substring(t[0], t[1]));
        if (textos.isEmpty()) return;
        if (!esUnaPalabra(parrafo, ini, fin)) { // con su coma o punto, Azure sabe cómo entonar el final
            int u = trozos.get(trozos.size() - 1)[1];
            if (u < texto.length() && ",;:.?!".indexOf(texto.charAt(u)) >= 0) {
                textos.set(textos.size() - 1, textos.get(textos.size() - 1) + texto.charAt(u));
            }
        }
        final String voz = Azure.voz(this);
        final int nivel = nivelVelocidad();
        // Palabra: un solo audio para las tres velocidades (la versión lenta de Azure cobraría 31 caracteres más)
        final boolean esPalabra = esUnaPalabra(parrafo, ini, fin);
        final int cambio = esPalabra || nivel == 2 ? 0 : nivel == 0 ? -40 : -20;
        final float ritmo = esPalabra ? velocidadHumana() : 1f;
        Limites.primeraVez(this, "voz_azure", () -> {
            tvFuenteAudio.setText(R.string.voz_az_pidiendo);
            vozAzure.leer(textos, voz, cambio, pausaMs(), ritmo, new VozAzure.Oyente() {
                @Override
                public void trozo(int i) {
                    tvFuenteAudio.setText(getString(R.string.voz_az_suena, Azure.nombreVoz(voz)));
                    if (i == 0) avisarConsumo(true);
                    if (parrafo != selParrafo) return;
                    clIni = trozos.get(i)[0];
                    clFin = trozos.get(i)[1];
                    adapter.notifyItemChanged(parrafo);
                }

                @Override
                public void fin() {
                    limpiarLectura();
                    Runnable r = trasNativa;
                    trasNativa = null;
                    if (r != null) r.run();
                }

                @Override
                public void fallo(int i, Azure.Fallo x) {
                    // No insistir en cada frase: sin red, 1 minuto; cuota, clave u otro, 10 minutos
                    azureVozDesde = System.currentTimeMillis()
                            + (x.texto == R.string.voz_az_sin_red ? 60_000 : 600_000);
                    Runnable r = trasNativa;
                    hablarAndroid(parrafo, trozos.get(i)[0], fin);
                    trasNativa = r;
                    String causa = x.detalle == null ? getString(x.texto) : getString(x.texto, x.detalle);
                    tvFuenteAudio.setText(R.string.audio_android_frase);
                    Toast.makeText(LectorActivity.this, getString(R.string.voz_az_respaldo, causa),
                            Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    /** Frases completas (mejor entonación); las muy cortas se unen a la siguiente y las enormes se parten. */
    private static List<int[]> trozosAzure(String t, int ini, int fin) {
        List<int[]> r = new ArrayList<>();
        int a = ini;
        while (a < fin) {
            while (a < fin && Character.isWhitespace(t.charAt(a))) a++;
            if (a >= fin) break;
            int b = Math.min(fin, Math.max(rangoFrase(t, a)[1], a + 1));
            if (b - a > 1200) {
                int corte = t.lastIndexOf(' ', a + 1200);
                b = corte > a ? corte : a + 1200;
            }
            int[] u = r.isEmpty() ? null : r.get(r.size() - 1);
            if (u != null && (u[1] - u[0] < 80 || b - a < 30) && b - u[0] <= 300) u[1] = b;
            else r.add(new int[]{a, b});
            a = b;
        }
        return r;
    }

    private void hablarAndroid(int parrafo, int ini, int fin) {
        vozAzure.detener();
        if (!ttsListo) {
            Toast.makeText(this, R.string.voz_no_lista, Toast.LENGTH_SHORT).show();
            return;
        }
        String texto = parrafos.get(parrafo);
        trasNativa = null;
        vozHumana.detener();
        if (fin - ini > 0 && !esUnaPalabra(parrafo, ini, fin)) tvFuenteAudio.setText("");
        leyIni = leyFin = -1;
        clIni = clFin = -1;
        tts.setSpeechRate(velocidad());

        int max = TextToSpeech.getMaxSpeechInputLength() - 1;
        int pausa = pausaMs();
        List<int[]> trozos = new ArrayList<>();
        int a = ini;
        while (a < fin) {
            int[] r = rangoFrase(texto, a);
            int b = Math.min(fin, Math.max(r[1], a + 1));
            if (b - a > max) b = a + max;
            // salta espacios entre cláusulas
            int c = a;
            while (c < b && Character.isWhitespace(texto.charAt(c))) c++;
            if (c < b) {
                if (pausa > 0) partirEnComas(texto, c, b, trozos);
                else trozos.add(new int[]{c, b});
            }
            a = b;
        }
        for (int i = 0; i < trozos.size(); i++) {
            int[] t = trozos.get(i);
            boolean ultimo = i == trozos.size() - 1;
            String id = parrafo + ":" + t[0] + ":" + t[1] + ":" + (ultimo ? "f" : "m");
            // El primero vacía la cola (como en la versión 3, donde Lento funcionaba)
            tts.speak(texto.substring(t[0], t[1]),
                    i == 0 ? TextToSpeech.QUEUE_FLUSH : TextToSpeech.QUEUE_ADD, null, id);
            if (!ultimo && pausa > 0) {
                tts.playSilentUtterance(pausa, TextToSpeech.QUEUE_ADD, "pausa");
            }
        }
    }

    /** Divide [a, b) después de cada coma (para hacer pausas en Lento y Medio). */
    private static void partirEnComas(String t, int a, int b, List<int[]> out) {
        int ini = a;
        for (int i = a; i < b; i++) {
            if (t.charAt(i) == ',' && i + 1 < b) {
                out.add(new int[]{ini, i + 1});
                ini = i + 1;
                while (ini < b && Character.isWhitespace(t.charAt(ini))) ini++;
                i = ini - 1;
            }
        }
        if (ini < b) out.add(new int[]{ini, b});
    }

    private class Progreso extends UtteranceProgressListener {
        @Override
        public void onStart(String id) {
            if (!id.contains(":")) return; // silencio entre trozos
            String[] p = id.split(":");
            int parrafo = Integer.parseInt(p[0]);
            int a = Integer.parseInt(p[1]);
            int b = Integer.parseInt(p[2]);
            runOnUiThread(() -> {
                if (parrafo != selParrafo) return;
                clIni = a;
                clFin = b;
                leyIni = leyFin = -1;
                adapter.notifyItemChanged(parrafo);
            });
        }

        @Override
        public void onRangeStart(String id, int start, int end, int frame) {
            if (!id.contains(":")) return; // silencio entre trozos
            String[] p = id.split(":");
            int parrafo = Integer.parseInt(p[0]);
            int base = Integer.parseInt(p[1]);
            runOnUiThread(() -> {
                if (parrafo != selParrafo) return;
                leyIni = base + start;
                leyFin = base + end;
                adapter.notifyItemChanged(parrafo);
            });
        }

        @Override
        public void onDone(String id) {
            if (id.endsWith(":f")) runOnUiThread(() -> {
                limpiarLectura();
                Runnable r = trasNativa;   // Comparar: ahora suena mi voz
                trasNativa = null;
                if (r != null) r.run();
            });
        }

        @Override
        public void onError(String id) {
            runOnUiThread(() -> {
                trasNativa = null;
                limpiarLectura();
            });
        }
    }

    // ---- Guardar / restaurar dónde quedó ----

    // ---- Posición compartida entre equipos (Google Drive) ----

    private final android.os.Handler manejador = new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean posicionAplicada = false;
    private static final long ESPERA_INICIAL_MS = 4000;  // máximo para esperar a Drive al abrir
    private static final long SUBIR_TRAS_MS = 3000;      // sube la posición 3 s después de tocar
    private static final long CONSULTA_CADA_MS = 15000;  // revisa el otro equipo cada 15 s

    /**
     * Al abrir: si Drive está conectado, espera (máx. 4 s) la posición más
     * reciente antes de mostrarla, para no saltar de una a otra.
     */
    private void abrirEnPosicion() {
        if (!Sincronizador.activo(this)) {
            restaurarEstado();
            posicionAplicada = true;
            return;
        }
        final View lista = findViewById(R.id.listaParrafos);
        lista.setAlpha(0.3f);
        tvFuenteAudio.setText(R.string.posicion_buscando);
        final Runnable aplicarLocal = () -> {
            lista.setAlpha(1f);
            if (posicionAplicada) return; // el usuario ya tocó algo: no mover
            posicionAplicada = true;
            tvFuenteAudio.setText("");
            restaurarEstado();
            if (selParrafo >= 0) adapter.notifyItemChanged(selParrafo);
            mostrarExplicacion();
        };
        manejador.postDelayed(aplicarLocal, ESPERA_INICIAL_MS);
        consultarOtroEquipo(() -> {
            manejador.removeCallbacks(aplicarLocal);
            aplicarLocal.run();
        });
    }

    /** Sincroniza posiciones; si llegó una más reciente para este documento, la aplica. */
    private void consultarOtroEquipo(Runnable alTerminarSinCambio) {
        final SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        final long antes = sp.getLong(docId + "_t", 0);
        final android.content.Context app = getApplicationContext();
        new Thread(() -> {
            Sincronizador.Resumen r = Sincronizador.sincronizarPosiciones(app);
            long despues = sp.getLong(docId + "_t", 0);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                // despues == ultimoGuardado: la hora cambió porque guardó este mismo equipo.
                // En Practicar no se mueve el texto: borraba lo elegido y los botones dejaban de responder
                if (r.error == null && despues > antes && despues != ultimoGuardado
                        && posicionAplicada && !posicionCambiada && !practicando) {
                    aplicarPosicionRemota();
                } else if (alTerminarSinCambio != null) {
                    alTerminarSinCambio.run();
                }
            });
        }).start();
    }

    private void aplicarPosicionRemota() {
        int anterior = selParrafo;
        selParrafo = palIni = palFin = -1;
        tramoIni = tramoFin = -1;
        tramoLibre = false;
        restaurarEstado();
        if (anterior >= 0) adapter.notifyItemChanged(anterior);
        if (selParrafo >= 0) adapter.notifyItemChanged(selParrafo);
        mostrarExplicacion();
        Toast.makeText(this, R.string.posicion_otro_equipo, Toast.LENGTH_SHORT).show();
    }

    /** El usuario cambió lo resaltado: se sube a Drive unos segundos después. */
    private void marcarCambio() {
        posicionCambiada = true;
        posicionAplicada = true;
        manejador.removeCallbacks(subirPosicion);
        manejador.postDelayed(subirPosicion, SUBIR_TRAS_MS);
    }

    private final Runnable subirPosicion = () -> {
        if (!posicionCambiada) return;
        guardarPosicionLocal();
        if (Sincronizador.activo(this)) {
            final android.content.Context app = getApplicationContext();
            new Thread(() -> Sincronizador.sincronizarPosiciones(app)).start();
        }
    };

    private long ultimoGuardado = 0; // hora de la última posición guardada por este equipo

    private void guardarPosicionLocal() {
        ultimoGuardado = System.currentTimeMillis();
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt(K_PARRAFO, selParrafo)
                .putInt(K_PALABRA_INI, palIni)
                .putInt(K_PALABRA_FIN, palFin)
                .putInt(K_INICIO, tramoIni)
                .putInt(K_FIN, tramoFin)
                .putLong(docId + "_t", ultimoGuardado)
                .commit();
        posicionCambiada = false;
    }

    /** Mientras el lector está abierto, revisa cada 15 s si el otro equipo avanzó. */
    private final Runnable consultaPeriodica = new Runnable() {
        @Override
        public void run() {
            if (Sincronizador.activo(LectorActivity.this) && posicionAplicada && !posicionCambiada) {
                consultarOtroEquipo(null);
            }
            manejador.postDelayed(this, CONSULTA_CADA_MS);
        }
    };

    @Override
    protected void onResume() {
        super.onResume();
        manejador.postDelayed(consultaPeriodica, CONSULTA_CADA_MS);
        pintarModoAzure(); // pudo cambiar en Repaso
    }

    private void restaurarEstado() {
        // Desde el repaso: ir al pasaje de la palabra guardada
        int ir = getIntent().getIntExtra(EXTRA_IR_PARRAFO, -1);
        if (ir >= 0 && ir < parrafos.size()) {
            int len = parrafos.get(ir).length();
            int a = getIntent().getIntExtra(EXTRA_IR_INI, 0), b = getIntent().getIntExtra(EXTRA_IR_FIN, 0);
            if (a >= 0 && b <= len && a < b) {
                selParrafo = ir;
                palIni = a;
                palFin = b;
                tvPalabra.setText(parrafos.get(ir).substring(a, b));
                layoutManager.scrollToPositionWithOffset(ir, 0);
                posicionAplicada = true; // no la mueve la posición de Drive
                return;
            }
        }
        SharedPreferences sp = getSharedPreferences(PREFS, MODE_PRIVATE);
        int p = sp.getInt(K_PARRAFO, -1);
        if (p < 0 || p >= parrafos.size()) return;
        int len = parrafos.get(p).length();
        int pi = sp.getInt(K_PALABRA_INI, -1), pf = sp.getInt(K_PALABRA_FIN, -1);
        int ti = sp.getInt(K_INICIO, -1), tf = sp.getInt(K_FIN, -1);
        if (pi < 0 || pf > len || pi >= pf) return;
        selParrafo = p;
        palIni = pi;
        palFin = pf;
        if (ti >= 0 && tf <= len && ti < tf) {
            tramoIni = ti;
            tramoFin = tf;
        }
        tvPalabra.setText(parrafos.get(p).substring(pi, pf));
        layoutManager.scrollToPositionWithOffset(p, 0);
    }

    @Override
    protected void onPause() {
        super.onPause();
        trasNativa = null;
        if (grabadora != null) {
            cancelarCuenta();
            if (grabandoTexto) terminarGrabacion();
            grabadora.detenerReproduccion();
        }
        if (tts != null) tts.stop();
        if (vozAzure != null) vozAzure.detener();
        if (vozHumana != null) vozHumana.detener();
        leyIni = leyFin = -1;
        clIni = clFin = -1;
        manejador.removeCallbacks(consultaPeriodica);
        manejador.removeCallbacks(subirPosicion);
        getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                .putInt(K_VELOCIDAD, nivelVelocidad()).apply();
        // Lo tocado en esta visita que aún no se subió, se sube ahora
        if (posicionCambiada) subirPosicion.run();
    }

    @Override
    protected void onDestroy() {
        if (vozAzure != null) vozAzure.liberar();
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        super.onDestroy();
    }

    // ---- Lista de párrafos ----

    private class ParrafoAdapter extends RecyclerView.Adapter<ParrafoAdapter.VH> {

        class VH extends RecyclerView.ViewHolder {
            final TextView tv;
            VH(View v) {
                super(v);
                tv = (TextView) v;
                GestureDetector gd = new GestureDetector(v.getContext(),
                        new GestureDetector.SimpleOnGestureListener() {
                            @Override
                            public boolean onDown(@NonNull MotionEvent e) {
                                return true;
                            }

                            @Override
                            public boolean onSingleTapUp(@NonNull MotionEvent e) {
                                int pos = getBindingAdapterPosition();
                                if (pos == RecyclerView.NO_POSITION) return false;
                                tocar(pos, tv.getOffsetForPosition(e.getX(), e.getY()));
                                return true;
                            }

                            @Override
                            public void onLongPress(@NonNull MotionEvent e) {
                                int pos = getBindingAdapterPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                mantenerPulsado(pos, tv.getOffsetForPosition(e.getX(), e.getY()));
                            }
                        });
                tv.setOnTouchListener((view, ev) -> {
                    boolean r = gd.onTouchEvent(ev);
                    if (ev.getActionMasked() == MotionEvent.ACTION_UP) view.performClick();
                    return r;
                });
            }
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.item_parrafo, parent, false);
            return new VH(v);
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            String texto = parrafos.get(position);
            SpannableString sp = new SpannableString(texto);
            for (int k = 0; k < hallazgos.size(); k++) {
                int[] hz = hallazgos.get(k);
                if (hz[0] != position) continue;
                sp.setSpan(new BackgroundColorSpan(k == hallazgoActual
                                ? COLOR_HALLAZGO_ACTUAL : COLOR_HALLAZGO), hz[1], hz[2],
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (position == marcaParrafo && marcaIni >= 0) {
                sp.setSpan(new BackgroundColorSpan(COLOR_MARCA), marcaIni, marcaFin,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (position == selParrafo && position != marcaParrafo) {
                if (tramoIni >= 0) {
                    sp.setSpan(new BackgroundColorSpan(grabandoTexto ? COLOR_GRABANDO : COLOR_TRAMO),
                            tramoIni, tramoFin,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                } else if (palIni >= 0) {
                    sp.setSpan(new BackgroundColorSpan(COLOR_PALABRA), palIni, palFin,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (clIni >= 0 && clFin <= texto.length() && clIni < clFin) {
                    sp.setSpan(new BackgroundColorSpan(COLOR_CLAUSULA), clIni, clFin,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                if (leyIni >= 0 && leyFin <= texto.length() && leyIni < leyFin) {
                    sp.setSpan(new BackgroundColorSpan(COLOR_LEYENDO), leyIni, leyFin,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
            }
            h.tv.setText(sp);
        }

        @Override
        public int getItemCount() {
            return parrafos.size();
        }
    }

    private static boolean tieneLetra(String s, int a, int b) {
        for (int i = a; i < b; i++) if (Character.isLetter(s.charAt(i))) return true;
        return false;
    }
}
