package com.colombiaje.idiomas;

import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Practicar pronunciación en la tarjeta de Repaso, después de mostrar la respuesta:
 * ② Grabarme → ③ Comparar → ④ Evaluar (opcional). Mismos pasos, textos y reglas del
 * Practicar del lector; guarda solo la última grabación de cada palabra o frase, en el
 * equipo: files/grabaciones/repaso/<id del texto>.m4a
 */
final class PracticaRepaso {

    interface Anfitrion {
        /** Detiene todo lo que suena (incluida esta práctica, con callar()). */
        void callarTodo();

        /** Voz modelo de lo guardado o, con completo, de su verso u oración; alTerminar cuando acaba de sonar. */
        void modelo(boolean completo, Runnable alTerminar);

        void pedirMicrofono();

        boolean ingles();

        /** Se encendió Azure o cambió la clave desde la práctica. */
        void azureCambio();

        /** Se abrió o se cerró el panel. */
        void cambio(boolean abierta);
    }

    private static final int SILENCIO_FINAL_MS = 1000, SIN_VOZ_MS = 5000, MAX_PALABRA_MS = 8000;

    private final AppCompatActivity a;
    private final Anfitrion casa;
    private final Grabadora grabadora;
    private final Handler h = new Handler(Looper.getMainLooper());
    private final View panel;
    private final TextView guia;
    private final Button btnGrabar, btnComparar, btnEvaluar;

    private final com.google.android.material.button.MaterialButtonToggleGroup unidad;
    private final Button btnCorto, btnCompleto;
    private String corto, completo; // la palabra o frase guardada, y su verso u oración (null si es lo mismo)
    private boolean cortoEsPalabra;
    private String texto; // lo que se practica ahora
    private boolean palabra, abierta, grabando, evaluando;
    private Runnable cuenta;
    private int turno = 0; // para no seguir una comparación que ya se detuvo
    private long inicio, ultimaVoz;
    private int nivelMin, nivelMax;

    PracticaRepaso(AppCompatActivity a, Anfitrion casa) {
        this.a = a;
        this.casa = casa;
        grabadora = new Grabadora(a);
        panel = a.findViewById(R.id.panelPractica);
        guia = a.findViewById(R.id.tvGuiaRep);
        btnGrabar = a.findViewById(R.id.btnGrabarRep);
        btnComparar = a.findViewById(R.id.btnCompararRep);
        btnEvaluar = a.findViewById(R.id.btnEvaluarRep);
        unidad = a.findViewById(R.id.grupoUnidadRep);
        btnCorto = a.findViewById(R.id.btnUnidadCorta);
        btnCompleto = a.findViewById(R.id.btnUnidadCompleta);
        unidad.addOnButtonCheckedListener((g, id, si) -> {
            if (!si || !abierta) return;
            casa.callarTodo();
            elegir(id == R.id.btnUnidadCompleta);
            actualizar();
        });
        android.widget.FrameLayout equis = a.findViewById(R.id.cerrarPractica);
        equis.addView(Cerrar.equis(a, this::cerrar));
        a.findViewById(R.id.btnConsumoRep).setOnClickListener(v -> PanelAzure.consumo(a, casa::azureCambio));
        btnGrabar.setOnClickListener(v -> {
            if (grabando) terminar();
            else casa.pedirMicrofono();
        });
        btnComparar.setOnClickListener(v -> comparar());
        btnEvaluar.setOnClickListener(v -> evaluar());
    }

    private String tr(int es, int en, Object... x) {
        return a.getString(casa.ingles() ? en : es, x);
    }

    boolean abierta() {
        return abierta;
    }

    /** Contando o grabando: la app no debe sonar. */
    boolean ocupada() {
        return cuenta != null || grabando;
    }

    void abrir(String t, boolean esPalabra, String entero, boolean cancion) {
        corto = t;
        cortoEsPalabra = esPalabra;
        completo = entero.isEmpty() || Vocabulario.clave(entero).equals(Vocabulario.clave(t)) ? null : entero;
        abierta = false;
        unidad.check(R.id.btnUnidadCorta);
        elegir(false);
        unidad.setVisibility(completo == null ? View.INVISIBLE : View.VISIBLE);
        btnCorto.setText(esPalabra ? tr(R.string.btn_palabra, R.string.btn_palabra_en)
                : tr(R.string.btn_frase, R.string.btn_frase_en));
        btnCompleto.setText(cancion ? tr(R.string.rep_verso, R.string.rep_verso_en)
                : tr(R.string.rep_oracion, R.string.rep_oracion_en));
        ((Button) a.findViewById(R.id.btnConsumoRep)).setText(tr(R.string.az_consumo, R.string.az_consumo_en));
        abierta = true;
        btnComparar.setText(tr(R.string.btn_paso_comparar, R.string.btn_paso_comparar_en));
        btnEvaluar.setText(tr(R.string.az_evaluar, R.string.az_evaluar_en));
        panel.setVisibility(View.VISIBLE);
        actualizar();
        casa.cambio(true);
    }

    private void elegir(boolean entero) {
        texto = entero && completo != null ? completo : corto;
        palabra = cortoEsPalabra && texto.equals(corto);
    }

    void cerrar() {
        pausar();
        if (!abierta) return;
        abierta = false;
        panel.setVisibility(View.GONE);
        casa.cambio(false);
    }

    /** Deja de contar, grabar o comparar (al salir de la pantalla o cerrar). */
    void pausar() {
        if (cuenta != null) {
            h.removeCallbacks(cuenta);
            cuenta = null;
            grabadora.descartar();
        }
        if (grabando) cerrarGrabacion();
        callar();
        if (abierta) actualizar();
    }

    /** Solo lo que suena; no toca una grabación en curso. */
    void callar() {
        turno++;
        grabadora.detenerReproduccion();
        if (abierta && !ocupada()) actualizar(); // la guía no se queda en "Voz modelo…"
    }

    void liberar() {
        h.removeCallbacksAndMessages(null);
        grabadora.liberar();
    }

    private File archivo() {
        File dir = grabadora.archivo("repaso", 0, 0, 0).getParentFile();
        String id = UUID.nameUUIDFromBytes(Vocabulario.clave(texto).getBytes(StandardCharsets.UTF_8)).toString();
        return new File(dir, id + ".m4a");
    }

    private void actualizar() {
        File f = archivo();
        boolean hay = f.exists();
        btnGrabar.setText(grabando ? tr(R.string.btn_termine, R.string.btn_termine_en)
                : tr(R.string.btn_paso_grabarme, R.string.btn_paso_grabarme_en));
        btnGrabar.setEnabled(cuenta == null && !evaluando);
        btnCorto.setEnabled(!ocupada() && !evaluando);
        btnCompleto.setEnabled(!ocupada() && !evaluando);
        btnComparar.setEnabled(hay && !ocupada());
        btnEvaluar.setEnabled(hay && !ocupada() && !evaluando);
        if (evaluando) guia.setText(tr(R.string.az_evaluando, R.string.az_evaluando_en));
        else if (!ocupada()) guia.setText(hay
                ? tr(R.string.rep_guia_grabada, R.string.rep_guia_grabada_en, Grabadora.segundos(f))
                : tr(R.string.rep_guia_inicio, R.string.rep_guia_inicio_en));
    }

    /** ② Con el permiso ya dado: calla todo, cuenta y graba (para no perder el comienzo). */
    void grabar() {
        if (!abierta || ocupada() || evaluando) return;
        casa.callarTodo();
        if (!grabadora.preparar(archivo(), () -> a.runOnUiThread(this::terminar))) {
            Toast.makeText(a, tr(R.string.grab_error, R.string.grab_error_en), Toast.LENGTH_SHORT).show();
            return;
        }
        final int[] n = {palabra ? 1 : 3};
        cuenta = new Runnable() {
            @Override
            public void run() {
                if (n[0] > 0) {
                    guia.setText(tr(R.string.guia_cuenta, R.string.guia_cuenta_en, n[0]));
                    n[0]--;
                    h.postDelayed(this, palabra ? 500 : 600);
                    return;
                }
                cuenta = null;
                empezar();
            }
        };
        actualizar();
        cuenta.run();
    }

    private void empezar() {
        if (!grabadora.empezarPreparado()) {
            Toast.makeText(a, tr(R.string.grab_error, R.string.grab_error_en), Toast.LENGTH_SHORT).show();
            actualizar();
            return;
        }
        grabando = true;
        inicio = System.currentTimeMillis();
        a.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        guia.setText(palabra ? tr(R.string.guia_grabando_palabra, R.string.guia_grabando_palabra_en)
                : tr(R.string.rep_guia_grabando, R.string.rep_guia_grabando_en));
        actualizar();
        if (palabra) {
            nivelMin = Integer.MAX_VALUE;
            nivelMax = 0;
            ultimaVoz = 0;
            grabadora.nivel(); // la primera lectura solo inicia la medida
            h.postDelayed(parada, 100);
        }
    }

    /** Palabra: se detiene sola, con la misma regla del lector (1 s de silencio después de la voz). */
    private final Runnable parada = new Runnable() {
        @Override
        public void run() {
            if (!grabando) return;
            long ahora = System.currentTimeMillis(), va = ahora - inicio;
            int n = grabadora.nivel();
            if (n > 0) nivelMin = Math.min(nivelMin, n);
            nivelMax = Math.max(nivelMax, n);
            int fondo = nivelMin == Integer.MAX_VALUE ? 0 : Math.min(nivelMin, 2000);
            if (n > Math.max(500, Math.max(fondo * 3, nivelMax / 12))) ultimaVoz = ahora;
            if (va >= MAX_PALABRA_MS || (ultimaVoz > 0 ? ahora - ultimaVoz >= SILENCIO_FINAL_MS : va >= SIN_VOZ_MS)) {
                terminar();
                return;
            }
            h.postDelayed(this, 100);
        }
    };

    private final Runnable terminarLuego = this::terminar;

    private void terminar() {
        if (!grabando) return;
        long dur = System.currentTimeMillis() - inicio;
        h.removeCallbacks(terminarLuego);
        if (dur < 1000) { // al menos 1 s para que quede válida
            h.postDelayed(terminarLuego, 1000 - dur);
            return;
        }
        boolean ok = cerrarGrabacion();
        actualizar();
        if (ok) guia.setText(tr(R.string.guia_comparar, R.string.guia_comparar_en));
        else Toast.makeText(a, tr(R.string.grab_muy_corta, R.string.grab_muy_corta_en), Toast.LENGTH_SHORT).show();
    }

    private boolean cerrarGrabacion() {
        grabando = false;
        h.removeCallbacks(parada);
        h.removeCallbacks(terminarLuego);
        a.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        return grabadora.parar();
    }

    /** ③ Voz modelo, pausa breve y luego mi voz. */
    private void comparar() {
        File f = archivo();
        if (ocupada() || !f.exists()) return;
        casa.callarTodo();
        final int este = ++turno;
        guia.setText(tr(R.string.guia_comparando, R.string.guia_comparando_en));
        casa.modelo(texto.equals(completo), () -> h.postDelayed(() -> {
            if (este != turno || !abierta || ocupada()) return;
            guia.setText(tr(R.string.guia_tu_voz, R.string.guia_tu_voz_en));
            grabadora.reproducir(f, () -> {
                if (este == turno && abierta && !ocupada()) actualizar();
            });
        }, 700));
    }

    private void evaluar() {
        if (evaluando || ocupada()) return;
        if (!Azure.hayClave(a)) {
            PanelAzure.pedirClave(a, casa::azureCambio);
            return;
        }
        if (!Azure.activado(a)) {
            PanelAzure.encenderParaEvaluar(a, casa.ingles(), () -> {
                casa.azureCambio();
                evaluar();
            });
            return;
        }
        SharedPreferences sp = a.getSharedPreferences("azure", AppCompatActivity.MODE_PRIVATE);
        if (!sp.getBoolean("acepta_envio", false)) {
            Cerrar.en(new AlertDialog.Builder(a).setTitle(R.string.az_envio_titulo)
                    .setMessage(R.string.az_envio)
                    .setPositiveButton(R.string.az_envio_si, (d, w) -> {
                        sp.edit().putBoolean("acepta_envio", true).apply();
                        Limites.primeraVez(a, "evaluar", this::enviar);
                    })
                    .setNegativeButton(android.R.string.cancel, null).show());
            return;
        }
        Limites.primeraVez(a, "evaluar", this::enviar);
    }

    private void enviar() {
        if (evaluando || !abierta || ocupada()) return;
        final File f = archivo();
        if (!f.exists()) return;
        casa.callarTodo();
        evaluando = true;
        actualizar();
        final String t = texto.replaceAll("[\\s\u2014]+", " ").trim();
        final boolean p = palabra;
        new Thread(() -> {
            Azure.Evaluacion e = null;
            Azure.Fallo fallo = null;
            try {
                e = Azure.evaluar(a.getApplicationContext(), f, t, p);
            } catch (Azure.Fallo x) {
                fallo = x;
            }
            final Azure.Evaluacion ev = e;
            final Azure.Fallo fa = fallo;
            a.runOnUiThread(() -> {
                evaluando = false;
                if (a.isFinishing() || a.isDestroyed()) return;
                int n = ConsumoAzure.avisoNuevo(a, false);
                if (n > 0) {
                    Cerrar.en(new AlertDialog.Builder(a).setTitle(R.string.az_con_titulo)
                            .setMessage(a.getString(R.string.az_aviso, n))
                            .setPositiveButton(R.string.lim_entendido, null).show());
                }
                if (!abierta) return;
                actualizar();
                if (!f.equals(archivo())) return; // ya está en otra tarjeta
                if (fa != null) guia.setText(fa.detalle == null ? a.getString(fa.texto) : a.getString(fa.texto, fa.detalle));
                else PanelAzure.resultado(a, ev, t, p);
            });
        }).start();
    }
}
