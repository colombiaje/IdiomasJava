package com.colombiaje.idiomas;

import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.chip.ChipGroup;

import java.util.Locale;
import java.util.Set;

/** Ventanas de Azure: clave, consumo del plan gratuito y resultado de una evaluación. */
final class PanelAzure {

    private PanelAzure() { }

    // ---------- Clave ----------

    static void pedirClave(AppCompatActivity a, Runnable alCambiar) {
        LinearLayout v = columna(a);
        TextView nota = texto(a, a.getString(Azure.hayClave(a) ? R.string.az_clave_hay : R.string.az_clave_nota), 13);
        v.addView(nota);
        EditText etClave = new EditText(a);
        etClave.setHint(R.string.az_clave_pista);
        etClave.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        etClave.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        v.addView(etClave);
        EditText etRegion = new EditText(a);
        etRegion.setHint(R.string.az_region_pista);
        etRegion.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        etRegion.setText(Azure.region(a));
        v.addView(etRegion);
        TextView estado = texto(a, "", 13);
        estado.setTextColor(a.getColor(R.color.grabar_rojo));
        v.addView(estado);

        AlertDialog.Builder b = new AlertDialog.Builder(a).setTitle(R.string.az_clave_titulo).setView(v)
                .setPositiveButton(R.string.az_clave_guardar, null)
                .setNegativeButton(android.R.string.cancel, null);
        if (Azure.hayClave(a)) {
            b.setNeutralButton(R.string.az_clave_borrar, (d, w) -> {
                Azure.borrarClave(a);
                alCambiar.run();
            });
        }
        AlertDialog d = b.create();
        if (d.getWindow() != null) d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        d.show();
        Button ok = d.getButton(AlertDialog.BUTTON_POSITIVE);
        ok.setOnClickListener(x -> {
            String clave = etClave.getText().toString().trim();
            String region = etRegion.getText().toString().trim().toLowerCase(Locale.ROOT).replace(" ", "");
            if (clave.length() < 20 || !clave.matches("[A-Za-z0-9]+") || !Azure.regionValida(region)) {
                estado.setText(R.string.az_clave_incompleta);
                return;
            }
            ok.setEnabled(false);
            estado.setText(R.string.az_clave_probando);
            new Thread(() -> {
                int cod = Azure.probar(clave, region);
                a.runOnUiThread(() -> {
                    if (a.isFinishing() || !d.isShowing()) return;
                    ok.setEnabled(true);
                    if (cod == 200) {
                        if (!Azure.guardarClave(a, clave, region)) {
                            estado.setText(R.string.az_clave_no_guardo);
                            return;
                        }
                        Azure.activar(a, true);
                        d.dismiss();
                        Toast.makeText(a, R.string.az_clave_lista, Toast.LENGTH_LONG).show();
                        alCambiar.run();
                    } else if (cod == 401 || cod == 403) {
                        estado.setText(R.string.az_clave_mala);
                    } else if (cod == -1) {
                        estado.setText(R.string.az_clave_sin_red);
                    } else {
                        estado.setText(a.getString(R.string.az_error, String.valueOf(cod)));
                    }
                });
            }).start();
        });
    }

    // ---------- Consumo ----------

    static void consumo(AppCompatActivity a, Runnable alCambiar) {
        LinearLayout v = columna(a);
        int seg = ConsumoAzure.segundos(a), car = ConsumoAzure.caracteres(a);
        v.addView(texto(a, a.getString(R.string.az_con_eval, seg / 3600, seg % 3600 / 60, seg % 60,
                porciento(seg, ConsumoAzure.LIMITE_SEG)), 15));
        v.addView(barra(a, seg, ConsumoAzure.LIMITE_SEG));
        v.addView(texto(a, a.getString(R.string.az_con_voz, String.format(new Locale("es", "CO"), "%,d", car),
                porciento(car, ConsumoAzure.LIMITE_CAR)), 15));
        v.addView(barra(a, car, ConsumoAzure.LIMITE_CAR));
        TextView nota = texto(a, a.getString(R.string.az_con_nota), 12);
        nota.setTextColor(a.getColor(R.color.dic_fuente));
        v.addView(nota);
        new AlertDialog.Builder(a).setTitle(R.string.az_con_titulo).setView(v)
                .setPositiveButton(R.string.dic_cerrar, null)
                .setNeutralButton(R.string.az_con_clave, (d, w) -> pedirClave(a, alCambiar)).show();
    }

    private static String porciento(int n, int max) {
        return String.format(Locale.ROOT, "%.1f", n * 100.0 / max).replace('.', ',');
    }

    private static View barra(AppCompatActivity a, int n, int max) {
        ProgressBar p = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        p.setMax(1000);
        p.setProgress((int) Math.min(1000, n * 1000L / max));
        int pc = (int) (n * 100L / max);
        p.setProgressTintList(android.content.res.ColorStateList.valueOf(a.getColor(
                pc >= 90 ? R.color.grabar_rojo : pc >= 70 ? R.color.rep_pendiente : R.color.rep_hoy)));
        p.setPadding(0, 0, 0, dp(a, 10));
        return p;
    }

    // ---------- Resultado ----------

    static void resultado(AppCompatActivity a, Azure.Evaluacion e, String texto, boolean esPalabra) {
        BottomSheetDialog d = new BottomSheetDialog(a);
        LinearLayout v = columna(a);
        v.setBackgroundColor(a.getColor(R.color.practica_lectura));
        v.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 22));

        // En Palabra: primero qué se entendió, luego la exactitud (fluidez y completo no dicen nada de una palabra)
        boolean otra = e.comprobacion == Azure.OTRA;
        if (esPalabra) {
            String t;
            int color = R.color.grabar_rojo;
            switch (e.comprobacion) {
                case Azure.IGUAL:
                    t = a.getString(R.string.az_ent_igual, texto);
                    color = R.color.rep_hoy;
                    break;
                case Azure.DUDOSA:
                    t = a.getString(R.string.az_ent_dudosa, e.entendido, texto);
                    color = R.color.dic_etimologia;
                    break;
                case Azure.OTRA:
                    t = e.entendido.isEmpty() ? a.getString(R.string.az_ent_nada, texto)
                            : a.getString(R.string.az_ent_otra, e.entendido, texto);
                    break;
                default:
                    t = a.getString(R.string.az_ent_sin);
                    color = R.color.dic_fuente;
            }
            TextView ent = texto(a, t, 18);
            ent.setTypeface(null, Typeface.BOLD);
            ent.setTextColor(a.getColor(color));
            v.addView(ent);
        }
        TextView total = texto(a, a.getString(esPalabra ? R.string.az_res_exactitud : R.string.az_res_total,
                esPalabra ? e.exactitud : e.total), esPalabra ? 16 : 22);
        total.setTypeface(null, Typeface.BOLD);
        total.setTextColor(a.getColor(R.color.encabezado_fondo));
        v.addView(total);
        String linea = !esPalabra ? a.getString(R.string.az_res_partes, e.exactitud, e.fluidez, e.completo)
                : otra ? a.getString(R.string.az_res_no_vale) : "";
        if (e.repetida) linea += (linea.isEmpty() ? "" : "\n") + a.getString(R.string.az_res_repetida);
        if (!linea.isEmpty()) {
            TextView partes = texto(a, linea, 13);
            partes.setTextColor(a.getColor(R.color.dic_fuente));
            v.addView(partes);
        }

        TextView detalle = texto(a, "", 15);
        Button verSonido = new com.google.android.material.button.MaterialButton(a, null,
                com.google.android.material.R.attr.materialButtonOutlinedStyle);
        verSonido.setAllCaps(false);
        ChipGroup g = new ChipGroup(a);
        g.setChipSpacingHorizontal(dp(a, 6));
        g.setChipSpacingVertical(0);
        g.setPadding(0, dp(a, 8), 0, dp(a, 4));
        Azure.Palabra peor = null;
        for (Azure.Palabra p : e.palabras) {
            com.google.android.material.button.MaterialButton b =
                    new com.google.android.material.button.MaterialButton(a, null,
                            com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setText(p.texto);
            b.setAllCaps(false);
            b.setTextSize(17);
            b.setTypeface(Typeface.SERIF);
            b.setTextColor(a.getColor(R.color.texto_lectura));
            b.setMinWidth(0);
            b.setMinimumWidth(0);
            b.setPadding(dp(a, 12), 0, dp(a, 12), 0);
            boolean falta = "Omission".equals(p.error) || "Insertion".equals(p.error);
            // Palabra: manda el sonido más bajo, y rojo si se entendió otra cosa
            int n = !esPalabra ? p.nota : otra ? 0 : p.vocalInvertida() != null || e.comprobacion == Azure.DUDOSA
                    ? Math.min(p.minima(), Azure.BIEN - 1) : p.minima();
            int fondo = falta ? R.color.son_gris : n >= Azure.BIEN ? R.color.son_verde
                    : n >= Azure.FLOJO ? R.color.son_amarillo : R.color.son_rojo;
            int borde = falta ? R.color.dic_fuente : n >= Azure.BIEN ? R.color.son_verde_borde
                    : n >= Azure.FLOJO ? R.color.son_amarillo_borde : R.color.grabar_rojo;
            b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(a.getColor(fondo)));
            b.setStrokeColor(android.content.res.ColorStateList.valueOf(a.getColor(borde)));
            b.setOnClickListener(x -> detallar(a, p, detalle, verSonido));
            g.addView(b);
            if (!falta && (peor == null || p.nota < peor.nota)) peor = p;
        }
        v.addView(g);
        TextView ayuda = texto(a, a.getString(R.string.az_res_ayuda), 12);
        ayuda.setTextColor(a.getColor(R.color.dic_fuente));
        v.addView(ayuda);
        GradientDrawable caja = new GradientDrawable();
        caja.setColor(0xFFFFFFFF);
        caja.setCornerRadius(dp(a, 8));
        caja.setStroke(dp(a, 1), a.getColor(R.color.practica_borde));
        detalle.setBackground(caja);
        detalle.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(a, 8);
        v.addView(detalle, lp);
        v.addView(verSonido, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (peor != null) detallar(a, peor, detalle, verSonido);
        else {
            detalle.setText(R.string.az_res_sin_palabras);
            verSonido.setVisibility(View.GONE);
        }

        Set<String> deb = Azure.debiles(a, e);
        if (!deb.isEmpty() && !otra) {
            TextView t = texto(a, a.getString(R.string.az_res_debiles, "/" + String.join("/, /", deb) + "/"), 14);
            t.setPadding(0, dp(a, 8), 0, 0);
            v.addView(t);
        }
        TextView aviso = texto(a, a.getString(R.string.az_res_aviso), 12);
        aviso.setTextColor(a.getColor(R.color.dic_fuente));
        aviso.setPadding(0, dp(a, 8), 0, 0);
        v.addView(aviso);

        androidx.core.widget.NestedScrollView s = new androidx.core.widget.NestedScrollView(a);
        s.addView(v);
        d.setContentView(s);
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.show();
    }

    /** Sonidos de la palabra con su nota y, para el más bajo, qué se oyó y qué notar. */
    private static void detallar(AppCompatActivity a, Azure.Palabra p, TextView tv, Button verSonido) {
        verSonido.setVisibility(View.GONE);
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(p.texto);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if ("Omission".equals(p.error) || "Insertion".equals(p.error)) {
            sb.append(": ").append(a.getString("Omission".equals(p.error)
                    ? R.string.az_det_omitida : R.string.az_det_sobra));
            tv.setText(sb);
            return;
        }
        sb.append(" · ").append(String.valueOf(p.nota)).append("\n");
        Azure.Sonido bajo = null;
        for (Azure.Sonido s : p.sonidos) {
            sb.append("/").append(s.signo).append("/ ").append(String.valueOf(s.nota)).append("   ");
            if (bajo == null || s.nota < bajo.nota) bajo = s;
        }
        // Duración de las vocales: la débil (ə) no debe durar más que la plena
        StringBuilder dur = new StringBuilder();
        for (Azure.Sonido s : p.sonidos) {
            Sonidos.Sonido t = Sonidos.buscar(s.signo);
            if (s.ms > 0 && t != null && t.grupo <= 2) {
                dur.append(dur.length() == 0 ? "" : " · ").append("/").append(s.signo).append("/ ").append(s.ms).append(" ms");
            }
        }
        if (dur.length() > 0) sb.append("\n").append(a.getString(R.string.az_det_duracion, dur.toString()));
        Azure.Sonido[] inv = p.vocalInvertida();
        if (inv != null) sb.append("\n").append(a.getString(R.string.az_det_invertida, inv[1].signo, inv[0].signo));
        if (bajo == null || bajo.nota >= Azure.BIEN) {
            sb.append("\n").append(a.getString(bajo == null ? R.string.az_det_sin_sonidos : R.string.az_det_bien));
        } else {
            sb.append("\n").append(bajo.oido != null
                    ? a.getString(R.string.az_det_oido, bajo.signo, bajo.oido)
                    : a.getString(R.string.az_det_pulir, bajo.signo));
            String[] g = Sonidos.guia(a, bajo.signo);
            if (g != null && g[1] != null && !g[1].equals("—")) {
                sb.append("\n").append(a.getString(R.string.son_guia_nota)).append(" ").append(g[1]);
            }
            final String signo = bajo.signo;
            if (!Sonidos.desglosar(signo).isEmpty()) {
                verSonido.setText(a.getString(R.string.az_det_ver, signo));
                verSonido.setVisibility(View.VISIBLE);
                verSonido.setOnClickListener(x -> a.startActivity(new Intent(a, SonidosActivity.class)
                        .putExtra(SonidosActivity.EXTRA_IPA, "/" + signo + "/")));
            }
        }
        tv.setText(sb);
    }

    // ---------- Utilidades ----------

    private static LinearLayout columna(AppCompatActivity a) {
        LinearLayout v = new LinearLayout(a);
        v.setOrientation(LinearLayout.VERTICAL);
        v.setPadding(dp(a, 24), dp(a, 12), dp(a, 24), 0);
        return v;
    }

    private static TextView texto(AppCompatActivity a, String t, int sp) {
        TextView v = new TextView(a);
        v.setText(t);
        v.setTextSize(sp);
        v.setTextColor(a.getColor(R.color.texto_lectura));
        v.setLineSpacing(0, 1.1f);
        return v;
    }

    private static int dp(AppCompatActivity a, int v) {
        return Math.round(v * a.getResources().getDisplayMetrics().density);
    }
}
