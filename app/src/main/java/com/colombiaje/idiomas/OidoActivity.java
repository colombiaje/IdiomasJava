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
        findViewById(R.id.btnLimites).setOnClickListener(v -> Limites.mostrar(this, "oido"));
        getOnBackPressedDispatcher().addCallback(this, new androidx.activity.OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                atras();
            }
        });
        lista();
        String k = getIntent().getStringExtra(EXTRA_CONTRASTE);
        if (k != null) for (Oido.Contraste x : Oido.contrastes(this)) if (x.clave.equals(k)) empezar(x);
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

    private void lista() {
        contraste = null;
        titulo.setText(R.string.oi_titulo);
        contenido.removeAllViews();
        texto(getString(R.string.oi_elige), 14, R.color.texto_lectura);
        for (Oido.Contraste x : Oido.contrastes(this)) {
            Integer f = Oido.faltan(this, x.clave);
            List<Integer> h = Oido.historia(this, x.clave);
            String ult = h.isEmpty() ? "" : getString(R.string.oi_ultima, h.get(h.size() - 1), Oido.PREGUNTAS) + " · ";
            String estado = f == null ? getString(R.string.oi_nuevo)
                    : ult + (f <= 0 ? getString(R.string.oi_hoy) : cuando(f));
            Oido.Par p = x.pares.get(0);
            for (Oido.Par q : x.pares) if (q.a.equals("ship") || q.a.equals("cap") || q.a.equals("bed")
                    || q.a.equals("berry") || q.a.equals("ice")) p = q;
            Button b = boton("/" + x.signoA + "/ · /" + x.signoB + "/      " + p.a + " · " + p.b + "\n" + estado, false);
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setTextColor(getColor(f != null && f <= 0 ? R.color.dic_etimologia : R.color.primario));
            b.setOnClickListener(v -> empezar(x));
            contenido.addView(b, margen(6));
        }
        boolean az = conAzure();
        texto(getString(az ? R.string.oi_con_azure : R.string.oi_sin_azure), 12, R.color.dic_fuente);
    }

    private String cuando(int dias) {
        return dias == 1 ? getString(R.string.oi_manana) : getString(R.string.oi_en_dias, dias);
    }

    private boolean conAzure() {
        return Azure.activado(this) && Azure.hayClave(this);
    }

    // ---------- Sesión ----------

    private void empezar(Oido.Contraste x) {
        Limites.primeraVez(this, "oido", () -> {
            contraste = x;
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
        titulo.setText(getString(R.string.oi_titulo_con, contraste.signoA, contraste.signoB));
        contenido.removeAllViews();
        texto(getString(R.string.oi_cuenta, actual + 1, Oido.PREGUNTAS, aciertos), 13, R.color.dic_fuente);
        TextView lema = texto(getString(R.string.oi_lema), 15, R.color.modo_ingles_acento);
        lema.setGravity(Gravity.CENTER);

        MaterialButton oir = (MaterialButton) boton("🔊", false);
        oir.setTextSize(34);
        oir.setCornerRadius(dp(48));
        oir.setContentDescription(getString(R.string.oi_oir));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(96), dp(96));
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(12);
        contenido.addView(oir, lp);
        tvVoz = texto("", 12, R.color.dic_fuente);
        tvVoz.setGravity(Gravity.CENTER);
        texto(getString(R.string.oi_cual), 15, R.color.texto_lectura);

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
        sonar(p, p.esB, true);
        // Deja lista la siguiente para que no haya espera
        if (actual + 1 < preguntas.size()) {
            Pregunta s = preguntas.get(actual + 1);
            if (s.voz.equals(HUMANA)) humana.precargar(s.esB ? s.par.audioB : s.par.audioA);
        }
    }

    private String nombreVoz(String v) {
        return v.equals(HUMANA) ? getString(R.string.oi_voz_humana)
                : getString(R.string.voz_az_suena, Azure.nombreVoz(v));
    }

    /** Suena una de las dos palabras con la voz de la pregunta. */
    private void sonar(Pregunta p, boolean laB, boolean pregunta) {
        callar();
        final int esta = actual;
        final TextView tv = tvVoz;
        tv.setText(R.string.oi_cargando);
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
            Toast.makeText(this, R.string.oi_solo_humana, Toast.LENGTH_SHORT).show();
            sonar(p, laB, pregunta);
            return;
        }
        tvVoz.setText(R.string.oi_sin_audio);
        if (!pregunta || oida || respondida) return;
        if (++fallosAudio >= 3) {
            Toast.makeText(this, R.string.oi_sin_red, Toast.LENGTH_LONG).show();
            lista();
            return;
        }
        List<Oido.Par> otros = Oido.disponibles(this, contraste);
        p.par = otros.get(azar.nextInt(otros.size()));
        preguntar();
    }

    private void responder(Pregunta p, boolean eligioB) {
        if (respondida) {
            sonar(p, eligioB, false); // ya respondida: tocar una palabra la hace sonar, para comparar
            return;
        }
        if (!oida) {
            Toast.makeText(this, R.string.oi_primero_oye, Toast.LENGTH_SHORT).show();
            return;
        }
        respondida = true;
        p.bien = eligioB == p.esB;
        if (p.bien) aciertos++;
        pintar(p.esB ? btnB : btnA, R.color.son_verde, R.color.rep_hoy);
        if (!p.bien) pintar(eligioB ? btnB : btnA, R.color.son_rojo, R.color.grabar_rojo);
        String era = p.esB ? p.par.b : p.par.a;
        TextView t = texto(getString(p.bien ? R.string.oi_bien : R.string.oi_mal, era), 17,
                p.bien ? R.color.rep_hoy : R.color.grabar_rojo);
        t.setTypeface(null, Typeface.BOLD);
        texto(getString(R.string.oi_compara), 13, R.color.dic_fuente);
        if (!p.bien) {
            for (String s : Arrays.asList(contraste.signoA, contraste.signoB)) {
                String[] g = Sonidos.guia(this, s);
                if (g != null && g[1] != null && !g[1].equals("—")) {
                    texto("/" + s + "/  " + g[1], 14, R.color.texto_lectura);
                }
            }
        }
        Button sig = boton(getString(actual + 1 < preguntas.size() ? R.string.oi_siguiente : R.string.oi_ver), true);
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
        mal.setText(R.string.oi_descartar);
        mal.setOnClickListener(v -> {
            Oido.descartar(this, p.par);
            mal.setEnabled(false);
            mal.setText(R.string.oi_descartado);
        });
        contenido.addView(mal, margen(0));
        View desplaza = findViewById(R.id.desplaza);
        desplaza.post(() -> ((android.widget.ScrollView) desplaza).fullScroll(View.FOCUS_DOWN));
    }

    private void resultado() {
        int dias = Oido.terminar(this, contraste.clave, aciertos);
        final Oido.Contraste este = contraste;
        contenido.removeAllViews();
        TextView n = texto(getString(R.string.oi_de, aciertos, Oido.PREGUNTAS), 30, R.color.encabezado_fondo);
        n.setTypeface(null, Typeface.BOLD);
        texto(getString(aciertos >= Oido.META ? R.string.oi_logrado
                : aciertos >= 9 ? R.string.oi_cerca : R.string.oi_azar), 15, R.color.texto_lectura);
        texto(getString(R.string.oi_vuelve, cuando(dias)), 14, R.color.modo_ingles_acento);
        List<Integer> h = Oido.historia(this, este.clave);
        if (h.size() > 1) {
            StringBuilder s = new StringBuilder();
            for (int x : h) s.append(s.length() == 0 ? "" : " → ").append(x);
            texto(getString(R.string.oi_avance, s.toString(), Oido.PREGUNTAS), 14, R.color.texto_lectura);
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
        if (at > 0) texto(getString(R.string.oi_por_voz, hb, ht, ab, at), 13, R.color.dic_fuente);
        tvVoz = texto("", 12, R.color.dic_fuente);
        actual = -1; // los audios del repaso no pertenecen a ninguna pregunta
        respondida = true;
        if (!malas.isEmpty()) {
            texto(getString(R.string.oi_repasar), 14, R.color.texto_lectura);
            for (Pregunta p : malas) {
                LinearLayout f = new LinearLayout(this);
                Button a = palabra(p.par.a, este.signoA), b = palabra(p.par.b, este.signoB);
                a.setOnClickListener(v -> sonar(p, false, false));
                b.setOnClickListener(v -> sonar(p, true, false));
                LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(0, dp(64), 1);
                l.setMarginEnd(dp(8));
                f.addView(a, l);
                f.addView(b, new LinearLayout.LayoutParams(0, dp(64), 1));
                contenido.addView(f, margen(4));
            }
        }
        Button otra = boton(getString(R.string.oi_otra), false);
        otra.setOnClickListener(v -> empezar(este));
        contenido.addView(otra, margen(10));
        Button fin = boton(getString(R.string.oi_terminar), true);
        fin.setOnClickListener(v -> {
            callar();
            lista();
        });
        contenido.addView(fin, margen(4));
        findViewById(R.id.desplaza).scrollTo(0, 0);
    }

    // ---------- Vistas ----------

    private TextView texto(String t, int sp, int color) {
        TextView v = new TextView(this);
        v.setText(t);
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
        b.setText(s);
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
