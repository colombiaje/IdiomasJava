package com.colombiaje.idiomas;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.button.MaterialButton;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/**
 * Ejercicio "Oído": suena una palabra de un par (ship / sheep) y se elige cuál fue. Acierto o no,
 * sin notas aproximadas. Un contraste por sesión, 12 preguntas; con Azure activo alterna la voz
 * humana con cuatro voces sintéticas (la variedad de voces es lo que afina el oído).
 */
public class OidoActivity extends AppCompatActivity {

    static final String EXTRA_CONTRASTE = "contraste";
    private static final String HUMANA = "humana";

    private static final class Pregunta {
        Oido.Par par;
        boolean esB;
        String voz;
        boolean bien;
    }

    private LinearLayout contenido;
    private TextView titulo;
    private VozHumana humana;
    private VozAzure azure;
    private final Random azar = new Random();

    private Oido.Contraste contraste; // null = lista de contrastes
    private List<Pregunta> preguntas = new ArrayList<>();
    private int actual, aciertos, fallosAudio;
    private boolean oida, respondida;
    private TextView tvVoz;
    private Button btnA, btnB;

    /** Capa inglés o español: el mismo interruptor "Modo inglés" del lector y de Sonidos. */
    private boolean en;
    private Runnable pantalla; // vuelve a dibujar lo que se ve, sin perder el avance
    private boolean eligioB;
    private int fin; // qué pasó al terminar la sesión

    private String tr(int es, int ingles, Object... x) {
        return getString(en ? ingles : es, x);
    }

    private String idLimites() {
        return en ? "oido_en" : "oido";
    }

    private void pintarCapa(com.google.android.material.switchmaterial.SwitchMaterial sw) {
        findViewById(R.id.raiz).setBackgroundColor(getColor(en ? R.color.modo_ingles_lectura : R.color.modo_es_lectura));
        sw.setText(en ? R.string.modo_ingles : R.string.modo_espanol);
        sw.setTextColor(getColor(en ? R.color.modo_ingles_acento : R.color.modo_es_acento));
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_oido);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        View raiz = findViewById(R.id.raiz), enc = findViewById(R.id.encabezado);
        int top = enc.getPaddingTop();
        ViewCompat.setOnApplyWindowInsetsListener(raiz, (v, insets) -> {
            Insets i = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(i.left, 0, i.right, i.bottom);
            enc.setPadding(enc.getPaddingLeft(), top + i.top, enc.getPaddingRight(), enc.getPaddingBottom());
            return WindowInsetsCompat.CONSUMED;
        });
        titulo = findViewById(R.id.tvTitulo);
        contenido = findViewById(R.id.contenido);
        humana = new VozHumana(this);
        azure = new VozAzure(this);
        findViewById(R.id.btnVolver).setOnClickListener(v -> atras());
        findViewById(R.id.btnLimites).setOnClickListener(v -> Limites.mostrar(this, idLimites()));
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                atras();
            }
        });
        en = getSharedPreferences("lector_modo", MODE_PRIVATE).getBoolean("modo_ingles", false);
        com.google.android.material.switchmaterial.SwitchMaterial sw = findViewById(R.id.swModo);
        sw.setChecked(en);
        pintarCapa(sw);
        sw.setOnCheckedChangeListener((v, si) -> {
            en = si;
            getSharedPreferences("lector_modo", MODE_PRIVATE).edit().putBoolean("modo_ingles", si).apply();
            pintarCapa(sw);
            if (pantalla != null) pantalla.run();
        });
        lista();
        String k = getIntent().getStringExtra(EXTRA_CONTRASTE);
        if (k != null) for (Oido.Contraste x : Oido.contrastes(this)) if (x.clave.equals(k)) conocer(x);
    }

    private void atras() {
        callar();
        if (contraste != null) lista();
        else finish();
    }

    @Override
    protected void onPause() {
        super.onPause();
        callar();
    }

    @Override
    protected void onDestroy() {
        azure.liberar();
        super.onDestroy();
    }

    private void callar() {
        humana.detener();
        azure.detener();
    }

    // ---------- Lista ----------

    private static String nombre(Oido.Contraste x) {
        Oido.Par p = x.principal();
        return p.a + " · " + p.b;
    }

    private int pasoSesion; // paso de la pareja al empezar la sesión: 1 Distinguir, 2 Repasar, 3 Dominada (control)

    private int paso(Oido.Contraste x) {
        return Oido.logros(this, x.clave) >= Oido.LOGROS ? 3 : Oido.sesiones(this, x.clave) > 0 ? 2 : 1;
    }

    private String nombrePaso(int i) {
        return tr(R.string.oi_pasos, R.string.oi_pasos_en).split("\\|")[i];
    }

    /** Para qué sirve y Conocer → Distinguir → Repasar → Dominada, siempre a la vista; paso -1 = ninguno marcado. */
    private void camino(Oido.Contraste x, int paso) {
        android.text.SpannableStringBuilder t = new android.text.SpannableStringBuilder(
                tr(R.string.oi_objetivo, R.string.oi_objetivo_en)).append("\n");
        for (int i = 0; i < 4; i++) {
            if (i > 0) t.append(" → ");
            int a = t.length();
            t.append(i == paso ? "● " : "").append(nombrePaso(i));
            if (i == paso) {
                t.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), a, t.length(), 0);
                t.setSpan(new android.text.style.ForegroundColorSpan(getColor(
                        en ? R.color.modo_ingles_acento : R.color.modo_es_acento)), a, t.length(), 0);
            }
        }
        t.append("\n").append(tr(R.string.oi_regla, R.string.oi_regla_en));
        if (x != null) {
            int a = t.length();
            t.append(" ").append(tr(R.string.oi_llevas, R.string.oi_llevas_en,
                    Oido.logros(this, x.clave), Oido.LOGROS));
            t.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), a, t.length(), 0);
        }
        ((TextView) findViewById(R.id.tvCamino)).setText(t);
    }

    /** Contexto fijo de Conocer (significado y qué notar en cada sonido); null lo oculta. */
    private void contexto(Oido.Contraste x) {
        TextView v = findViewById(R.id.tvContexto);
        v.setVisibility(x == null ? View.GONE : View.VISIBLE);
        if (x == null) return;
        Oido.Par p = x.principal();
        android.text.SpannableStringBuilder t = new android.text.SpannableStringBuilder(en ? x.en : x.es);
        String[][] l = {{p.a, x.signoA}, {p.b, x.signoB}};
        for (String[] w : l) {
            t.append("\n");
            int a = t.length();
            t.append(w[0]).append(" /").append(w[1]).append("/");
            t.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), a, t.length(), 0);
            String[] g = Sonidos.guia(this, w[1]);
            String nota = g == null ? null : en ? g[4] : g[1];
            if (nota != null && !nota.equals("—")) t.append("  ").append(nota);
        }
        v.setText(Sonidos.signos(this, t));
        android.graphics.drawable.GradientDrawable caja = new android.graphics.drawable.GradientDrawable();
        caja.setColor(getColor(en ? R.color.modo_ingles_panel : R.color.modo_es_panel));
        caja.setCornerRadius(dp(10));
        caja.setStroke(dp(1), getColor(en ? R.color.modo_ingles_borde : R.color.modo_es_borde));
        v.setBackground(caja);
    }

    private void lista() {
        contraste = null;
        contexto(null);
        camino(null, -1);
        pantalla = this::lista;
        titulo.setText(tr(R.string.oi_titulo, R.string.oi_titulo_en));
        contenido.removeAllViews();
        List<Oido.Contraste> todos = Oido.contrastes(this);
        TextView d = texto(tr(R.string.oi_dominadas, R.string.oi_dominadas_en, Oido.dominadas(this), todos.size()),
                15, R.color.encabezado_fondo);
        d.setTypeface(null, Typeface.BOLD);
        Oido.Contraste s = Oido.sugerida(this);
        if (s != null) {
            Button ya = boton(tr(R.string.oi_ahora, R.string.oi_ahora_en, nombre(s)), true);
            // La primera vez se presenta la pareja; después va directo a las preguntas
            ya.setOnClickListener(v -> {
                if (Oido.sesiones(this, s.clave) == 0) conocer(s);
                else empezar(s);
            });
            contenido.addView(ya, margen(6));
        }
        for (Oido.Contraste x : todos) contenido.addView(fila(x), margen(8));
        texto(tr(conAzure() ? R.string.oi_con_azure : R.string.oi_sin_azure,
                conAzure() ? R.string.oi_con_azure_en : R.string.oi_sin_azure_en), 12, R.color.dic_fuente);
        findViewById(R.id.desplaza).scrollTo(0, 0);
    }

    /** Una pareja: palabras primero, signos como apoyo, barras de logros y estado. */
    private View fila(Oido.Contraste x) {
        int n = Oido.logros(this, x.clave);
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(14), dp(10), dp(14), dp(10));
        android.graphics.drawable.GradientDrawable caja = new android.graphics.drawable.GradientDrawable();
        caja.setColor(0xFFFFFFFF);
        caja.setCornerRadius(dp(10));
        caja.setStroke(dp(1), getColor(n >= Oido.LOGROS ? R.color.son_verde_borde : R.color.panel_borde));
        f.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(getColor(R.color.primario_contenedor)), caja, null));
        TextView t = new TextView(this);
        String signos = "   /" + x.signoA + "/ · /" + x.signoB + "/";
        android.text.SpannableString w = new android.text.SpannableString(nombre(x) + signos);
        int c = w.length() - signos.length();
        w.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), 0, c, 0);
        w.setSpan(new android.text.style.RelativeSizeSpan(0.8f), c, w.length(), 0);
        w.setSpan(new android.text.style.ForegroundColorSpan(getColor(R.color.dic_fuente)), c, w.length(), 0);
        t.setText(Sonidos.signos(this, w));
        t.setTextSize(18);
        t.setTextColor(getColor(R.color.primario));
        f.addView(t);
        LinearLayout barras = new LinearLayout(this);
        for (int i = 0; i < Oido.LOGROS; i++) {
            View v = new View(this);
            v.setBackgroundColor(getColor(i < n ? R.color.rep_hoy : R.color.son_gris_borde));
            LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(6), 1);
            if (i > 0) l.setMarginStart(dp(4));
            barras.addView(v, l);
        }
        f.addView(barras, margen(6));
        List<Integer> h = Oido.historia(this, x.clave);
        String estado = Oido.sesiones(this, x.clave) == 0 ? tr(R.string.oi_nueva, R.string.oi_nueva_en)
                : Oido.tocaControl(this, x.clave) ? tr(R.string.oi_control, R.string.oi_control_en)
                : n >= Oido.LOGROS ? tr(R.string.oi_dominada, R.string.oi_dominada_en)
                : tr(R.string.oi_logros, R.string.oi_logros_en, n, Oido.LOGROS);
        if (!h.isEmpty()) {
            estado += " · " + tr(R.string.oi_ultima, R.string.oi_ultima_en, h.get(h.size() - 1), Oido.PREGUNTAS);
        }
        TextView e = new TextView(this);
        e.setText(estado);
        e.setTextSize(13);
        e.setTextColor(getColor(R.color.dic_fuente));
        f.addView(e, margen(4));
        f.setOnClickListener(v -> conocer(x));
        return f;
    }

    // ---------- Conocer ----------

    /** Presentación sin preguntas: qué significa cada palabra, qué notar y ejemplos para oír. */
    private void conocer(Oido.Contraste x) {
        callar();
        contraste = x;
        contexto(null); // aquí se ve completo
        camino(x, 0);
        pantalla = () -> conocer(x);
        actual = -1; // estos audios no pertenecen a ninguna pregunta
        respondida = true;
        titulo.setText(tr(R.string.oi_conocer, R.string.oi_conocer_en, nombre(x)));
        contenido.removeAllViews();
        texto(tr(R.string.oi_importa, R.string.oi_importa_en, en ? x.en : x.es), 15, R.color.texto_lectura);
        contenido.addView(parDeBotones(x, x.principal(), 84), margen(8));
        for (String s : Arrays.asList(x.signoA, x.signoB)) notar(s);
        texto(tr(R.string.oi_oye, R.string.oi_oye_en), 13, R.color.dic_fuente);
        tvVoz = texto("", 12, R.color.dic_fuente);
        texto(tr(R.string.oi_mas, R.string.oi_mas_en), 14, R.color.encabezado_fondo);
        int n = 0;
        for (Oido.Par p : Oido.disponibles(this, x)) {
            if (p == x.principal()) continue;
            contenido.addView(parDeBotones(x, p, 64), margen(4));
            if (++n == 3) break;
        }
        texto(tr(R.string.oi_fonema, R.string.oi_fonema_en, x.signoA), 12, R.color.dic_fuente);
        Button ya = boton(tr(R.string.oi_distinguir, R.string.oi_distinguir_en, Oido.PREGUNTAS), true);
        ya.setOnClickListener(v -> empezar(x));
        contenido.addView(ya, margen(10));
        if (Oido.sesiones(this, x.clave) > 0) {
            Button re = new MaterialButton(this, null, android.R.attr.borderlessButtonStyle);
            re.setAllCaps(false);
            re.setText(tr(R.string.oi_reiniciar, R.string.oi_reiniciar_en));
            re.setOnClickListener(v -> new androidx.appcompat.app.AlertDialog.Builder(this)
                    .setTitle(nombre(x))
                    .setMessage(tr(R.string.oi_reiniciar_ok, R.string.oi_reiniciar_ok_en, Oido.LOGROS))
                    .setPositiveButton(tr(R.string.oi_si, R.string.oi_si_en), (d, w) -> {
                        Oido.reiniciar(this, x.clave);
                        lista();
                    })
                    .setNegativeButton(tr(R.string.oi_no, R.string.oi_no_en), null).show());
            contenido.addView(re, margen(0));
        }
        findViewById(R.id.desplaza).scrollTo(0, 0);
    }

    /** "Qué notar" del sonido, en la capa elegida. */
    private void notar(String signo) {
        String[] g = Sonidos.guia(this, signo);
        String t = g == null ? null : en ? g[4] : g[1];
        if (t != null && !t.equals("—")) texto("/" + signo + "/  " + t, 14, R.color.texto_lectura);
    }

    /** Las dos palabras de un par, para oírlas con voz humana. */
    private View parDeBotones(Oido.Contraste x, Oido.Par par, int alto) {
        Pregunta p = new Pregunta();
        p.par = par;
        p.voz = HUMANA;
        return parDeBotones(x, p, alto);
    }

    private View parDeBotones(Oido.Contraste x, Pregunta p, int alto) {
        LinearLayout f = new LinearLayout(this);
        Button a = palabra(p.par.a, x.signoA), b = palabra(p.par.b, x.signoB);
        a.setOnClickListener(v -> sonar(p, false, false));
        b.setOnClickListener(v -> sonar(p, true, false));
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(alto), 1);
        l.setMarginEnd(dp(8));
        f.addView(a, l);
        f.addView(b, new LinearLayout.LayoutParams(0, dp(alto), 1));
        return f;
    }

    private boolean conAzure() {
        return Azure.activado(this) && Azure.hayClave(this);
    }

    // ---------- Sesión ----------

    private void empezar(Oido.Contraste x) {
        callar();
        Limites.primeraVez(this, idLimites(), () -> {
            contraste = x;
            pasoSesion = paso(x);
            actual = aciertos = fallosAudio = 0;
            preguntas = armar(x);
            preguntar();
        });
    }

    /** 12 preguntas: 6 de cada sonido, pares sin repetir mientras alcance, mitad voz humana si hay Azure. */
    private List<Pregunta> armar(Oido.Contraste x) {
        List<Oido.Par> pares = Oido.disponibles(this, x);
        List<String> voces = new ArrayList<>();
        boolean az = conAzure();
        int inicio = azar.nextInt(4);
        for (int i = 0; i < Oido.PREGUNTAS; i++) {
            voces.add(!az || i % 2 == 0 ? HUMANA : Azure.VOCES[(inicio + i / 2) % 4][0]);
        }
        Collections.shuffle(voces, azar);
        List<Boolean> lados = new ArrayList<>();
        for (int i = 0; i < Oido.PREGUNTAS; i++) lados.add(i % 2 == 0);
        Collections.shuffle(lados, azar);
        List<Pregunta> r = new ArrayList<>();
        List<Oido.Par> mazo = new ArrayList<>();
        for (int i = 0; i < Oido.PREGUNTAS; i++) {
            if (mazo.isEmpty()) {
                mazo.addAll(pares);
                Collections.shuffle(mazo, azar);
            }
            Pregunta p = new Pregunta();
            p.par = mazo.remove(mazo.size() - 1);
            p.esB = lados.get(i);
            p.voz = voces.get(i);
            r.add(p);
        }
        return r;
    }

    private void preguntar() {
        final Pregunta p = preguntas.get(actual);
        oida = respondida = false;
        pintarPregunta(p);
        sonar(p, p.esB, true);
        // Deja lista la siguiente para que no haya espera
        if (actual + 1 < preguntas.size()) {
            Pregunta s = preguntas.get(actual + 1);
            if (s.voz.equals(HUMANA)) humana.precargar(s.esB ? s.par.audioB : s.par.audioA);
        }
    }

    private void pintarPregunta(Pregunta p) {
        pantalla = () -> {
            callar();
            pintarPregunta(p);
            if (respondida) mostrarRespuesta(p);
        };
        titulo.setText(nombrePaso(pasoSesion) + " · " + nombre(contraste));
        camino(contraste, pasoSesion);
        contexto(contraste);
        contenido.removeAllViews();
        texto(tr(R.string.oi_cuenta, R.string.oi_cuenta_en, actual + 1, Oido.PREGUNTAS, aciertos), 13, R.color.dic_fuente);
        TextView lema = texto(tr(R.string.oi_lema, R.string.oi_lema_en), 15, R.color.modo_ingles_acento);
        lema.setGravity(Gravity.CENTER);

        MaterialButton oir = (MaterialButton) boton("🔊", false);
        oir.setTextSize(34);
        oir.setCornerRadius(dp(48));
        oir.setContentDescription(tr(R.string.oi_oir, R.string.oi_oir_en));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(96));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(12);
        contenido.addView(oir, lp);
        tvVoz = texto("", 12, R.color.dic_fuente);
        tvVoz.setGravity(Gravity.CENTER);
        texto(tr(R.string.oi_cual, R.string.oi_cual_en), 15, R.color.texto_lectura);

        LinearLayout fila = new LinearLayout(this);
        btnA = palabra(p.par.a, contraste.signoA);
        btnB = palabra(p.par.b, contraste.signoB);
        LinearLayout.LayoutParams l1 = new LinearLayout.LayoutParams(0, dp(84), 1);
        l1.setMarginEnd(dp(8));
        fila.addView(btnA, l1);
        fila.addView(btnB, new LinearLayout.LayoutParams(0, dp(84), 1));
        contenido.addView(fila, margen(6));

        oir.setOnClickListener(v -> sonar(p, p.esB, true));
        btnA.setOnClickListener(v -> responder(p, false));
        btnB.setOnClickListener(v -> responder(p, true));
        findViewById(R.id.desplaza).scrollTo(0, 0);
    }

    private String nombreVoz(String v) {
        return v.equals(HUMANA) ? tr(R.string.oi_voz_humana, R.string.oi_voz_humana_en)
                : tr(R.string.oi_voz_azure, R.string.oi_voz_azure_en, Azure.nombreVoz(v));
    }

    /** Suena una de las dos palabras con la voz de la pregunta. */
    private void sonar(Pregunta p, boolean laB, boolean pregunta) {
        callar();
        final int esta = actual;
        final TextView tv = tvVoz;
        tv.setText(tr(R.string.oi_cargando, R.string.oi_cargando_en));
        if (p.voz.equals(HUMANA)) {
            humana.reproducir(laB ? p.par.audioB : p.par.audioA, 1f, ok -> {
                if (esta != actual || tv != tvVoz) return;
                if (ok) {
                    oida = true;
                    tv.setText(nombreVoz(p.voz));
                } else fallo(p, laB, pregunta, null);
            });
        } else {
            azure.leer(Collections.singletonList(laB ? p.par.b : p.par.a), p.voz, 0, 0, new VozAzure.Oyente() {
                @Override
                public void trozo(int i) {
                    if (tv != tvVoz) return;
                    oida = true;
                    tv.setText(nombreVoz(p.voz));
                }

                @Override
                public void fin() { }

                @Override
                public void fallo(int i, Azure.Fallo f) {
                    if (tv == tvVoz) OidoActivity.this.fallo(p, laB, pregunta, f);
                }
            });
        }
    }

    /** Azure falló → voz humana. La humana falló → otra pregunta; a la tercera, se avisa y se detiene. */
    private void fallo(Pregunta p, boolean laB, boolean pregunta, Azure.Fallo f) {
        if (!p.voz.equals(HUMANA)) {
            p.voz = HUMANA;
            if (f != null) for (Pregunta q : preguntas) if (!q.voz.equals(HUMANA)) q.voz = HUMANA;
            Toast.makeText(this, tr(R.string.oi_solo_humana, R.string.oi_solo_humana_en), Toast.LENGTH_SHORT).show();
            sonar(p, laB, pregunta);
            return;
        }
        tvVoz.setText(tr(R.string.oi_sin_audio, R.string.oi_sin_audio_en));
        if (!pregunta || oida || respondida) return;
        if (++fallosAudio >= 3) {
            Toast.makeText(this, tr(R.string.oi_sin_red, R.string.oi_sin_red_en), Toast.LENGTH_LONG).show();
            lista();
            return;
        }
        List<Oido.Par> otros = Oido.disponibles(this, contraste);
        p.par = otros.get(azar.nextInt(otros.size()));
        preguntar();
    }

    private void responder(Pregunta p, boolean laB) {
        if (respondida) {
            sonar(p, laB, false); // ya respondida: tocar una palabra la hace sonar, para comparar
            return;
        }
        if (!oida) {
            Toast.makeText(this, tr(R.string.oi_primero_oye, R.string.oi_primero_oye_en), Toast.LENGTH_SHORT).show();
            return;
        }
        respondida = true;
        eligioB = laB;
        p.bien = laB == p.esB;
        if (p.bien) aciertos++;
        mostrarRespuesta(p);
    }

    private void mostrarRespuesta(Pregunta p) {
        pintar(p.esB ? btnB : btnA, R.color.son_verde, R.color.rep_hoy);
        if (!p.bien) pintar(eligioB ? btnB : btnA, R.color.son_rojo, R.color.grabar_rojo);
        String era = p.esB ? p.par.b : p.par.a;
        TextView t = texto(p.bien ? tr(R.string.oi_bien, R.string.oi_bien_en, era) : tr(R.string.oi_mal, R.string.oi_mal_en, era), 17,
                p.bien ? R.color.rep_hoy : R.color.grabar_rojo);
        t.setTypeface(null, Typeface.BOLD);
        texto(tr(R.string.oi_compara, R.string.oi_compara_en), 13, R.color.dic_fuente);
        Button sig = boton(actual + 1 < preguntas.size() ? tr(R.string.oi_siguiente, R.string.oi_siguiente_en)
                : tr(R.string.oi_ver, R.string.oi_ver_en), true);
        sig.setOnClickListener(v -> {
            callar();
            actual++;
            if (actual < preguntas.size()) preguntar();
            else resultado();
        });
        contenido.addView(sig, margen(10));
        Button mal = new MaterialButton(this, null, android.R.attr.borderlessButtonStyle);
        mal.setAllCaps(false);
        mal.setTextSize(13);
        mal.setText(tr(R.string.oi_descartar, R.string.oi_descartar_en));
        mal.setOnClickListener(v -> {
            Oido.descartar(this, p.par);
            mal.setEnabled(false);
            mal.setText(tr(R.string.oi_descartado, R.string.oi_descartado_en));
        });
        contenido.addView(mal, margen(0));
        View desplaza = findViewById(R.id.desplaza);
        desplaza.post(() -> ((android.widget.ScrollView) desplaza).fullScroll(View.FOCUS_DOWN));
    }

    private void resultado() {
        fin = Oido.terminar(this, contraste.clave, aciertos);
        actual = -1; // los audios del repaso no pertenecen a ninguna pregunta
        respondida = true;
        pintarResultado();
    }

    private void pintarResultado() {
        callar();
        pantalla = this::pintarResultado;
        final Oido.Contraste este = contraste;
        int logros = Oido.logros(this, este.clave);
        titulo.setText(tr(R.string.oi_t_resultado, R.string.oi_t_resultado_en, nombre(este)));
        camino(este, pasoSesion);
        contexto(este);
        contenido.removeAllViews();
        TextView n = texto(tr(R.string.oi_de, R.string.oi_de_en, aciertos, Oido.PREGUNTAS), 30, R.color.encabezado_fondo);
        n.setTypeface(null, Typeface.BOLD);
        String que;
        switch (fin) {
            case Oido.SUMA:
                que = tr(R.string.oi_r_suma, R.string.oi_r_suma_en, logros, Oido.LOGROS);
                break;
            case Oido.DOMINADA:
                que = tr(R.string.oi_r_dominada, R.string.oi_r_dominada_en);
                break;
            case Oido.CONTROL_BIEN:
                que = tr(R.string.oi_r_control, R.string.oi_r_control_en);
                break;
            case Oido.CONTROL_BAJA:
                que = tr(R.string.oi_r_baja, R.string.oi_r_baja_en, logros, Oido.LOGROS);
                break;
            default:
                que = tr(R.string.oi_r_no, R.string.oi_r_no_en, Oido.META, Oido.PREGUNTAS);
        }
        texto(que, 15, R.color.texto_lectura);
        if (aciertos < 9) texto(tr(R.string.oi_azar, R.string.oi_azar_en), 14, R.color.dic_etimologia);
        List<Integer> h = Oido.historia(this, este.clave);
        if (h.size() > 1) {
            StringBuilder s = new StringBuilder();
            for (int x : h) s.append(s.length() == 0 ? "" : " → ").append(x);
            texto(tr(R.string.oi_avance, R.string.oi_avance_en, s.toString(), Oido.PREGUNTAS), 14, R.color.texto_lectura);
        }
        int hb = 0, ht = 0, ab = 0, at = 0;
        List<Pregunta> malas = new ArrayList<>();
        for (Pregunta p : preguntas) {
            if (p.voz.equals(HUMANA)) {
                ht++;
                if (p.bien) hb++;
            } else {
                at++;
                if (p.bien) ab++;
            }
            if (!p.bien) malas.add(p);
        }
        if (at > 0) texto(tr(R.string.oi_por_voz, R.string.oi_por_voz_en, hb, ht, ab, at), 13, R.color.dic_fuente);
        tvVoz = texto("", 12, R.color.dic_fuente);
        if (!malas.isEmpty()) {
            texto(tr(R.string.oi_repasar, R.string.oi_repasar_en), 14, R.color.texto_lectura);
            for (Pregunta p : malas) contenido.addView(parDeBotones(este, p, 64), margen(4));
        }
        texto(tr(R.string.oi_alternar, R.string.oi_alternar_en), 13, R.color.modo_ingles_acento);
        Oido.Contraste s = Oido.sugerida(this);
        if (s != null && s != este) {
            Button sig = boton(tr(R.string.oi_seguir, R.string.oi_seguir_en, nombre(s)), true);
            sig.setOnClickListener(v -> {
                if (Oido.sesiones(this, s.clave) == 0) conocer(s);
                else empezar(s);
            });
            contenido.addView(sig, margen(8));
        }
        Button otra = boton(tr(R.string.oi_otra, R.string.oi_otra_en), false);
        otra.setOnClickListener(v -> empezar(este));
        contenido.addView(otra, margen(4));
        Button cerrar = boton(tr(R.string.oi_terminar, R.string.oi_terminar_en), false);
        cerrar.setOnClickListener(v -> {
            callar();
            lista();
        });
        contenido.addView(cerrar, margen(4));
        findViewById(R.id.desplaza).scrollTo(0, 0);
    }

    // ---------- Vistas ----------

    private TextView texto(String t, int sp, int color) {
        TextView v = new TextView(this);
        v.setText(Sonidos.signos(this, t));
        v.setTextSize(sp);
        v.setTextColor(getColor(color));
        v.setLineSpacing(0, 1.1f);
        contenido.addView(v, margen(6));
        return v;
    }

    private Button boton(String t, boolean lleno) {
        MaterialButton b = lleno ? new MaterialButton(this)
                : new MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
        b.setAllCaps(false);
        b.setText(t);
        b.setTextSize(16);
        b.setInsetTop(0);
        b.setInsetBottom(0);
        return b;
    }

    private Button palabra(String w, String signo) {
        android.text.SpannableString s = new android.text.SpannableString(w + "\n/" + signo + "/");
        s.setSpan(new android.text.style.RelativeSizeSpan(0.7f), w.length(), s.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        Button b = boton("", false);
        b.setText(Sonidos.signos(this, s));
        b.setTextSize(21);
        b.setPadding(dp(4), 0, dp(4), 0);
        return b;
    }

    private void pintar(Button b, int fondo, int borde) {
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(fondo)));
        ((MaterialButton) b).setStrokeColor(android.content.res.ColorStateList.valueOf(getColor(borde)));
        ((MaterialButton) b).setStrokeWidth(dp(2));
    }

    private LinearLayout.LayoutParams margen(int arriba) {
        LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        l.topMargin = dp(arriba);
        return l;
    }

    private int dp(int v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }
}
