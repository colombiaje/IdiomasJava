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
        c.setPadding(dp(2), dp(12), dp(2), dp(12));
        pintarCelda(c, estadoSimbolo(s));
        List<View> l = celdasPorIpa.get(s.ipa);
        if (l == null) celdasPorIpa.put(s.ipa, l = new java.util.ArrayList<>());
        l.add(c);
        TextView sim = new TextView(this);
        sim.setText(s.ipa);
        sim.setTextSize(22);
        sim.setTypeface(Typeface.SERIF);
        sim.setTextColor(getColor(R.color.encabezado_fondo));
        sim.setGravity(Gravity.CENTER);
        // Solo el signo: la palabra de ejemplo va en la ficha (toque largo), donde suena la palabra
        c.addView(sim);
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
        List<Runnable> repintar = new java.util.ArrayList<>();
        repintar.add(() -> pintarBoton(btnSonido, estadoSimbolo(s)));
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
            repintar.add(() -> pintarBoton(b, estadoPalabra(Sonidos.sinMarcas(e))));
        }
        v.addView(ejemplos);
        TextView nota = new TextView(this);
        nota.setTextSize(12);
        nota.setTextColor(getColor(R.color.texto_lectura));
        nota.setPadding(0, dp(8), 0, 0);
        v.addView(nota);
        repintar.add(() -> nota.setText(valoracion(s)));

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
            repintar.add(() -> pintarBoton(a, estadoPalabra(s.parPalabra)));
            Button b = boton(s.parOtra + "  /" + s.parIpa + "/");
            b.setAllCaps(false);
            b.setOnClickListener(x -> oirPalabra(s.parOtra));
            par.addView(b);
            repintar.add(() -> pintarBoton(b, estadoPalabra(s.parOtra)));
            v.addView(par);
        }

        String otras = Sonidos.enOtrasFuentes(s.ipa);
        if (otras != null) {
            TextView of = new TextView(this);
            of.setText(getString(R.string.son_otras_fuentes, otras));
            of.setTextSize(12);
            of.setTextColor(getColor(R.color.dic_fuente));
            of.setPadding(0, dp(6), 0, 0);
            v.addView(of);
        }
        // Capas inglés / español (mismo interruptor y colores del lector): una sola explicación por capa
        androidx.appcompat.widget.SwitchCompat sw = new androidx.appcompat.widget.SwitchCompat(this);
        sw.setText(R.string.modo_ingles);
        sw.setTextSize(13);
        sw.setChecked(modoIngles);
        sw.setPadding(0, dp(10), 0, 0);
        v.addView(sw, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));

        // Capa inglés: la indicación en inglés (+ "Ver español" como ayuda extrema)
        LinearLayout capaEn = new LinearLayout(this);
        capaEn.setOrientation(LinearLayout.VERTICAL);
        TextView en = new TextView(this);
        en.setText(s.tipEn);
        en.setTextSize(14);
        en.setTextColor(getColor(R.color.dic_definicion));
        en.setPadding(0, dp(6), 0, 0);
        capaEn.addView(en);
        TextView ver = new TextView(this);
        ver.setText(R.string.ver_espanol);
        ver.setTextSize(13);
        ver.setTextColor(getColor(R.color.dic_espanol));
        ver.setPadding(0, dp(8), 0, 0);
        capaEn.addView(ver);
        v.addView(capaEn);

        // Capa español: la 📘 Guía (qué oyes, qué notar, error típico)
        LinearLayout capaEs = new LinearLayout(this);
        capaEs.setOrientation(LinearLayout.VERTICAL);
        String[] g = Sonidos.guia(this, s.ipa);
        TextView titulo = new TextView(this);
        titulo.setText(R.string.son_guia_titulo);
        titulo.setTextSize(14);
        titulo.setTextColor(getColor(R.color.encabezado_fondo));
        titulo.setPadding(0, dp(8), 0, 0);
        TextView cuerpo = new TextView(this);
        if (g != null) {
            SpannableStringBuilder sb = new SpannableStringBuilder();
            String[] etiquetas = {getString(R.string.son_guia_oyes), getString(R.string.son_guia_nota),
                    getString(R.string.son_guia_error)};
            for (int k = 0; k < 3; k++) {
                if (g[k] == null || g[k].isEmpty() || g[k].equals("—")) continue;
                if (sb.length() > 0) sb.append("\n");
                int ini = sb.length();
                sb.append(etiquetas[k]).append(" ");
                sb.setSpan(new StyleSpan(Typeface.BOLD), ini, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                sb.append(g[k]);
            }
            cuerpo.setText(sb);
        } else {
            cuerpo.setText(s.tipEs); // sin guía: la indicación en español
        }
        cuerpo.setTextSize(13);
        cuerpo.setTextColor(getColor(R.color.texto_lectura));
        cuerpo.setLineSpacing(0, 1.15f);
        cuerpo.setPadding(0, dp(4), 0, 0);
        capaEs.addView(titulo);
        capaEs.addView(cuerpo);
        v.addView(capaEs);

        final View fondoFicha = v;
        Runnable aplicarCapa = () -> {
            capaEn.setVisibility(modoIngles ? View.VISIBLE : View.GONE);
            capaEs.setVisibility(modoIngles ? View.GONE : View.VISIBLE);
            ver.setVisibility(modoIngles ? View.VISIBLE : View.GONE);
            fondoFicha.setBackgroundColor(getColor(modoIngles ? R.color.modo_ingles_panel : R.color.modo_es_panel));
            int acento = getColor(modoIngles ? R.color.modo_ingles_acento : R.color.modo_es_acento);
            int borde = getColor(modoIngles ? R.color.modo_ingles_borde : R.color.modo_es_borde);
            int[][] est = {{android.R.attr.state_checked}, {}};
            sw.setThumbTintList(new android.content.res.ColorStateList(est, new int[]{0xFFFFFFFF, acento}));
            sw.setTrackTintList(new android.content.res.ColorStateList(est, new int[]{acento, borde}));
            sw.setTextColor(acento);
        };
        ver.setOnClickListener(x -> { // ayuda extrema: la guía en español debajo del inglés
            capaEs.setVisibility(View.VISIBLE);
            ver.setVisibility(View.GONE);
        });
        sw.setOnCheckedChangeListener((b2, si) -> {
            modoIngles = si;
            getSharedPreferences("lector_modo", MODE_PRIVATE).edit().putBoolean("modo_ingles", si).apply();
            aplicarCapa.run();
        });
        aplicarCapa.run();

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
            voz.detener();
            alCambiarEstado = null;
        });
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

    /** Verde: voz humana (Wiktionary) · Rojo claro: voz sintética · Gris: diccionario sin cargar. */
    private int estadoPalabra(String w) {
        if ("falta".equals(estadoGuardado("p:" + w.toLowerCase(Locale.ROOT)))) return ROJO;
        if (!Diccionario.listo()) return GRIS;
        return Diccionario.audioDe(w) != null ? VERDE : ROJO;
    }

    private String valoracion(Sonidos.Sonido s) {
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
            case VERDE: sim = getString(R.string.son_val_alta); break;
            case AMARILLO: sim = getString(R.string.son_val_media); break;
            default: sim = getString(R.string.son_val_sin); break;
        }
        String ej = getString(R.string.son_val_ejemplos, v, palabras.size());
        if (r > 0) ej += " " + getString(R.string.son_val_sinteticos, r);
        if (g > 0) ej += " " + getString(R.string.son_val_pendientes, g);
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

    /** Palabra con voz humana (Wiktionary) si existe; si no, la voz de Android. */
    private void oirPalabra(String w) {
        String[] audio = Diccionario.listo() ? Diccionario.audioDe(w) : null;
        if (audio == null) {
            hablar(w);
            return;
        }
        voz.reproducir(audio[1], 1f, ok -> {
            if (ok) {
                String k = "p:" + w.toLowerCase(Locale.ROOT);
                if (estados.contains(k)) guardarEstado(k, "ok", null); // mejoró: vuelve a verde
                return;
            }
            hablar(w);
            clasificarFallo(audio[1], "p:" + w.toLowerCase(Locale.ROOT), null);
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
