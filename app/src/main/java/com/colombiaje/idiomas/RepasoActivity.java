package com.colombiaje.idiomas;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.BackgroundColorSpan;
import android.text.style.StyleSpan;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Repaso con repetición espaciada (método §7.3). La tarjeta muestra la
 * oración con un hueco y el significado en inglés; el usuario recuerda en
 * inglés, toca Mostrar (palabra, IPA y voz) y califica: Otra vez / Bien / Fácil.
 */
public class RepasoActivity extends AppCompatActivity {

    private final List<JSONObject> cola = new ArrayList<>();
    private int hechos = 0, total = 0;
    private JSONObject actual;
    private TextView tvContexto, tvDefinicion, tvRespuesta, tvFuente, tvPista, tvProgreso;
    private Button btnMostrar, btnOir;
    private View filaNotas;
    private TextToSpeech tts;
    private boolean ttsListo = false;
    private VozHumana voz;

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
        btnMostrar = findViewById(R.id.btnMostrar);
        btnOir = findViewById(R.id.btnOirRep);
        filaNotas = findViewById(R.id.filaNotas);

        voz = new VozHumana(this);
        tts = new TextToSpeech(this, s -> {
            if (s == TextToSpeech.SUCCESS) {
                tts.setLanguage(Locale.US);
                tts.setSpeechRate(0.85f);
                ttsListo = true;
            }
        });

        findViewById(R.id.btnVolver).setOnClickListener(v -> finish());
        btnMostrar.setOnClickListener(v -> mostrar());
        btnOir.setOnClickListener(v -> oir());
        findViewById(R.id.btnOtraVez).setOnClickListener(v -> calificar(Vocabulario.OTRA_VEZ));
        findViewById(R.id.btnBien).setOnClickListener(v -> calificar(Vocabulario.BIEN));
        findViewById(R.id.btnFacil).setOnClickListener(v -> calificar(Vocabulario.FACIL));
        findViewById(R.id.btnAbrirTexto).setOnClickListener(v -> abrirEnTexto());
        findViewById(R.id.btnQuitarRep).setOnClickListener(v -> quitar());

        cola.addAll(Vocabulario.pendientes(this));
        total = cola.size();
        // El diccionario (IPA, voz humana) se carga aparte
        new Thread(() -> Diccionario.cargar(getApplicationContext())).start();
        siguiente();
    }

    @Override
    protected void onDestroy() {
        if (tts != null) {
            tts.stop();
            tts.shutdown();
        }
        if (voz != null) voz.detener();
        super.onDestroy();
    }

    private void siguiente() {
        if (voz != null) voz.detener();
        if (tts != null) tts.stop();
        if (cola.isEmpty()) {
            actual = null;
            tvContexto.setText(total == 0 ? R.string.rep_nada : R.string.rep_fin);
            tvDefinicion.setText("");
            tvRespuesta.setVisibility(View.GONE);
            tvFuente.setText("");
            tvPista.setText("");
            tvProgreso.setText("");
            btnMostrar.setVisibility(View.GONE);
            filaNotas.setVisibility(View.GONE);
            btnOir.setVisibility(View.GONE);
            findViewById(R.id.btnAbrirTexto).setVisibility(View.GONE);
            findViewById(R.id.btnQuitarRep).setVisibility(View.GONE);
            return;
        }
        actual = cola.remove(0);
        tvProgreso.setText(getString(R.string.rep_progreso, Math.min(hechos + 1, total), total));
        boolean frase = "f".equals(actual.optString("tipo"));
        tvContexto.setText(conHueco(actual.optString("ctx"), actual.optString("t"), frase));
        String def = actual.optString("def", "");
        if (def.isEmpty()) {
            tvDefinicion.setText("");
        } else {
            SpannableStringBuilder sb = new SpannableStringBuilder("Meaning: ").append(def);
            sb.setSpan(new StyleSpan(Typeface.BOLD), 0, 8, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            tvDefinicion.setText(sb);
        }
        tvFuente.setText(actual.optString("docT", ""));
        tvPista.setText(frase ? R.string.rep_pista_frase : R.string.rep_pista);
        tvRespuesta.setVisibility(View.GONE);
        btnOir.setVisibility(View.GONE);
        btnMostrar.setVisibility(View.VISIBLE);
        filaNotas.setVisibility(View.GONE);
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
        if (actual == null) return;
        String t = actual.optString("t");
        tvContexto.setText(resaltado(actual.optString("ctx"), t));
        String ipa = "f".equals(actual.optString("tipo")) || !Diccionario.listo() ? null : Diccionario.ipa(t);
        tvRespuesta.setText(ipa == null ? t : t + "   " + ipa);
        tvRespuesta.setVisibility(View.VISIBLE);
        tvPista.setText("");
        btnMostrar.setVisibility(View.GONE);
        filaNotas.setVisibility(View.VISIBLE);
        btnOir.setVisibility(View.VISIBLE);
        oir();
    }

    /** Palabra: grabación humana si existe; frase o sin grabación: voz de Android. */
    private void oir() {
        if (actual == null) return;
        String t = actual.optString("t");
        String[] audio = "p".equals(actual.optString("tipo")) && Diccionario.listo()
                ? Diccionario.audioDe(t) : null;
        if (audio != null) {
            voz.reproducir(audio[1], 1.0f, ok -> {
                if (!ok) hablar(t);
            });
        } else {
            hablar(t);
        }
    }

    private void hablar(String t) {
        if (ttsListo) tts.speak(t, TextToSpeech.QUEUE_FLUSH, null, "rep");
    }

    private void calificar(int nota) {
        if (actual == null) return;
        int dias = Vocabulario.calificar(this, actual.optString("t"), nota);
        if (dias == 0) {
            // Otra vez: vuelve al final de esta sesión
            cola.add(actual);
        } else {
            hechos++;
        }
        siguiente();
    }

    private void abrirEnTexto() {
        if (actual == null) return;
        String t = actual.optString("t");
        int ini = actual.optInt("ini", 0);
        String doc = actual.optString("doc");
        if (doc.startsWith(Canciones.PREFIJO_DOC)) { // guardada desde una canción: abre en su línea
            String id = doc.substring(Canciones.PREFIJO_DOC.length());
            if (Canciones.obtener(this, id) == null) {
                Toast.makeText(this, R.string.can_no_esta, Toast.LENGTH_LONG).show();
                return;
            }
            startActivity(new Intent(this, CancionActivity.class)
                    .putExtra(CancionActivity.EXTRA_ID, id)
                    .putExtra(CancionActivity.EXTRA_LINEA, actual.optInt("par", 0)));
            return;
        }
        startActivity(new Intent(this, LectorActivity.class)
                .putExtra(LectorActivity.EXTRA_DOC, actual.optString("doc"))
                .putExtra(LectorActivity.EXTRA_IR_PARRAFO, actual.optInt("par", -1))
                .putExtra(LectorActivity.EXTRA_IR_INI, ini)
                .putExtra(LectorActivity.EXTRA_IR_FIN, ini + t.length()));
    }

    private void quitar() {
        if (actual == null) return;
        String t = actual.optString("t");
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.voc_quitar, t))
                .setPositiveButton(R.string.voc_quitar_si, (d, w) -> {
                    Vocabulario.borrar(this, t);
                    total = Math.max(0, total - 1);
                    siguiente();
                })
                .setNegativeButton(android.R.string.cancel, null).show();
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
