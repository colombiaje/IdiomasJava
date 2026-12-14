package com.colombiaje.idiomas;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.method.LinkMovementMethod;
import android.text.style.BackgroundColorSpan;
import android.text.style.ClickableSpan;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.materialswitch.MaterialSwitch;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.BreakIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lector (fase 1, paso 1): muestra el Timeo por párrafos. Tocar una palabra
 * la selecciona, la pronuncia con la voz de Android y muestra su frase.
 * Botones: repetir palabra, leer frase, leer párrafo; interruptor "Lento".
 * Recuerda el párrafo donde se quedó.
 */
public class LectorActivity extends AppCompatActivity {

    private static final String ARCHIVO = "lecturas/timaeus-jowett.json";
    private static final String PREFS = "lector";
    private static final String KEY_POSICION = "posicion_timeo";
    private static final int COLOR_SELECCION = 0x66FFC107; // ámbar translúcido

    private final List<String> parrafos = new ArrayList<>();
    private RecyclerView lista;
    private LinearLayoutManager layoutManager;
    private ParrafoAdapter adapter;

    private TextToSpeech tts;
    private boolean ttsListo = false;

    private TextView tvPalabra, tvFrase;
    private MaterialSwitch swLento;

    // Selección actual
    private int selParrafo = -1, selInicio = -1, selFin = -1;
    private String selPalabra = null, selFrase = null;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_lector);

        tvPalabra = findViewById(R.id.tvPalabra);
        tvFrase = findViewById(R.id.tvFrase);
        swLento = findViewById(R.id.swLento);
        Button btnPalabra = findViewById(R.id.btnPalabra);
        Button btnFrase = findViewById(R.id.btnFrase);
        Button btnParrafo = findViewById(R.id.btnParrafo);
        Button btnDetener = findViewById(R.id.btnDetener);

        btnPalabra.setOnClickListener(v -> hablar(selPalabra));
        btnFrase.setOnClickListener(v -> hablar(selFrase));
        btnParrafo.setOnClickListener(v ->
                hablar(selParrafo >= 0 ? parrafos.get(selParrafo) : null));
        btnDetener.setOnClickListener(v -> { if (tts != null) tts.stop(); });

        cargarTexto();

        lista = findViewById(R.id.listaParrafos);
        layoutManager = new LinearLayoutManager(this);
        lista.setLayoutManager(layoutManager);
        adapter = new ParrafoAdapter();
        lista.setAdapter(adapter);

        int pos = getSharedPreferences(PREFS, MODE_PRIVATE).getInt(KEY_POSICION, 0);
        if (pos > 0 && pos < parrafos.size()) layoutManager.scrollToPosition(pos);

        iniciarVoz();
    }

    private void cargarTexto() {
        try (InputStream in = getAssets().open(ARCHIVO)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            JSONObject json = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            JSONArray arr = json.getJSONArray("paragraphs");
            for (int i = 0; i < arr.length(); i++) parrafos.add(arr.getString(i));
        } catch (Exception e) {
            Toast.makeText(this, getString(R.string.error_texto, e.getMessage()),
                    Toast.LENGTH_LONG).show();
        }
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
            ttsListo = true;
        });
    }

    private void hablar(String texto) {
        if (texto == null || texto.isEmpty()) {
            Toast.makeText(this, R.string.toque_palabra, Toast.LENGTH_SHORT).show();
            return;
        }
        if (!ttsListo) {
            Toast.makeText(this, R.string.voz_no_lista, Toast.LENGTH_SHORT).show();
            return;
        }
        tts.setSpeechRate(swLento.isChecked() ? 0.6f : 1.0f);
        // TTS de Android limita la longitud de cada enunciado: se parte por frases.
        int max = TextToSpeech.getMaxSpeechInputLength();
        tts.stop();
        if (texto.length() <= max) {
            tts.speak(texto, TextToSpeech.QUEUE_FLUSH, null, "u0");
            return;
        }
        BreakIterator it = BreakIterator.getSentenceInstance(Locale.US);
        it.setText(texto);
        int ini = it.first(), k = 0;
        for (int fin = it.next(); fin != BreakIterator.DONE; ini = fin, fin = it.next()) {
            tts.speak(texto.substring(ini, fin), TextToSpeech.QUEUE_ADD, null, "u" + (k++));
        }
    }

    private void seleccionar(int parrafo, int inicio, int fin) {
        int anterior = selParrafo;
        String texto = parrafos.get(parrafo);
        selParrafo = parrafo;
        selInicio = inicio;
        selFin = fin;
        selPalabra = texto.substring(inicio, fin);
        selFrase = fraseQueContiene(texto, inicio);

        tvPalabra.setText(selPalabra);
        tvFrase.setText(selFrase);
        hablar(selPalabra);

        if (anterior >= 0 && anterior != parrafo) adapter.notifyItemChanged(anterior);
        adapter.notifyItemChanged(parrafo);
    }

    private static String fraseQueContiene(String texto, int offset) {
        BreakIterator it = BreakIterator.getSentenceInstance(Locale.US);
        it.setText(texto);
        int fin = it.following(offset);
        int ini = it.previous();
        if (fin == BreakIterator.DONE) fin = texto.length();
        if (ini == BreakIterator.DONE) ini = 0;
        return texto.substring(ini, fin).trim();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (layoutManager != null) {
            getSharedPreferences(PREFS, MODE_PRIVATE).edit()
                    .putInt(KEY_POSICION, layoutManager.findFirstVisibleItemPosition())
                    .apply();
        }
    }

    @Override
    protected void onDestroy() {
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
                tv.setMovementMethod(LinkMovementMethod.getInstance());
                tv.setHighlightColor(Color.TRANSPARENT);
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
            BreakIterator it = BreakIterator.getWordInstance(Locale.US);
            it.setText(texto);
            int ini = it.first();
            for (int fin = it.next(); fin != BreakIterator.DONE; ini = fin, fin = it.next()) {
                if (!tieneLetra(texto, ini, fin)) continue;
                final int a = ini, b = fin;
                sp.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(@NonNull View widget) {
                        int pos = h.getBindingAdapterPosition();
                        if (pos != RecyclerView.NO_POSITION) seleccionar(pos, a, b);
                    }

                    @Override
                    public void updateDrawState(@NonNull TextPaint ds) {
                        // Sin subrayado ni color de enlace: se ve como texto normal.
                    }
                }, a, b, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            if (position == selParrafo && selInicio >= 0) {
                sp.setSpan(new BackgroundColorSpan(COLOR_SELECCION), selInicio, selFin,
                        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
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
