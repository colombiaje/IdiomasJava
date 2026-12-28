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
    private android.widget.Button btnOido;

    @Override
    protected void onResume() {
        super.onResume();
        btnOido.setText(getString(R.string.oi_boton, Oido.dominadas(this), Oido.contrastes(this).size()));
    }

    private VozHumana voz;
    private VozAzure azure;
    private long azureDesde = 0; // tras un fallo de Azure no se insiste en cada toque
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private boolean modoIngles;
    private LinearLayout contenido;

    // Semáforo de calidad del audio (según su origen)
    private static final int VERDE = 0, AMARILLO = 1, ROJO = 2, GRIS = 3;
    private android.content.SharedPreferences estados; // "s:ɪ" / "p:ship" → ok | falta
    private final java.util.Map<String, List<View>> celdasPorIpa = new java.util.HashMap<>();
    private Runnable alCambiarEstado; // repinta la ficha abierta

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
        estados = getSharedPreferences("sonidos_estado", MODE_PRIVATE);
        voz = new VozHumana(this);
        azure = new VozAzure(this);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                tts.setSpeechRate(0.8f);
                ttsListo = true;
            }
        });
        new Thread(() -> Diccionario.cargar(getApplicationContext())).start();

        btnOido = new com.google.android.material.button.MaterialButton(this);
        btnOido.setAllCaps(false);
        btnOido.setOnClickListener(v -> startActivity(new android.content.Intent(this, OidoActivity.class)));
        LinearLayout.LayoutParams lpOido = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpOido.setMargins(dp(14), dp(6), dp(14), 0);
        contenido.addView(btnOido, lpOido);

        TextView ayuda = new TextView(this);
        ayuda.setText(R.string.son_ayuda);
        ayuda.setTextSize(12);
        ayuda.setTextColor(getColor(R.color.modo_ingles_acento));
        ayuda.setPadding(dp(14), dp(8), dp(14), dp(2));
        contenido.addView(ayuda);
        TextView leyenda = new TextView(this);
        leyenda.setText(R.string.son_leyenda);
        leyenda.setTextSize(11);
        leyenda.setTextColor(getColor(R.color.dic_fuente));
        leyenda.setPadding(dp(14), 0, dp(14), dp(6));
        contenido.addView(leyenda);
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
        callar();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        voz.detener();
        azure.liberar();
        super.onDestroy();
    }

    // ---------- Pantalla ----------

    /** Sonidos de la palabra que se tocó en el diccionario. */
    private void mostrarPalabra(String ipa) {
        TextView t = new TextView(this);
        t.setText(Sonidos.signos(this, getString(R.string.son_de_palabra, ipa)));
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
        android.widget.FrameLayout c = new android.widget.FrameLayout(this);
        pintarCelda(c, estadoSimbolo(s));
        List<View> l = celdasPorIpa.get(s.ipa);
        if (l == null) celdasPorIpa.put(s.ipa, l = new java.util.ArrayList<>());
        l.add(c);
        TextView sim = new TextView(this);
        sim.setText(s.ipa);
        sim.setTextSize(25);
        sim.setTypeface(Typeface.SERIF);
        sim.setTextColor(getColor(R.color.signo_fonetico));
        sim.setGravity(Gravity.CENTER);
        sim.setPadding(dp(2), dp(12), dp(2), dp(12));
        // Solo el signo (el ejemplo va en la ficha) y su número de orden, pequeño, abajo a la derecha
        c.addView(sim, new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        TextView num = new TextView(this);
        num.setText(String.valueOf(Sonidos.orden(s)));
        num.setTextSize(10);
        num.setTextColor(getColor(R.color.dic_fuente));
        android.widget.FrameLayout.LayoutParams lpn = new android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT,
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM | Gravity.END);
        lpn.setMargins(0, 0, dp(6), dp(3));
        c.addView(num, lpn);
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

    private BottomSheetDialog fichaAbierta;

    private void abrirFicha(Sonidos.Sonido s) {
        // Si la ficha ya está abierta (‹ Anterior / Siguiente ›), se reemplaza el contenido sin cerrarla
        boolean reusar = fichaAbierta != null && fichaAbierta.isShowing();
        BottomSheetDialog d = reusar ? fichaAbierta : new BottomSheetDialog(this);
        if (reusar) callar();
        fichaAbierta = d;
        LinearLayout v = new LinearLayout(this);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(18), dp(10), dp(18), dp(22));
        List<Runnable> repintar = new java.util.ArrayList<>();

        // ‹ Anterior · n / total · Siguiente ›
        int pos = Sonidos.TODOS.indexOf(s), total = Sonidos.TODOS.size();
        LinearLayout nav = new LinearLayout(this);
        nav.setGravity(Gravity.CENTER_VERTICAL);
        Button ant = boton(getString(R.string.son_anterior));
        ant.setEnabled(pos > 0);
        ant.setAlpha(pos > 0 ? 1f : 0.35f);
        ant.setOnClickListener(x -> abrirFicha(Sonidos.TODOS.get(pos - 1)));
        TextView cuenta = new TextView(this);
        cuenta.setText(getString(R.string.son_posicion, pos + 1, total));
        cuenta.setTextSize(13);
        cuenta.setTextColor(getColor(R.color.dic_fuente));
        cuenta.setGravity(Gravity.CENTER);
        Button sig = boton(getString(R.string.son_siguiente));
        sig.setEnabled(pos < total - 1);
        sig.setAlpha(pos < total - 1 ? 1f : 0.35f);
        sig.setOnClickListener(x -> abrirFicha(Sonidos.TODOS.get(pos + 1)));
        nav.addView(ant);
        nav.addView(cuenta, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        nav.addView(sig);
        nav.addView(Cerrar.equis(this, d::cancel), new LinearLayout.LayoutParams(dp(40), dp(44)));
        v.addView(nav);

        // Signo · 🔊 Sonido · nombre (solo si dice algo distinto del signo)
        LinearLayout fila = new LinearLayout(this);
        fila.setGravity(Gravity.CENTER_VERTICAL);
        TextView sim = new TextView(this);
        sim.setText(s.ipa);
        sim.setTextSize(40);
        sim.setTypeface(Typeface.SERIF);
        sim.setTextColor(getColor(R.color.signo_fonetico));
        sim.setPadding(0, 0, dp(14), 0);
        fila.addView(sim);
        Button btnSonido = boton(getString(R.string.son_sonido));
        btnSonido.setOnClickListener(x -> oirSonido(s));
        fila.addView(btnSonido);
        repintar.add(() -> pintarBoton(btnSonido, estadoSimbolo(s)));
        if (!s.nombre.equals(s.ipa)) {
            TextView nombre = new TextView(this);
            nombre.setText(s.nombre);
            nombre.setTextSize(15);
            nombre.setTextColor(getColor(R.color.dic_fuente));
            nombre.setPadding(dp(10), 0, 0, 0);
            fila.addView(nombre);
        }
        v.addView(fila);

        // Ejemplos y par mínimo en el mismo bloque (se acomodan en una o dos filas)
        com.google.android.material.chip.ChipGroup palabras = new com.google.android.material.chip.ChipGroup(this);
        palabras.setChipSpacingHorizontal(dp(6));
        palabras.setChipSpacingVertical(dp(2));
        palabras.setPadding(0, dp(8), 0, 0);
        for (String e : s.ejemplos) {
            Button b = boton(null);
            b.setText(marcado(e));
            b.setOnClickListener(x -> oirPalabra(Sonidos.sinMarcas(e)));
            palabras.addView(b);
            repintar.add(() -> pintarBoton(b, estadoPalabra(Sonidos.sinMarcas(e))));
        }
        TextView etiquetaPar = new TextView(this);
        if (s.parPalabra != null) {
            etiquetaPar.setTextSize(13);
            etiquetaPar.setTextColor(getColor(R.color.encabezado_fondo));
            etiquetaPar.setGravity(Gravity.CENTER_VERTICAL);
            etiquetaPar.setMinHeight(dp(48));
            palabras.addView(etiquetaPar);
            Button a = boton(s.parPalabra + "  /" + s.ipa + "/");
            a.setOnClickListener(x -> oirPalabra(s.parPalabra));
            palabras.addView(a);
            repintar.add(() -> pintarBoton(a, estadoPalabra(s.parPalabra)));
            Button b = boton(s.parOtra + "  /" + s.parIpa + "/");
            b.setOnClickListener(x -> oirPalabra(s.parOtra));
            palabras.addView(b);
            repintar.add(() -> pintarBoton(b, estadoPalabra(s.parOtra)));
        }
        for (int k = 0; k < palabras.getChildCount(); k++) { // sin márgenes propios dentro del grupo
            View hijo = palabras.getChildAt(k);
            if (hijo.getLayoutParams() instanceof android.view.ViewGroup.MarginLayoutParams) {
                ((android.view.ViewGroup.MarginLayoutParams) hijo.getLayoutParams()).setMarginEnd(0);
            }
        }
        v.addView(palabras);

        // Interruptor de capa (el mismo modo del lector)
        androidx.appcompat.widget.SwitchCompat sw = new androidx.appcompat.widget.SwitchCompat(this);
        sw.setTextSize(13);
        sw.setChecked(modoIngles);
        sw.setPadding(0, dp(10), 0, 0);
        v.addView(sw, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        // Recuadro 1: 📘 Guía (mismo contenido en inglés o en español)
        TextView guia = recuadro();
        v.addView(guia);
        // Recuadro 2: valoración del sonido
        TextView val = recuadro();
        val.setTextColor(getColor(R.color.dic_fuente));
        v.addView(val);

        String[] g = Sonidos.guia(this, s.ipa);
        final View fondoFicha = v;
        Runnable aplicarCapa = () -> {
            boolean en = modoIngles;
            etiquetaPar.setText(en ? R.string.son_par_en : R.string.son_par);
            guia.setText(Sonidos.signos(this, textoGuia(s, g, en)));
            val.setText(valoracion(s, en));
            fondoFicha.setBackgroundColor(getColor(en ? R.color.modo_ingles_panel : R.color.modo_es_panel));
            int acento = getColor(en ? R.color.modo_ingles_acento : R.color.modo_es_acento);
            int borde = getColor(en ? R.color.modo_ingles_borde : R.color.modo_es_borde);
            int[][] est = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new android.content.res.ColorStateList(est, new int[]{0xFFFFFFFF, acento}));
            sw.setTrackTintList(new android.content.res.ColorStateList(est, new int[]{acento, borde}));
            sw.setText(en ? R.string.modo_ingles : R.string.modo_espanol);
            sw.setTextColor(acento);
        };
        repintar.add(aplicarCapa);
        sw.setOnCheckedChangeListener((b2, si) -> {
            modoIngles = si;
            getSharedPreferences("lector_modo", MODE_PRIVATE).edit().putBoolean("modo_ingles", si).apply();
            aplicarCapa.run();
        });

        // La ficha se abre completa; si algún día crece más que la pantalla, se desplaza
        androidx.core.widget.NestedScrollView desplazable = new androidx.core.widget.NestedScrollView(this);
        desplazable.addView(v);
        d.setContentView(desplazable);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(com.google.android.material.bottomsheet.BottomSheetBehavior.STATE_EXPANDED);
        alCambiarEstado = () -> {
            for (Runnable r : repintar) r.run();
        };
        alCambiarEstado.run();
        d.setOnDismissListener(x -> {
            callar();
            alCambiarEstado = null;
            if (fichaAbierta == d) fichaAbierta = null;
        });
        if (!reusar) d.show(); // en silencio: solo suena lo que se toque dentro
    }

    /** Recuadro blanco con borde suave para un bloque de texto de la ficha. */
    private TextView recuadro() {
        TextView t = new TextView(this);
        t.setTextSize(13);
        t.setTextColor(getColor(R.color.texto_lectura));
        t.setLineSpacing(0, 1.15f);
        t.setPadding(dp(12), dp(8), dp(12), dp(8));
        GradientDrawable f = new GradientDrawable();
        f.setColor(0xFFFFFFFF);
        f.setCornerRadius(dp(8));
        f.setStroke(dp(1), getColor(R.color.son_gris_borde));
        t.setBackground(f);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(10);
        t.setLayoutParams(lp);
        return t;
    }

    /** 📘 Guía en el idioma de la capa: título, otras fuentes y las tres partes. */
    private CharSequence textoGuia(Sonidos.Sonido s, String[] g, boolean en) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        int ini = sb.length();
        sb.append(getString(en ? R.string.son_guia_titulo_en : R.string.son_guia_titulo));
        sb.setSpan(new StyleSpan(Typeface.BOLD), ini, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(getColor(R.color.encabezado_fondo)), ini, sb.length(),
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        String otras = Sonidos.enOtrasFuentes(s.ipa, en);
        String[] etiquetas = en
                ? new String[]{getString(R.string.son_guia_oyes_en), getString(R.string.son_guia_nota_en),
                getString(R.string.son_guia_error_en)}
                : new String[]{getString(R.string.son_guia_oyes), getString(R.string.son_guia_nota),
                getString(R.string.son_guia_error)};
        for (int k = 0; k < 3; k++) {
            String texto = g == null ? null : g[en ? k + 3 : k];
            if (g == null && k == 1) texto = en ? s.tipEn : s.tipEs; // sin guía: la indicación de respaldo
            if (texto == null || texto.isEmpty() || texto.equals("—")) continue;
            sb.append("\n");
            int a = sb.length();
            sb.append(etiquetas[k]).append(" ");
            sb.setSpan(new StyleSpan(Typeface.BOLD), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.append(texto);
        }
        if (otras != null) {
            sb.append("\n");
            int a = sb.length();
            sb.append(getString(en ? R.string.son_otras_fuentes_en : R.string.son_otras_fuentes, otras));
            sb.setSpan(new ForegroundColorSpan(getColor(R.color.dic_fuente)), a, sb.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return sb;
    }

    private Button boton(String t) {
        com.google.android.material.button.MaterialButton b =
                new com.google.android.material.button.MaterialButton(this, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
        if (t != null) b.setText(Sonidos.signos(this, t));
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
        callar();
        voz.reproducir(url, 1f, ok -> {
            if (ok) {
                guardarEstado("s:" + s.ipa, "ok", s.ipa);
                return;
            }
            Toast.makeText(this, R.string.son_sin_sonido, Toast.LENGTH_SHORT).show();
            oirPalabra(Sonidos.sinMarcas(s.ejemplos[0]));
            clasificarFallo(url, "s:" + s.ipa, s.ipa);
        });
    }

    // ---------- Semáforo ----------

    /** Verde: grabación del sonido aislado · Amarillo: se oye en un ejemplo · Gris: sin confirmar. */
    private int estadoSimbolo(Sonidos.Sonido s) {
        if (s.url() == null) return AMARILLO;
        String e = estadoGuardado("s:" + s.ipa);
        return "ok".equals(e) ? VERDE : "falta".equals(e) ? AMARILLO : GRIS;
    }

    /** Verde: voz humana (Wiktionary) · Rojo claro: voz sintética (Azure o Android) · Gris: diccionario sin cargar. */
    private int estadoPalabra(String w) {
        if ("falta".equals(estadoGuardado("p:" + w.toLowerCase(Locale.ROOT)))) return ROJO;
        if (!Diccionario.listo()) return GRIS;
        String[] audio = Diccionario.audioDe(w);
        return audio != null && !prefiereAzure(audio) ? VERDE : ROJO;
    }

    private String valoracion(Sonidos.Sonido s) {
        return valoracion(s, false);
    }

    private String valoracion(Sonidos.Sonido s, boolean ingles) {
        int v = 0, r = 0, g = 0;
        List<String> palabras = new java.util.ArrayList<>();
        for (String e : s.ejemplos) palabras.add(Sonidos.sinMarcas(e));
        if (s.parPalabra != null) {
            palabras.add(s.parPalabra);
            palabras.add(s.parOtra);
        }
        for (String w : palabras) {
            int e = estadoPalabra(w);
            if (e == VERDE) v++;
            else if (e == ROJO) r++;
            else g++;
        }
        String sim;
        switch (estadoSimbolo(s)) {
            case VERDE: sim = getString(ingles ? R.string.son_val_alta_en : R.string.son_val_alta); break;
            case AMARILLO: sim = getString(ingles ? R.string.son_val_media_en : R.string.son_val_media); break;
            default: sim = getString(ingles ? R.string.son_val_sin_en : R.string.son_val_sin); break;
        }
        String ej = getString(ingles ? R.string.son_val_ejemplos_en : R.string.son_val_ejemplos, v, palabras.size());
        if (r > 0) ej += " " + getString(ingles ? R.string.son_val_sinteticos_en : R.string.son_val_sinteticos, r);
        if (g > 0) ej += " " + getString(ingles ? R.string.son_val_pendientes_en : R.string.son_val_pendientes, g);
        return sim + "\n" + ej;
    }

    private static final long VIGENCIA_FALTA_MS = 30L * 24 * 3600 * 1000;

    /** "falta" vale 30 días y solo para esta versión de la app; después se vuelve a comprobar. */
    private String estadoGuardado(String clave) {
        String e = estados.getString(clave, "");
        if (!"falta".equals(e)) return e;
        long cuando = estados.getLong(clave + "@t", 0);
        int version = estados.getInt(clave + "@v", -1);
        boolean vigente = System.currentTimeMillis() - cuando < VIGENCIA_FALTA_MS && version == versionApp();
        return vigente ? e : "";
    }

    private int versionApp() {
        try {
            return (int) getPackageManager().getPackageInfo(getPackageName(), 0).getLongVersionCode();
        } catch (Exception e) {
            return 0;
        }
    }

    private void guardarEstado(String clave, String valor, String ipa) {
        estados.edit().putString(clave, valor)
                .putLong(clave + "@t", System.currentTimeMillis())
                .putInt(clave + "@v", versionApp()).apply();
        if (ipa != null) {
            List<View> l = celdasPorIpa.get(ipa);
            Sonidos.Sonido s = Sonidos.buscar(ipa);
            if (l != null && s != null) for (View c : l) pintarCelda(c, estadoSimbolo(s));
        }
        if (alCambiarEstado != null) alCambiarEstado.run();
    }

    /** ¿Falta la grabación (permanente) o no hubo internet (transitorio, no se guarda)? */
    private void clasificarFallo(String url, String clave, String ipa) {
        new Thread(() -> {
            int codigo = -1;
            java.net.HttpURLConnection c = null;
            try {
                c = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
                c.setConnectTimeout(8000);
                c.setReadTimeout(8000);
                c.setRequestProperty("User-Agent", "Cratilo/1.0 (https://github.com/colombiaje/IdiomasJava)");
                codigo = c.getResponseCode();
            } catch (Exception ignored) {
            } finally {
                if (c != null) c.disconnect();
            }
            final int cod = codigo;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (cod == 404 || cod == 410) guardarEstado(clave, "falta", ipa);
            });
        }).start();
    }

    private void pintarCelda(View c, int estado) {
        GradientDrawable f = new GradientDrawable();
        f.setCornerRadius(dp(8));
        f.setColor(colorFondo(estado));
        f.setStroke(dp(1), colorBorde(estado));
        c.setBackground(f);
    }

    private void pintarBoton(Button b, int estado) {
        if (!(b instanceof com.google.android.material.button.MaterialButton)) return;
        com.google.android.material.button.MaterialButton m = (com.google.android.material.button.MaterialButton) b;
        m.setBackgroundTintList(android.content.res.ColorStateList.valueOf(colorFondo(estado)));
        m.setStrokeColor(android.content.res.ColorStateList.valueOf(colorBorde(estado)));
    }

    private int colorFondo(int e) {
        return getColor(e == VERDE ? R.color.son_verde : e == AMARILLO ? R.color.son_amarillo
                : e == ROJO ? R.color.son_rojo : R.color.son_gris);
    }

    private int colorBorde(int e) {
        return getColor(e == VERDE ? R.color.son_verde_borde : e == AMARILLO ? R.color.son_amarillo_borde
                : e == ROJO ? R.color.son_rojo_borde : R.color.son_gris_borde);
    }

    private void callar() {
        voz.detener();
        azure.detener();
        if (tts != null) tts.stop();
    }

    /** Esta tabla es de inglés americano: sin grabación humana de EE. UU., mejor Azure (si está en uso). */
    private boolean prefiereAzure(String[] audio) {
        return (audio == null || !"US".equals(audio[0])) && Azure.hablaAzure(this);
    }

    /** Palabra: voz humana de EE. UU.; si no hay, Azure; si no se puede, la humana británica o la voz de Android. */
    private void oirPalabra(String w) {
        callar();
        String[] audio = Diccionario.listo() ? Diccionario.audioDe(w) : null;
        if (Diccionario.listo() && prefiereAzure(audio)) {
            hablarAzure(w, () -> {
                if (audio != null) oirHumana(w, audio, () -> hablar(w));
                else hablar(w);
            });
        } else if (audio != null) {
            oirHumana(w, audio, () -> hablarAzure(w, () -> hablar(w)));
        } else {
            hablar(w);
        }
    }

    private void oirHumana(String w, String[] audio, Runnable siFalla) {
        voz.reproducir(audio[1], 1f, ok -> {
            if (ok) {
                String k = "p:" + w.toLowerCase(Locale.ROOT);
                if (estados.contains(k)) guardarEstado(k, "ok", null); // mejoró: vuelve a verde
                return;
            }
            siFalla.run();
            clasificarFallo(audio[1], "p:" + w.toLowerCase(Locale.ROOT), null);
        });
    }

    /** Palabra con la voz de Azure elegida: gasta sus letras una sola vez, luego queda en el equipo. */
    private void hablarAzure(String w, Runnable siFalla) {
        if (!Azure.hablaAzure(this) || System.currentTimeMillis() < azureDesde) {
            siFalla.run();
            return;
        }
        Limites.primeraVez(this, "voz_azure", () -> azure.leer(java.util.Collections.singletonList(w),
                Azure.voz(this), 0, 0, new VozAzure.Oyente() {
                    @Override
                    public void trozo(int i) { }

                    @Override
                    public void fin() { }

                    @Override
                    public void fallo(int i, Azure.Fallo x) {
                        // Como en el lector: sin red, 1 minuto; cuota, clave u otro, 10 minutos
                        azureDesde = System.currentTimeMillis()
                                + (x.texto == R.string.voz_az_sin_red ? 60_000 : 600_000);
                        Toast.makeText(SonidosActivity.this, x.detalle == null ? getString(x.texto)
                                : getString(x.texto, x.detalle), Toast.LENGTH_SHORT).show();
                        siFalla.run();
                    }
                }));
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
