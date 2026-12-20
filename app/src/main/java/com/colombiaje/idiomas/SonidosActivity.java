package com.colombiaje.idiomas;

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import com.google.android.material.bottomsheet.BottomSheetDialog;

import java.util.List;
import java.util.Locale;

/**
 * Botón Sonidos (método §7): los sonidos del inglés americano por grupos; cada uno abre su ficha
 * (sonido aislado, ejemplos con voz humana, par mínimo, cómo se articula).
 * Con EXTRA_IPA (desde el diccionario) muestra arriba los sonidos de esa palabra.
 */
public class SonidosActivity extends AppCompatActivity {

    static final String EXTRA_IPA = "ipa";

    private VozHumana voz;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private boolean modoIngles;
    private LinearLayout contenido;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_sonidos);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        aplicarMargenes();
        findViewById(R.id.btnVolver).setOnClickListener(v -> finish());
        contenido = findViewById(R.id.contenido);

        modoIngles = getSharedPreferences("lector_modo", MODE_PRIVATE).getBoolean("modo_ingles", false);
        voz = new VozHumana(this);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                tts.setSpeechRate(0.8f);
                ttsListo = true;
            }
        });
        new Thread(() -> Diccionario.cargar(getApplicationContext())).start();

        TextView ayuda = new TextView(this);
        ayuda.setText(R.string.son_ayuda);
        ayuda.setTextSize(12);
        ayuda.setTextColor(getColor(R.color.modo_ingles_acento));
        ayuda.setPadding(dp(14), dp(8), dp(14), dp(2));
        contenido.addView(ayuda);
        String ipa = getIntent().getStringExtra(EXTRA_IPA);
        if (ipa != null) mostrarPalabra(ipa);
        for (int g = 0; g < Sonidos.GRUPOS.length; g++) mostrarGrupo(g);
        TextView fuente = new TextView(this);
        fuente.setText(R.string.son_fuente);
        fuente.setTextSize(11);
        fuente.setTextColor(getColor(R.color.dic_fuente));
        fuente.setPadding(dp(16), dp(12), dp(16), 0);
        contenido.addView(fuente);
    }

    @Override
    protected void onPause() {
        super.onPause();
        voz.detener();
        if (tts != null) tts.stop();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        voz.detener();
        super.onDestroy();
    }

    // ---------- Pantalla ----------

    /** Sonidos de la palabra que se tocó en el diccionario. */
    private void mostrarPalabra(String ipa) {
        TextView t = new TextView(this);
        t.setText(getString(R.string.son_de_palabra, ipa));
        t.setTextSize(14);
        t.setTextColor(getColor(R.color.encabezado_fondo));
        t.setPadding(dp(14), dp(10), dp(14), dp(4));
        contenido.addView(t);
        HorizontalScrollView hs = new HorizontalScrollView(this);
        LinearLayout fila = new LinearLayout(this);
        fila.setPadding(dp(10), 0, dp(10), dp(8));
        List<String> partes = Sonidos.desglosar(ipa);
        for (String p : partes) {
            Sonidos.Sonido s = Sonidos.buscar(p);
            if (s == null) continue;
            View c = celda(s);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(72), LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMarginEnd(dp(6));
            fila.addView(c, lp);
        }
        hs.addView(fila);
        contenido.addView(hs);
    }

    private void mostrarGrupo(int g) {
        TextView sec = new TextView(this);
        sec.setText(Sonidos.GRUPOS[g]);
        sec.setTextSize(12);
        sec.setTextColor(getColor(R.color.dic_fuente));
        sec.setBackgroundColor(getColor(R.color.titulo_fondo));
        sec.setPadding(dp(14), dp(6), dp(14), dp(6));
        contenido.addView(sec);

        int cols = Math.max(4, (int) (getResources().getConfiguration().screenWidthDp / 95f));
        LinearLayout fila = null;
        int n = 0;
        for (Sonidos.Sonido s : Sonidos.TODOS) {
            if (s.grupo != g) continue;
            if (n % cols == 0) {
                fila = new LinearLayout(this);
                fila.setPadding(dp(8), dp(4), dp(8), dp(4));
                contenido.addView(fila);
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
            lp.setMargins(dp(3), 0, dp(3), 0);
            fila.addView(celda(s), lp);
            n++;
        }
        // completa la última fila para que las celdas no se estiren
        while (fila != null && n % cols != 0) {
            fila.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            n++;
        }
    }

    private View celda(Sonidos.Sonido s) {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setGravity(Gravity.CENTER);
        c.setPadding(dp(2), dp(8), dp(2), dp(8));
        GradientDrawable fondo = new GradientDrawable();
        fondo.setColor(0xFFFFFFFF);
        fondo.setCornerRadius(dp(8));
        fondo.setStroke(dp(1), getColor(R.color.titulo_fondo));
        c.setBackground(fondo);
        TextView sim = new TextView(this);
        sim.setText(s.ipa);
        sim.setTextSize(22);
        sim.setTypeface(Typeface.SERIF);
        sim.setTextColor(getColor(R.color.encabezado_fondo));
        sim.setGravity(Gravity.CENTER);
        TextView ej = new TextView(this);
        ej.setText(marcado(s.ejemplos[0]));
        ej.setTextSize(12);
        ej.setTextColor(getColor(R.color.dic_fuente));
        ej.setGravity(Gravity.CENTER);
        c.addView(sim);
        c.addView(ej);
        // toque corto: solo el sonido; toque largo: la ficha con toda la información
        c.setOnClickListener(v -> oirSonido(s));
        c.setOnLongClickListener(v -> {
            abrirFicha(s);
            return true;
        });
        return c;
    }

    /** "sh[i]p" → ship con la i en negrilla y color. */
    private CharSequence marcado(String ej) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int i = 0;
        while (i < ej.length()) {
            int a = ej.indexOf('[', i);
            if (a < 0) {
                sb.append(ej.substring(i));
                break;
            }
            int b = ej.indexOf(']', a);
            if (b < 0) b = ej.length();
            sb.append(ej, i, a);
            int ini = sb.length();
            sb.append(ej, a + 1, b);
            sb.setSpan(new StyleSpan(Typeface.BOLD), ini, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new ForegroundColorSpan(getColor(R.color.modo_ingles_acento)), ini, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            i = b + 1;
        }
        return sb;
    }

    // ---------- Ficha ----------

    private void abrirFicha(Sonidos.Sonido s) {
        BottomSheetDialog d = new BottomSheetDialog(this);
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(18), dp(14), dp(18), dp(22));
        v.setBackgroundColor(getColor(R.color.modo_ingles_panel));

        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        TextView sim = new TextView(this);
        sim.setText(s.ipa);
        sim.setTextSize(36);
        sim.setTypeface(Typeface.SERIF);
        sim.setTextColor(getColor(R.color.encabezado_fondo));
        sim.setPadding(0, 0, dp(14), 0);
        fila.addView(sim);
        Button btnSonido = boton(getString(R.string.son_sonido));
        btnSonido.setOnClickListener(x -> oirSonido(s));
        fila.addView(btnSonido);
        TextView nombre = new TextView(this);
        nombre.setText(s.nombre);
        nombre.setTextSize(12);
        nombre.setTextColor(getColor(R.color.dic_fuente));
        nombre.setPadding(dp(10), 0, 0, 0);
        fila.addView(nombre);
        v.addView(fila);

        LinearLayout ejemplos = new LinearLayout(this);
        ejemplos.setPadding(0, dp(10), 0, 0);
        for (String e : s.ejemplos) {
            Button b = boton(null);
            b.setText(marcado(e));
            b.setAllCaps(false);
            b.setOnClickListener(x -> oirPalabra(Sonidos.sinMarcas(e)));
            ejemplos.addView(b);
        }
        v.addView(ejemplos);

        if (s.parPalabra != null) {
            LinearLayout par = new LinearLayout(this);
            par.setGravity(Gravity.CENTER_VERTICAL);
            par.setPadding(0, dp(8), 0, 0);
            TextView t = new TextView(this);
            t.setText(R.string.son_par);
            t.setTextSize(13);
            t.setTextColor(getColor(R.color.encabezado_fondo));
            par.addView(t);
            Button a = boton(s.parPalabra + "  /" + s.ipa + "/");
            a.setAllCaps(false);
            a.setOnClickListener(x -> oirPalabra(s.parPalabra));
            par.addView(a);
            Button b = boton(s.parOtra + "  /" + s.parIpa + "/");
            b.setAllCaps(false);
            b.setOnClickListener(x -> oirPalabra(s.parOtra));
            par.addView(b);
            v.addView(par);
        }

        TextView en = new TextView(this);
        en.setText(s.tipEn);
        en.setTextSize(14);
        en.setTextColor(getColor(R.color.dic_definicion));
        en.setPadding(0, dp(10), 0, 0);
        v.addView(en);

        TextView es = new TextView(this);
        es.setText(s.tipEs);
        es.setTextSize(14);
        es.setTextColor(getColor(R.color.dic_espanol));
        es.setPadding(0, dp(6), 0, 0);
        // modo inglés: el español queda tras un toque (método §5.3)
        if (modoIngles) {
            es.setVisibility(View.GONE);
            TextView ver = new TextView(this);
            ver.setText(R.string.ver_espanol);
            ver.setTextSize(13);
            ver.setTextColor(getColor(R.color.dic_espanol));
            ver.setPadding(0, dp(8), 0, 0);
            ver.setOnClickListener(x -> {
                es.setVisibility(View.VISIBLE);
                ver.setVisibility(View.GONE);
            });
            v.addView(ver);
        }
        v.addView(es);

        d.setContentView(v);
        d.setOnDismissListener(x -> voz.detener());
        d.show(); // en silencio: solo suena lo que se toque dentro
    }

    private Button boton(String t) {
        com.google.android.material.button.MaterialButton b =
                new com.google.android.material.button.MaterialButton(this, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
        if (t != null) b.setText(t);
        b.setAllCaps(false);
        b.setTextSize(14);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMarginEnd(dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    // ---------- Audio ----------

    /** Sonido aislado (Wikimedia Commons, se guarda la primera vez); si no hay, el primer ejemplo. */
    private void oirSonido(Sonidos.Sonido s) {
        String url = s.url();
        if (url == null) {
            oirPalabra(Sonidos.sinMarcas(s.ejemplos[0]));
            return;
        }
        voz.reproducir(url, 1f, ok -> {
            if (ok) return;
            Toast.makeText(this, R.string.son_sin_sonido, Toast.LENGTH_SHORT).show();
            oirPalabra(Sonidos.sinMarcas(s.ejemplos[0]));
        });
    }

    /** Palabra con voz humana (Wiktionary) si existe; si no, la voz de Android. */
    private void oirPalabra(String w) {
        String[] audio = Diccionario.listo() ? Diccionario.audioDe(w) : null;
        if (audio == null) {
            hablar(w);
            return;
        }
        voz.reproducir(audio[1], 1f, ok -> {
            if (!ok) hablar(w);
        });
    }

    private void hablar(String w) {
        voz.detener();
        if (ttsListo) tts.speak(w, TextToSpeech.QUEUE_FLUSH, null, "son");
        else Toast.makeText(this, R.string.voz_no_lista, Toast.LENGTH_SHORT).show();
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
