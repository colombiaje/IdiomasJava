package com.colombiaje.idiomas;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

/**
 * Recibe "Compartir → Crátilo" (archivo, texto o enlace) y "Abrir con Crátilo".
 * Importa a la biblioteca y abre el lector.
 */
public class ImportarActivity extends AppCompatActivity {

    /** Uso interno (navegador de la app): archivo ya descargado y su tipo. */
    static final String EXTRA_RUTA = "ruta", EXTRA_MIME = "mime";
    /** Uso interno: importar la página web de esta dirección. */
    static final String EXTRA_URL = "url";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent in = getIntent();
        String accion = in.getAction();
        Uri uri = null;
        String texto = null, asunto = null;
        if (Intent.ACTION_SEND.equals(accion)) {
            if (Build.VERSION.SDK_INT >= 33) {
                uri = in.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class);
            } else {
                uri = in.getParcelableExtra(Intent.EXTRA_STREAM);
            }
            CharSequence t = in.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (t != null) texto = t.toString();
            asunto = in.getStringExtra(Intent.EXTRA_SUBJECT);
        } else if (Intent.ACTION_VIEW.equals(accion)) {
            uri = in.getData();
        } else if (in.hasExtra(EXTRA_RUTA)) {
            uri = Uri.fromFile(new java.io.File(in.getStringExtra(EXTRA_RUTA)));
        } else if (in.hasExtra(EXTRA_URL)) {
            texto = in.getStringExtra(EXTRA_URL);
        }
        if (uri == null && (texto == null || texto.trim().isEmpty())) {
            finish();
            return;
        }

        AlertDialog espera = new AlertDialog.Builder(this)
                .setMessage(R.string.importando).setCancelable(false).show();
        final Uri fu = uri;
        final String ft = texto, fa = asunto,
                mime = in.hasExtra(EXTRA_MIME) ? in.getStringExtra(EXTRA_MIME) : in.getType();
        final String rutaTemporal = in.getStringExtra(EXTRA_RUTA);
        new Thread(() -> {
            String id = null, error = null;
            try {
                Importador.Resultado r = fu != null
                        ? Importador.desdeUri(this, fu, mime)
                        : Importador.desdeTexto(ft, fa);
                id = Biblioteca.guardar(this, r.titulo, r.autor, r.formato, r.parrafos);
            } catch (Importador.ErrorImportacion e) {
                error = e.getMessage();
            } catch (Throwable e) {
                error = getString(R.string.importar_error, e.getClass().getSimpleName()
                        + (e.getMessage() == null ? "" : ": " + e.getMessage()));
            }
            if (rutaTemporal != null) {
                //noinspection ResultOfMethodCallIgnored
                new java.io.File(rutaTemporal).delete();
            }
            final String fid = id, ferr = error;
            runOnUiThread(() -> {
                espera.dismiss();
                if (ferr != null) {
                    Cerrar.en(new AlertDialog.Builder(this).setTitle(R.string.importar_titulo_error)
                            .setMessage(ferr)
                            .setPositiveButton(android.R.string.ok, (x, y) -> finish())
                            .setOnCancelListener(x -> finish())
                            .show());
                } else {
                    startActivity(new Intent(this, LectorActivity.class)
                            .putExtra(LectorActivity.EXTRA_DOC, fid));
                    finish();
                }
            });
        }).start();
    }
}
