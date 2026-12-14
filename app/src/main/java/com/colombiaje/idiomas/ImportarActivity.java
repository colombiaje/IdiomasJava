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
        }
        if (uri == null && (texto == null || texto.trim().isEmpty())) {
            finish();
            return;
        }

        AlertDialog espera = new AlertDialog.Builder(this)
                .setMessage(R.string.importando).setCancelable(false).show();
        final Uri fu = uri;
        final String ft = texto, fa = asunto, mime = in.getType();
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
            final String fid = id, ferr = error;
            runOnUiThread(() -> {
                espera.dismiss();
                if (ferr != null) {
                    new AlertDialog.Builder(this).setTitle(R.string.importar_titulo_error)
                            .setMessage(ferr)
                            .setPositiveButton(android.R.string.ok, (x, y) -> finish())
                            .setOnCancelListener(x -> finish())
                            .show();
                } else {
                    startActivity(new Intent(this, LectorActivity.class)
                            .putExtra(LectorActivity.EXTRA_DOC, fid));
                    finish();
                }
            });
        }).start();
    }
}
