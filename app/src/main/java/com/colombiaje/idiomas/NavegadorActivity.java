package com.colombiaje.idiomas;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.URLUtil;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsCompat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;

/**
 * Navegador dentro de Crátilo para buscar libros (Gutenberg, Standard Ebooks,
 * Wikisource, arXiv y enlaces propios). Al tocar un EPUB, PDF, TXT o DOCX se
 * descarga y se importa directamente; "Importar página" trae la página actual.
 */
public class NavegadorActivity extends AppCompatActivity {

    static final String EXTRA_URL = "url", EXTRA_NOMBRE = "nombre";
    private static final long MAX_BYTES = 60L * 1024 * 1024;

    private WebView web;
    private boolean descargando = false;

    @SuppressLint("SetJavaScriptEnabled")
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        WindowCompat.setDecorFitsSystemWindows(getWindow(), false);
        setContentView(R.layout.activity_navegador);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);
        aplicarMargenes();

        TextView titulo = findViewById(R.id.tvTitulo);
        titulo.setText(getIntent().getStringExtra(EXTRA_NOMBRE));
        ProgressBar progreso = findViewById(R.id.progreso);
        web = findViewById(R.id.web);

        WebSettings ws = web.getSettings();
        ws.setJavaScriptEnabled(true);   // Standard Ebooks y arXiv lo usan en sus búsquedas
        ws.setDomStorageEnabled(true);
        ws.setAllowFileAccess(false);
        ws.setAllowContentAccess(false);
        ws.setBuiltInZoomControls(true);
        ws.setDisplayZoomControls(false);

        web.setWebChromeClient(new WebChromeClient() {
            @Override
            public void onProgressChanged(WebView v, int p) {
                progreso.setProgress(p);
                progreso.setVisibility(p < 100 ? View.VISIBLE : View.INVISIBLE);
            }

            @Override
            public void onReceivedTitle(WebView v, String t) {
                if (t != null && !t.isEmpty()) titulo.setText(t);
            }
        });
        web.setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest req) {
                String url = req.getUrl().toString();
                String scheme = req.getUrl().getScheme();
                if (!"http".equals(scheme) && !"https".equals(scheme)) return true; // nada de intent:, file:...
                String tipo = tipoPorUrl(url);
                if (tipo != null) {
                    descargar(url, null, tipo);
                    return true;
                }
                return false;
            }
        });
        web.setDownloadListener((url, agente, disposicion, mime, largo) -> {
            String nombre = URLUtil.guessFileName(url, disposicion, mime);
            String tipo = Importador.tipo(nombre, mime);
            if (tipo.equals("?") || tipo.equals("doc")) {
                new AlertDialog.Builder(this).setMessage(getString(R.string.nav_no_importable, nombre))
                        .setPositiveButton(android.R.string.ok, null).show();
                return;
            }
            descargar(url, nombre, tipo);
        });

        findViewById(R.id.btnAtras).setOnClickListener(v -> atras());
        findViewById(R.id.btnCerrar).setOnClickListener(v -> finish());
        findViewById(R.id.btnImportarPagina).setOnClickListener(v -> importarPagina());
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                atras();
            }
        });

        if (savedInstanceState != null) web.restoreState(savedInstanceState);
        else web.loadUrl(getIntent().getStringExtra(EXTRA_URL));
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        web.saveState(out);
    }

    @Override
    protected void onDestroy() {
        if (web != null) {
            web.stopLoading();
            web.destroy();
        }
        super.onDestroy();
    }

    private void atras() {
        if (web.canGoBack()) web.goBack();
        else finish();
    }

    /**
     * Enlaces de descarga conocidos que el sitio no marca como descarga
     * (Gutenberg sirve el TXT como página; arXiv da el PDF sin extensión).
     */
    static String tipoPorUrl(String url) {
        Uri u = Uri.parse(url);
        String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
        String ruta = u.getPath() == null ? "" : u.getPath().toLowerCase(Locale.ROOT);
        if (ruta.endsWith(".epub") || ruta.matches(".*\\.epub3?(\\.(images|noimages))?$")
                || ruta.endsWith(".kepub.epub")) return "epub";
        if (ruta.endsWith(".pdf")) return "pdf";
        if (ruta.endsWith(".docx")) return "docx";
        if (host.endsWith("gutenberg.org") && ruta.matches(".*\\.txt(\\.utf-8)?$")) return "txt";
        if (host.endsWith("arxiv.org") && ruta.startsWith("/pdf/")) return "pdf";
        return null;
    }

    private void descargar(String url, String nombreDado, String tipo) {
        if (descargando) return;
        descargando = true;
        AlertDialog espera = new AlertDialog.Builder(this)
                .setMessage(R.string.nav_descargando).setCancelable(false).show();
        String cookies = CookieManager.getInstance().getCookie(url);
        String agente = web.getSettings().getUserAgentString();
        new Thread(() -> {
            File destino = null;
            String error = null;
            HttpURLConnection c = null;
            try {
                c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(15000);
                c.setReadTimeout(30000);
                c.setInstanceFollowRedirects(true);
                c.setRequestProperty("User-Agent", agente);
                if (cookies != null) c.setRequestProperty("Cookie", cookies);
                if (c.getResponseCode() != 200) throw new Exception("HTTP " + c.getResponseCode());
                String mime = c.getContentType();
                String nombre = nombreDado != null ? nombreDado
                        : URLUtil.guessFileName(url, c.getHeaderField("Content-Disposition"), mime);
                nombre = nombre.replaceAll("[^\\p{L}\\p{N} ._-]", "_");
                if (!nombre.toLowerCase(Locale.ROOT).endsWith("." + tipo)) nombre += "." + tipo;
                File dir = new File(getCacheDir(), "descargas");
                //noinspection ResultOfMethodCallIgnored
                dir.mkdirs();
                destino = new File(dir, nombre);
                long total = 0;
                try (InputStream in = c.getInputStream(); FileOutputStream out = new FileOutputStream(destino)) {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_BYTES) throw new Exception(getString(R.string.nav_muy_grande));
                        out.write(buf, 0, n);
                    }
                }
            } catch (Exception e) {
                error = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (destino != null) {
                    //noinspection ResultOfMethodCallIgnored
                    destino.delete();
                }
            } finally {
                if (c != null) c.disconnect();
            }
            final File f = destino;
            final String err = error;
            runOnUiThread(() -> {
                descargando = false;
                if (isFinishing()) return;
                espera.dismiss();
                if (err != null) {
                    Cerrar.en(new AlertDialog.Builder(this).setTitle(R.string.importar_titulo_error)
                            .setMessage(getString(R.string.nav_error_descarga, err))
                            .setPositiveButton(android.R.string.ok, null).show());
                    return;
                }
                startActivity(new Intent(this, ImportarActivity.class)
                        .putExtra(ImportarActivity.EXTRA_RUTA, f.getAbsolutePath())
                        .putExtra(ImportarActivity.EXTRA_MIME, mimeDe(tipo)));
            });
        }).start();
    }

    private static String mimeDe(String tipo) {
        switch (tipo) {
            case "pdf": return "application/pdf";
            case "epub": return "application/epub+zip";
            case "docx": return "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
            case "html": return "text/html";
            default: return "text/plain";
        }
    }

    private void importarPagina() {
        String url = web.getUrl();
        if (url == null || !url.startsWith("http")) return;
        Cerrar.en(new AlertDialog.Builder(this)
                .setTitle(R.string.nav_importar_pagina)
                .setMessage(getString(R.string.nav_importar_pagina_pregunta, web.getTitle()))
                .setPositiveButton(R.string.nav_importar, (d, w) ->
                        startActivity(new Intent(this, ImportarActivity.class)
                                .putExtra(ImportarActivity.EXTRA_URL, url)))
                .setNegativeButton(android.R.string.cancel, null)
                .show());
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
