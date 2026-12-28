package com.colombiaje.idiomas;

import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.List;

/**
 * Mis canciones (método §7.4): agregar audio propio (vinculado, no copiado)
 * + letra (LRC o TXT, copiada dentro de la app). Solo en este equipo.
 */
public class CancionesActivity extends AppCompatActivity {

    /** Canción nueva a medio crear (audio elegido, falta la letra). */
    private Uri audioNuevo;
    private String tituloNuevo;
    /** Canción existente a la que se le cambia el audio o la letra. */
    private String idDestino;

    private final ActivityResultLauncher<String[]> elegirAudio =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::audioElegido);
    private final ActivityResultLauncher<String[]> elegirLetra =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), this::letraElegida);

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_canciones);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        aplicarMargenes();
        findViewById(R.id.btnVolver).setOnClickListener(v -> finish());
        findViewById(R.id.btnAgregarCancion).setOnClickListener(v -> {
            idDestino = null;
            // El selector de Android no dice para qué es: se avisa que primero va el AUDIO
            Cerrar.en(new AlertDialog.Builder(this)
                    .setTitle(R.string.can_paso1_titulo)
                    .setMessage(R.string.can_paso1_msg)
                    .setPositiveButton(R.string.can_elegir_audio, (d, w) ->
                            elegirAudio.launch(new String[]{"audio/*"}))
                    .setNegativeButton(android.R.string.cancel, null).show());
        });
    }

    @Override
    protected void onResume() {
        super.onResume();
        mostrarLista();
    }

    // ---------- Lista ----------

    private void mostrarLista() {
        LinearLayout lista = findViewById(R.id.lista);
        lista.removeAllViews();
        List<Canciones.Cancion> canciones = Canciones.listar(this);
        findViewById(R.id.tvVacio).setVisibility(canciones.isEmpty() ? View.VISIBLE : View.GONE);
        int pad = dp(14);
        for (Canciones.Cancion k : canciones) {
            LinearLayout fila = new LinearLayout(this);
            fila.setOrientation(LinearLayout.VERTICAL);
            fila.setPadding(pad, dp(10), pad, dp(10));
            TypedValue tv = new TypedValue();
            getTheme().resolveAttribute(android.R.attr.selectableItemBackground, tv, true);
            fila.setBackgroundResource(tv.resourceId);

            TextView titulo = new TextView(this);
            titulo.setText(k.titulo);
            titulo.setTextSize(16);
            titulo.setTextColor(getColor(R.color.texto_lectura));

            TextView sub = new TextView(this);
            sub.setTextSize(12);
            boolean hay = Canciones.audioDisponible(this, k);
            if (!hay) {
                sub.setText(R.string.can_sin_audio);
                sub.setTextColor(getColor(R.color.grabar_rojo));
            } else {
                String[] pasos = getResources().getStringArray(R.array.can_pasos);
                String paso = pasos[Math.max(0, Math.min(pasos.length - 1, k.paso - 1))];
                sub.setText(k.sincronizada ? getString(R.string.can_sub_lrc, paso)
                        : getString(R.string.can_sub_txt));
                sub.setTextColor(getColor(k.sincronizada ? R.color.modo_ingles_acento : R.color.dic_etimologia));
            }
            fila.addView(titulo);
            fila.addView(sub);
            fila.setOnClickListener(v -> abrir(k));
            fila.setOnLongClickListener(v -> {
                opciones(k);
                return true;
            });
            lista.addView(fila);

            View linea = new View(this);
            linea.setBackgroundColor(getColor(R.color.titulo_fondo));
            lista.addView(linea, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)));
        }
        if (!canciones.isEmpty()) {
            TextView ayuda = new TextView(this);
            ayuda.setText(R.string.can_ayuda_lista);
            ayuda.setTextSize(12);
            ayuda.setGravity(Gravity.CENTER);
            ayuda.setTextColor(getColor(R.color.dic_fuente));
            ayuda.setPadding(pad, dp(12), pad, dp(12));
            lista.addView(ayuda);
        }
    }

    private void abrir(Canciones.Cancion k) {
        if (!Canciones.audioDisponible(this, k)) {
            new AlertDialog.Builder(this)
                    .setMessage(getString(R.string.can_audio_perdido, k.titulo))
                    .setPositiveButton(R.string.can_volver_elegir, (d, w) -> {
                        idDestino = k.id;
                        elegirAudio.launch(new String[]{"audio/*"});
                    })
                    .setNegativeButton(android.R.string.cancel, null).show();
            return;
        }
        startActivity(new Intent(this, CancionActivity.class).putExtra(CancionActivity.EXTRA_ID, k.id));
    }

    private void opciones(Canciones.Cancion k) {
        // "Borrar tiempos" no se ofrece si la letra vino en LRC: la alteraría
        String[] todas = getResources().getStringArray(R.array.can_opciones);
        boolean lrc = Canciones.esLrcOriginal(Canciones.letra(this, k.id));
        java.util.List<String> op = new java.util.ArrayList<>();
        java.util.List<Integer> accion = new java.util.ArrayList<>();
        for (int j = 0; j < todas.length; j++) {
            if (j == 2 && lrc) continue;
            op.add(todas[j]);
            accion.add(j);
        }
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(k.titulo)
                .setItems(op.toArray(new String[0]), (d, n) -> {
                    idDestino = k.id;
                    int i = accion.get(n);
                    if (i == 0) renombrar(k);
                    else if (i == 1) pedirLetra();
                    else if (i == 2) borrarTiempos(k);
                    else if (i == 3) elegirAudio.launch(new String[]{"audio/*"});
                    else confirmarQuitar(k);
                }).show());
    }

    private void renombrar(Canciones.Cancion k) {
        EditText et = new EditText(this);
        et.setText(k.titulo);
        et.setSelectAllOnFocus(true);
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.can_renombrar)
                .setView(conMargen(et))
                .setPositiveButton(android.R.string.ok, (d, w) -> {
                    String t = et.getText().toString().trim();
                    if (t.isEmpty()) return;
                    k.titulo = t;
                    Canciones.actualizar(this, k);
                    mostrarLista();
                })
                .setNegativeButton(android.R.string.cancel, null).show());
    }

    /** Deja la letra igual pero sin tiempos (los versos se vuelven a marcar al repetirlos). */
    private void borrarTiempos(Canciones.Cancion k) {
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.can_borrar_tiempos_conf, k.titulo))
                .setPositiveButton(R.string.can_borrar_tiempos, (d, w) -> {
                    java.util.List<Canciones.Linea> l = Canciones.analizar(Canciones.letra(this, k.id));
                    for (Canciones.Linea x : l) {
                        x.ms = -1;
                        x.fin = -1;
                    }
                    Canciones.guardarLetra(this, k, Canciones.aLrc(l));
                    Canciones.actualizar(this, k);
                    Toast.makeText(this, R.string.can_tiempos_borrados, Toast.LENGTH_SHORT).show();
                    mostrarLista();
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    private void confirmarQuitar(Canciones.Cancion k) {
        new AlertDialog.Builder(this)
                .setMessage(getString(R.string.can_quitar, k.titulo))
                .setPositiveButton(R.string.voc_quitar_si, (d, w) -> {
                    Canciones.borrar(this, k.id);
                    mostrarLista();
                })
                .setNegativeButton(android.R.string.cancel, null).show();
    }

    // ---------- Agregar / cambiar ----------

    private void audioElegido(Uri uri) {
        if (uri == null) return;
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Exception e) {
            Toast.makeText(this, R.string.can_sin_permiso, Toast.LENGTH_LONG).show();
            return;
        }
        if (idDestino != null) { // volver a elegir el audio de una canción existente
            Canciones.Cancion k = Canciones.obtener(this, idDestino);
            if (k != null) {
                k.audio = uri.toString();
                Canciones.actualizar(this, k);
                Toast.makeText(this, R.string.can_audio_cambiado, Toast.LENGTH_SHORT).show();
            }
            idDestino = null;
            mostrarLista();
            return;
        }
        audioNuevo = uri;
        tituloNuevo = nombreSinExtension(uri);
        pedirLetra();
    }

    /** Letra: elegir un archivo LRC/TXT o pegar el texto. */
    private void pedirLetra() {
        String titulo = tituloDestino();
        boolean nueva = idDestino == null && audioNuevo != null;
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(getString(nueva ? R.string.can_letra_titulo_nueva : R.string.can_letra_titulo_de, titulo))
                .setItems(getResources().getStringArray(R.array.can_letra_opciones), (d, i) -> {
                    if (i == 0) buscarLrclib(titulo);
                    else if (i == 1) elegirLetra.launch(new String[]{"text/*", "application/octet-stream", "*/*"});
                    else pegarLetra();
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelarNueva())
                .setOnCancelListener(d -> cancelarNueva())
                .show());
    }

    private String tituloDestino() {
        if (idDestino != null) {
            Canciones.Cancion k = Canciones.obtener(this, idDestino);
            if (k != null) return k.titulo;
        }
        return tituloNuevo == null ? "" : tituloNuevo;
    }

    // ---------- LRCLIB ----------

    private void buscarLrclib(String sugerido) {
        EditText et = new EditText(this);
        et.setSingleLine(true);
        et.setText(sugerido.replace('.', ' ').replace('_', ' ').replaceAll("\\s+", " ").trim());
        et.setSelectAllOnFocus(true);
        et.setHint(R.string.can_buscar_hint);
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.can_buscar_titulo)
                .setView(conMargen(et))
                .setPositiveButton(R.string.can_buscar, (d, w) -> {
                    String q = et.getText().toString().trim();
                    if (q.isEmpty()) {
                        pedirLetra();
                        return;
                    }
                    Toast.makeText(this, R.string.can_buscando, Toast.LENGTH_SHORT).show();
                    new Thread(() -> {
                        List<Lrclib.Resultado> r = null;
                        try {
                            r = Lrclib.buscar(q);
                        } catch (Exception ignored) { }
                        final List<Lrclib.Resultado> res = r;
                        runOnUiThread(() -> {
                            if (isFinishing()) return;
                            mostrarResultados(q, res);
                        });
                    }).start();
                })
                .setNegativeButton(android.R.string.cancel, (d, w) -> pedirLetra())
                .setOnCancelListener(d -> pedirLetra())
                .show());
    }

    private void mostrarResultados(String q, List<Lrclib.Resultado> res) {
        if (res == null) {
            Toast.makeText(this, R.string.can_sin_red, Toast.LENGTH_LONG).show();
            pedirLetra();
            return;
        }
        if (res.isEmpty()) {
            Toast.makeText(this, R.string.can_sin_resultados, Toast.LENGTH_LONG).show();
            buscarLrclib(q);
            return;
        }
        String[] items = new String[res.size()];
        for (int i = 0; i < res.size(); i++) {
            Lrclib.Resultado r = res.get(i);
            items[i] = (r.sincronizada != null ? "✓ LRC · " : getString(R.string.can_solo_texto) + " · ")
                    + r.pista + " — " + r.artista
                    + (r.duracion > 0 ? String.format(java.util.Locale.ROOT, " · %d:%02d", r.duracion / 60, r.duracion % 60) : "");
        }
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.can_resultados)
                .setItems(items, (d, i) -> usarLetra(res.get(i).letra()))
                .setNegativeButton(android.R.string.cancel, (d, w) -> buscarLrclib(q))
                .setOnCancelListener(d -> buscarLrclib(q))
                .show());
    }

    private void cancelarNueva() {
        if (audioNuevo != null) {
            try {
                getContentResolver().releasePersistableUriPermission(audioNuevo,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) { }
        }
        audioNuevo = null;
        idDestino = null;
    }

    private void letraElegida(Uri uri) {
        if (uri == null) {
            cancelarNueva();
            return;
        }
        String tipo = getContentResolver().getType(uri);
        if (tipo != null && (tipo.startsWith("audio/") || tipo.startsWith("video/"))) {
            Toast.makeText(this, R.string.can_letra_es_audio, Toast.LENGTH_LONG).show();
            pedirLetra(); // vuelve a pedir la letra sin perder el audio elegido
            return;
        }
        try {
            usarLetra(Canciones.leerUri(this, uri));
        } catch (Exception e) {
            Toast.makeText(this, R.string.can_letra_error, Toast.LENGTH_LONG).show();
            pedirLetra();
        }
    }

    private void pegarLetra() {
        EditText et = new EditText(this);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        et.setMinLines(6);
        et.setMaxLines(12);
        et.setGravity(Gravity.TOP);
        et.setHint(R.string.can_pegar_hint);
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.can_letra_pegar)
                .setView(conMargen(et))
                .setPositiveButton(android.R.string.ok, (d, w) -> usarLetra(et.getText().toString()))
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelarNueva())
                .setOnCancelListener(d -> cancelarNueva())
                .show());
    }

    private void usarLetra(String texto) {
        if (Canciones.analizar(texto).isEmpty()) {
            Toast.makeText(this, R.string.can_letra_vacia, Toast.LENGTH_LONG).show();
            cancelarNueva();
            return;
        }
        if (idDestino != null) { // cambiar la letra de una canción existente
            Canciones.Cancion k = Canciones.obtener(this, idDestino);
            if (k != null) {
                Canciones.guardarLetra(this, k, texto);
                Canciones.actualizar(this, k);
            }
            idDestino = null;
            mostrarLista();
            return;
        }
        if (audioNuevo == null) return;
        String id = Canciones.agregar(this, tituloNuevo, audioNuevo, texto);
        audioNuevo = null;
        startActivity(new Intent(this, CancionActivity.class).putExtra(CancionActivity.EXTRA_ID, id));
    }

    private String nombreSinExtension(Uri uri) {
        String n = null;
        try (Cursor c = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (c != null && c.moveToFirst()) n = c.getString(0);
        } catch (Exception ignored) { }
        if (n == null || n.isEmpty()) n = getString(R.string.can_sin_titulo);
        int p = n.lastIndexOf('.');
        return p > 0 ? n.substring(0, p) : n;
    }

    // ---------- Utilidades ----------

    private View conMargen(View v) {
        LinearLayout l = new LinearLayout(this);
        l.setPadding(dp(20), dp(8), dp(20), 0);
        l.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT));
        return l;
    }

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
