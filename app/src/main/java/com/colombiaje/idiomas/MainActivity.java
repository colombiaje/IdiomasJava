package com.colombiaje.idiomas;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.text.format.Formatter;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.gms.auth.api.identity.AuthorizationResult;
import com.google.android.gms.auth.api.identity.Identity;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Inicio de Crátilo: biblioteca de lecturas y botón para agregar documentos. */
public class MainActivity extends AppCompatActivity {

    private static final String[] TIPOS = {
            "text/plain", "text/html", "application/pdf", "application/epub+zip",
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "application/msword", "application/xhtml+xml", "application/octet-stream"
    };

    private final List<Biblioteca.Documento> docs = new ArrayList<>();
    private RecyclerView.Adapter<VH> adapter;

    private final ActivityResultLauncher<String[]> selector =
            registerForActivityResult(new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri != null) importar(uri);
            });

    private Button btnDrive;
    private TextView tvSync;

    /** Pantalla de Google para elegir la cuenta y aceptar el permiso de Drive. */
    private final ActivityResultLauncher<IntentSenderRequest> autorizar =
            registerForActivityResult(new ActivityResultContracts.StartIntentSenderForResult(), r -> {
                try {
                    AuthorizationResult res = Identity.getAuthorizationClient(this)
                            .getAuthorizationResultFromIntent(r.getData());
                    if (res.getAccessToken() != null) {
                        Sincronizador.activar(this, true);
                        sincronizar();
                        return;
                    }
                } catch (Exception ignored) { }
                mostrarSync(getString(R.string.drive_cancelado));
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_main);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        aplicarMargenes();

        RecyclerView lista = findViewById(R.id.listaDocumentos);
        lista.setLayoutManager(new LinearLayoutManager(this));
        adapter = new RecyclerView.Adapter<VH>() {
            @NonNull
            @Override
            public VH onCreateViewHolder(@NonNull ViewGroup p, int t) {
                return new VH(LayoutInflater.from(p.getContext())
                        .inflate(R.layout.item_documento, p, false));
            }

            @Override
            public void onBindViewHolder(@NonNull VH h, int i) {
                Biblioteca.Documento d = docs.get(i);
                h.titulo.setText(d.titulo);
                h.autor.setText(d.autor);
                h.formato.setText(d.formato == null || d.formato.isEmpty() ? "—"
                        : d.formato.toUpperCase());
                h.itemView.setOnClickListener(v -> abrir(d.id));
                h.itemView.setOnLongClickListener(v -> {
                    confirmarBorrado(d);
                    return true;
                });
            }

            @Override
            public int getItemCount() {
                return docs.size();
            }
        };
        lista.setAdapter(adapter);

        findViewById(R.id.btnAgregar).setOnClickListener(v -> selector.launch(TIPOS));
        findViewById(R.id.btnSalirApp).setOnClickListener(v -> finishAffinity());
        findViewById(R.id.btnBuscarLibros).setOnClickListener(v -> abrirEnlaces());

        btnDrive = findViewById(R.id.btnDrive);
        tvSync = findViewById(R.id.tvSync);
        btnDrive.setOnClickListener(v -> {
            if (Sincronizador.activo(this)) sincronizar();
            else conectarDrive();
        });
        actualizarBotonDrive();
        findViewById(R.id.btnDiccionario).setOnClickListener(v -> abrirDiccionario());
    }

    // ---------- Base de enlaces (panel inferior) ----------

    private void abrirEnlaces() {
        com.google.android.material.bottomsheet.BottomSheetDialog hoja =
                new com.google.android.material.bottomsheet.BottomSheetDialog(this);
        float dp = getResources().getDisplayMetrics().density;
        int pad = (int) (16 * dp);
        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setPadding(pad, pad, pad, pad);

        TextView titulo = new TextView(this);
        titulo.setText(R.string.enl_titulo);
        titulo.setTextSize(20);
        titulo.setPadding(0, 0, (int) (36 * dp), 0); // sitio para la ✕
        titulo.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        caja.addView(titulo);
        TextView ayuda = new TextView(this);
        ayuda.setText(R.string.enl_ayuda);
        ayuda.setPadding(0, (int) (4 * dp), 0, (int) (8 * dp));
        caja.addView(ayuda);

        android.util.TypedValue fondo = new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground, fondo, true);
        for (Enlaces.Enlace e : Enlaces.todos(this)) {
            LinearLayout fila = new LinearLayout(this);
            fila.setOrientation(LinearLayout.VERTICAL);
            fila.setPadding(0, (int) (10 * dp), 0, (int) (10 * dp));
            fila.setBackgroundResource(fondo.resourceId);
            TextView n = new TextView(this);
            n.setText((e.propio ? "★ " : "") + e.nombre);
            n.setTextSize(17);
            n.setTextColor(getColor(R.color.titulo_texto));
            TextView d = new TextView(this);
            d.setText(e.descripcion);
            d.setTextSize(13);
            d.setMaxLines(2);
            fila.addView(n);
            fila.addView(d);
            fila.setOnClickListener(v -> {
                hoja.dismiss();
                startActivity(new Intent(this, NavegadorActivity.class)
                        .putExtra(NavegadorActivity.EXTRA_URL, e.url)
                        .putExtra(NavegadorActivity.EXTRA_NOMBRE, e.nombre));
            });
            if (e.propio) {
                fila.setOnLongClickListener(v -> {
                    new AlertDialog.Builder(this)
                            .setMessage(getString(R.string.enl_borrar_pregunta, e.nombre))
                            .setPositiveButton(R.string.enl_borrar, (x, y) -> {
                                Enlaces.borrar(this, e.url);
                                hoja.dismiss();
                                abrirEnlaces();
                            })
                            .setNegativeButton(android.R.string.cancel, null).show();
                    return true;
                });
            }
            caja.addView(fila);
        }
        Button agregar = new Button(this, null, androidx.appcompat.R.attr.borderlessButtonStyle);
        agregar.setText(R.string.enl_agregar);
        agregar.setOnClickListener(v -> {
            hoja.dismiss();
            agregarEnlace();
        });
        caja.addView(agregar);

        android.widget.ScrollView sv = new android.widget.ScrollView(this);
        sv.addView(caja);
        hoja.setContentView(Cerrar.hoja(hoja, sv));
        hoja.show();
    }

    private void agregarEnlace() {
        float dp = getResources().getDisplayMetrics().density;
        int pad = (int) (20 * dp);
        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setPadding(pad, pad / 2, pad, 0);
        android.widget.EditText nombre = new android.widget.EditText(this);
        nombre.setHint(R.string.enl_nombre);
        nombre.setSingleLine(true);
        android.widget.EditText url = new android.widget.EditText(this);
        url.setHint(R.string.enl_direccion);
        url.setSingleLine(true);
        url.setInputType(android.text.InputType.TYPE_CLASS_TEXT
                | android.text.InputType.TYPE_TEXT_VARIATION_URI);
        caja.addView(nombre);
        caja.addView(url);
        AlertDialog dlg = Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.enl_agregar)
                .setView(caja)
                .setPositiveButton(R.string.enl_guardar, null)
                .setNegativeButton(android.R.string.cancel, null)
                .show());
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String u = url.getText().toString().trim();
            if (!u.matches("(?i)^https?://\\S+$")) {
                url.setError(getString(R.string.enl_direccion_invalida));
                return;
            }
            String n = nombre.getText().toString().trim();
            Enlaces.agregar(this, n.isEmpty() ? android.net.Uri.parse(u).getHost() : n, u);
            dlg.dismiss();
            abrirEnlaces();
        });
    }

    // ---------- Diccionario completo (descarga con aviso) ----------

    private void abrirDiccionario() {
        AlertDialog espera = new AlertDialog.Builder(this)
                .setMessage(R.string.dic_consultando).setCancelable(true).show();
        new Thread(() -> {
            Diccionario.cargar(getApplicationContext());
            String[] instalado = Diccionario.infoCompleto();
            DescargaDiccionario.Info info = DescargaDiccionario.consultar();
            runOnUiThread(() -> {
                if (isFinishing() || !espera.isShowing()) return;
                espera.dismiss();
                mostrarDialogoDiccionario(instalado, info);
            });
        }).start();
    }

    private void mostrarDialogoDiccionario(String[] instalado, DescargaDiccionario.Info info) {
        AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle(R.string.dic_titulo);
        if (instalado == null) {
            if (info == null) {
                b.setMessage(R.string.dic_sin_conexion).setPositiveButton(R.string.dic_cerrar, null);
            } else {
                b.setMessage(getString(R.string.dic_ofrecer, tamano(info.tamano), info.fecha))
                        .setPositiveButton(R.string.dic_descargar, (d, w) -> descargarDiccionario(info))
                        .setNegativeButton(android.R.string.cancel, null);
            }
        } else {
            String m = getString(R.string.dic_instalado, instalado[0], instalado[1]);
            if (info != null) m += getString(R.string.dic_servidor, info.fecha, tamano(info.tamano));
            b.setMessage(m)
                    .setNegativeButton(R.string.dic_borrar, (d, w) -> {
                        DescargaDiccionario.borrar(this);
                        mostrarSync(getString(R.string.dic_borrado));
                    })
                    .setNeutralButton(R.string.dic_cerrar, null);
            if (info != null) {
                b.setPositiveButton(R.string.dic_redescargar, (d, w) -> descargarDiccionario(info));
            }
        }
        Cerrar.en(b.show());
    }

    private String tamano(long bytes) {
        return bytes > 0 ? Formatter.formatShortFileSize(this, bytes) : "?";
    }

    private void descargarDiccionario(DescargaDiccionario.Info info) {
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        LinearLayout caja = new LinearLayout(this);
        caja.setOrientation(LinearLayout.VERTICAL);
        caja.setPadding(pad, pad / 2, pad, 0);
        ProgressBar barra = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        barra.setMax(1000);
        TextView texto = new TextView(this);
        caja.addView(barra);
        caja.addView(texto);

        AtomicBoolean cancelado = new AtomicBoolean(false);
        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle(R.string.dic_descargando)
                .setView(caja)
                .setCancelable(false)
                .setNegativeButton(android.R.string.cancel, (d, w) -> cancelado.set(true))
                .show();
        final long[] ultimo = {0};
        new Thread(() -> {
            String error = DescargaDiccionario.descargar(getApplicationContext(), info, (n, total) -> {
                long ahora = System.currentTimeMillis();
                if (ahora - ultimo[0] < 200) return; // no saturar la pantalla
                ultimo[0] = ahora;
                runOnUiThread(() -> {
                    if (total > 0) barra.setProgress((int) (n * 1000 / total));
                    texto.setText(getString(R.string.dic_progreso, tamano(n), tamano(total)));
                });
            }, cancelado);
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (dlg.isShowing()) dlg.dismiss();
                if (error == null) {
                    String[] i = Diccionario.infoCompleto();
                    mostrarSync(getString(R.string.dic_listo, i == null ? "?" : i[0]));
                } else if (!error.isEmpty()) {
                    Cerrar.en(new AlertDialog.Builder(this).setTitle(R.string.dic_titulo)
                            .setMessage(getString(R.string.dic_error, error))
                            .setPositiveButton(android.R.string.ok, null).show());
                }
            });
        }).start();
    }

    // ---------- Google Drive ----------

    private void actualizarBotonDrive() {
        boolean on = Sincronizador.activo(this);
        btnDrive.setText(on ? R.string.drive_sincronizar : R.string.drive_conectar);
        long u = Sincronizador.ultima(this);
        if (on && u > 0 && tvSync.getVisibility() != View.VISIBLE) {
            mostrarSync(getString(R.string.drive_ultima, cuando(u)));
        }
    }

    private void conectarDrive() {
        Identity.getAuthorizationClient(this).authorize(Sincronizador.solicitud())
                .addOnSuccessListener(res -> {
                    if (res.hasResolution() && res.getPendingIntent() != null) {
                        autorizar.launch(new IntentSenderRequest.Builder(
                                res.getPendingIntent().getIntentSender()).build());
                    } else {
                        Sincronizador.activar(this, true);
                        sincronizar();
                    }
                })
                .addOnFailureListener(e -> mostrarSync(getString(R.string.drive_error,
                        e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage())));
    }

    private boolean sincronizando = false;

    private void sincronizar() {
        if (sincronizando) return;
        sincronizando = true;
        actualizarBotonDrive();
        mostrarSync(getString(R.string.drive_sincronizando));
        new Thread(() -> {
            Sincronizador.Resumen r = Sincronizador.sincronizar(this);
            runOnUiThread(() -> {
                sincronizando = false;
                if (r.error != null) {
                    mostrarSync(getString(R.string.drive_error, r.error));
                } else {
                    mostrarSync(getString(R.string.drive_ok, cuando(System.currentTimeMillis()),
                            r.subidos, r.bajados, r.borrados));
                }
                recargar();
            });
        }).start();
    }

    private void mostrarSync(String t) {
        tvSync.setText(t);
        tvSync.setVisibility(View.VISIBLE);
    }

    private static String cuando(long ms) {
        return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(ms));
    }

    @Override
    protected void onResume() {
        super.onResume();
        recargar();
        if (Sincronizador.activo(this)) sincronizar();
    }

    @SuppressWarnings("NotifyDataSetChanged")
    private void recargar() {
        docs.clear();
        docs.addAll(Biblioteca.listar(this));
        adapter.notifyDataSetChanged();
        actualizarRepaso();
        actualizarCanciones();
    }

    /** Tarjeta "Repasar": cuántas tocan hoy (oculta si no hay nada guardado). */
    private void actualizarRepaso() {
        View tarjeta = findViewById(R.id.tarjetaRepaso);
        int total = Vocabulario.total(this);
        if (total == 0) {
            tarjeta.setVisibility(View.GONE);
            return;
        }
        int hoy = Vocabulario.pendientes(this).size();
        ((TextView) findViewById(R.id.tvRepaso)).setText(hoy > 0
                ? getString(R.string.voc_banner, hoy) : getString(R.string.voc_banner_al_dia));
        ((TextView) findViewById(R.id.tvRepasoTotal)).setText(getString(R.string.voc_total, total));
        tarjeta.setVisibility(View.VISIBLE);
        tarjeta.setOnClickListener(v -> startActivity(new Intent(this, RepasoActivity.class)));
    }

    /** Tarjeta "Canciones" (método §7.4): siempre visible, con el número de canciones. */
    private void actualizarCanciones() {
        int n = Canciones.listar(this).size();
        ((TextView) findViewById(R.id.tvCancionesTotal)).setText(n > 0 ? String.valueOf(n) : "");
        findViewById(R.id.tarjetaCanciones).setOnClickListener(v ->
                startActivity(new Intent(this, CancionesActivity.class)));
        findViewById(R.id.tarjetaSonidos).setOnClickListener(v ->
                startActivity(new Intent(this, SonidosActivity.class)));
    }

    private void abrir(String id) {
        startActivity(new Intent(this, LectorActivity.class).putExtra(LectorActivity.EXTRA_DOC, id));
    }

    private void importar(Uri uri) {
        AlertDialog espera = new AlertDialog.Builder(this)
                .setMessage(R.string.importando).setCancelable(false).show();
        new Thread(() -> {
            String id = null, error = null;
            try {
                Importador.Resultado r = Importador.desdeUri(this, uri, null);
                id = Biblioteca.guardar(this, r.titulo, r.autor, r.formato, r.parrafos);
            } catch (Importador.ErrorImportacion e) {
                error = e.getMessage();
            } catch (Throwable e) {
                error = getString(R.string.importar_error, e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            }
            final String fid = id, ferr = error;
            runOnUiThread(() -> {
                espera.dismiss();
                if (ferr != null) {
                    Cerrar.en(new AlertDialog.Builder(this).setTitle(R.string.importar_titulo_error)
                            .setMessage(ferr).setPositiveButton(android.R.string.ok, null).show());
                } else {
                    recargar();
                    abrir(fid); // al volver al inicio, onResume sincroniza
                }
            });
        }).start();
    }

    private void confirmarBorrado(Biblioteca.Documento d) {
        if (Biblioteca.ID_TIMEO.equals(d.id)) return;
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.borrar_titulo)
                .setMessage(getString(R.string.borrar_mensaje, d.titulo))
                .setPositiveButton(R.string.borrar_si, (x, y) -> {
                    Biblioteca.borrar(this, d.id);
                    recargar();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show());
    }

    private void aplicarMargenes() {
        View raiz = findViewById(R.id.raiz);
        View enc = findViewById(R.id.encabezado);
        View barra = findViewById(R.id.barraInferior);
        int top = enc.getPaddingTop(), bottom = barra.getPaddingBottom();
        ViewCompat.setOnApplyWindowInsetsListener(raiz, (v, insets) -> {
            Insets b = insets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            v.setPadding(b.left, 0, b.right, 0);
            enc.setPadding(enc.getPaddingLeft(), top + b.top, enc.getPaddingRight(), enc.getPaddingBottom());
            barra.setPadding(barra.getPaddingLeft(), barra.getPaddingTop(), barra.getPaddingRight(),
                    bottom + b.bottom);
            return WindowInsetsCompat.CONSUMED;
        });
    }

    static class VH extends RecyclerView.ViewHolder {
        final TextView titulo, autor, formato;

        VH(View v) {
            super(v);
            titulo = v.findViewById(R.id.tvTitulo);
            autor = v.findViewById(R.id.tvAutor);
            formato = v.findViewById(R.id.tvFormato);
        }
    }
}
