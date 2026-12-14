package com.colombiaje.idiomas;

import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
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

import java.util.ArrayList;
import java.util.List;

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
    }

    @Override
    protected void onResume() {
        super.onResume();
        recargar();
    }

    @SuppressWarnings("NotifyDataSetChanged")
    private void recargar() {
        docs.clear();
        docs.addAll(Biblioteca.listar(this));
        adapter.notifyDataSetChanged();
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
                    new AlertDialog.Builder(this).setTitle(R.string.importar_titulo_error)
                            .setMessage(ferr).setPositiveButton(android.R.string.ok, null).show();
                } else {
                    recargar();
                    abrir(fid);
                }
            });
        }).start();
    }

    private void confirmarBorrado(Biblioteca.Documento d) {
        if (Biblioteca.ID_TIMEO.equals(d.id)) return;
        new AlertDialog.Builder(this)
                .setTitle(R.string.borrar_titulo)
                .setMessage(getString(R.string.borrar_mensaje, d.titulo))
                .setPositiveButton(R.string.borrar_si, (x, y) -> {
                    Biblioteca.borrar(this, d.id);
                    recargar();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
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
