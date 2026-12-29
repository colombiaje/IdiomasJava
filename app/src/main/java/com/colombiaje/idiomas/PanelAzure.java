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
        Cerrar.en(d);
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

    // ---------- Interruptor (Lectura y Repaso) ----------

    /** Dice el estado, no la orden: encendido (azul), solo evaluar (voz de Android elegida) o apagado (gris). */
    static void pintarInterruptor(AppCompatActivity a, com.google.android.material.button.MaterialButton b, boolean en) {
        boolean con = Azure.activado(a) && Azure.hayClave(a), voz = Azure.hablaAzure(a);
        b.setText(!con ? (en ? R.string.az_apagado_en : R.string.az_apagado)
                : voz ? (en ? R.string.az_encendido_en : R.string.az_encendido)
                : (en ? R.string.az_solo_evaluar_en : R.string.az_solo_evaluar));
        int azul = a.getColor(R.color.encabezado_fondo), gris = a.getColor(R.color.dic_fuente);
        b.setTextColor(con ? 0xFFFFFFFF : gris);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(con ? azul : 0));
        b.setStrokeColor(android.content.res.ColorStateList.valueOf(con ? azul : gris));
    }

    static void cambiarInterruptor(AppCompatActivity a, boolean en, Runnable alCambiar) {
        if (!Azure.hayClave(a)) {
            pedirClave(a, alCambiar);
            return;
        }
        Azure.activar(a, !Azure.activado(a));
        alCambiar.run();
        Toast.makeText(a, !Azure.activado(a) ? (en ? R.string.az_guia_sin_en : R.string.az_guia_sin)
                : Azure.hablaAzure(a) ? (en ? R.string.az_guia_con_en : R.string.az_guia_con)
                : (en ? R.string.az_guia_solo_en : R.string.az_guia_solo), Toast.LENGTH_LONG).show();
    }

    /** ④ con Azure apagado: lo dice claro y ofrece encenderlo ahí mismo. */
    static void encenderParaEvaluar(AppCompatActivity a, boolean en, Runnable luego) {
        Cerrar.en(new AlertDialog.Builder(a).setTitle(en ? R.string.az_apagado_en : R.string.az_apagado)
                .setMessage(en ? R.string.az_encender_msg_en : R.string.az_encender_msg)
                .setPositiveButton(en ? R.string.az_encender_si_en : R.string.az_encender_si, (d, w) -> {
                    Azure.activar(a, true);
                    luego.run();
                })
                .setNegativeButton(android.R.string.cancel, null).show());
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
        String ult = ConsumoAzure.ultimos(a);
        if (!ult.isEmpty()) {
            TextView tu = texto(a, a.getString(R.string.az_con_ultimos), 13);
            tu.setTypeface(null, Typeface.BOLD);
            v.addView(tu, ancho(a, 10));
            v.addView(texto(a, ult, 12));
        }
        androidx.core.widget.NestedScrollView desplaza = new androidx.core.widget.NestedScrollView(a);
        desplaza.addView(v);
        Cerrar.en(new AlertDialog.Builder(a).setTitle(R.string.az_con_titulo).setView(desplaza)
                .setPositiveButton(R.string.dic_cerrar, null)
                .setNeutralButton(R.string.az_con_clave, (d, w) -> pedirClave(a, alCambiar)).show());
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

    // ---------- Voz ----------

    static void elegirVoz(AppCompatActivity a, Runnable alCambiar) {
        if (!Azure.hayClave(a)) {
            pedirClave(a, () -> {
                alCambiar.run();
                if (Azure.hayClave(a)) elegirVoz(a, alCambiar);
            });
            return;
        }
        Toast espera = Toast.makeText(a, R.string.voz_consultando, Toast.LENGTH_SHORT);
        espera.show();
        new Thread(() -> {
            Set<String> hay = Azure.vocesDisponibles(a.getApplicationContext());
            a.runOnUiThread(() -> {
                espera.cancel();
                if (!a.isFinishing() && !a.isDestroyed()) listaVoces(a, hay, alCambiar);
            });
        }).start();
    }

    private static void listaVoces(AppCompatActivity a, Set<String> hay, Runnable alCambiar) {
        java.util.List<String> ids = new java.util.ArrayList<>(), nombres = new java.util.ArrayList<>();
        for (String[] v : Azure.VOCES) {
            if (hay != null && !hay.contains(v[0])) continue;
            ids.add(v[0]);
            nombres.add(a.getString("m".equals(v[2]) ? R.string.voz_mujer : R.string.voz_hombre, v[1]));
        }
        ids.add(Azure.ANDROID);
        nombres.add(a.getString(R.string.voz_android));
        String actual = Azure.hablaAzure(a) ? Azure.voz(a) : Azure.ANDROID;
        android.widget.CheckBox palabras = new android.widget.CheckBox(a);
        palabras.setText(R.string.voz_en_palabras);
        palabras.setChecked(Azure.marcaPalabras(a));
        palabras.setOnCheckedChangeListener((x, si) -> {
            Azure.marcarPalabras(a, si);
            alCambiar.run();
        });
        android.widget.FrameLayout pie = new android.widget.FrameLayout(a);
        pie.setPadding(dp(a, 18), dp(a, 4), dp(a, 18), dp(a, 4));
        pie.addView(palabras);
        Cerrar.en(new AlertDialog.Builder(a).setTitle(hay == null ? R.string.voz_titulo_sin_red : R.string.voz_titulo)
                .setSingleChoiceItems(nombres.toArray(new String[0]), ids.indexOf(actual), (d, i) -> {
                    Azure.elegirVoz(a, ids.get(i));
                    // Elegir una voz de Azure activa el modo; elegir Android no apaga Evaluar
                    if (!Azure.ANDROID.equals(ids.get(i))) Azure.activar(a, true);
                    d.dismiss();
                    alCambiar.run();
                })
                .setView(pie)
                .setPositiveButton(R.string.dic_cerrar, null)
                .setNegativeButton(R.string.az_consumo, (d, w) -> consumo(a, alCambiar))
                .setNeutralButton(R.string.voz_limites, (d, w) -> Limites.mostrar(a, "voz_azure", "voz_android"))
                .show());
    }

    // ---------- Resultado ----------

    /** Sin nota global: qué se entendió, colores por palabra y sonido, y cuándo no fiarse. */
    static void resultado(AppCompatActivity a, Azure.Evaluacion e, String texto, boolean esPalabra) {
        BottomSheetDialog d = new BottomSheetDialog(a);
        Pronunciador voz = new Pronunciador(a);
        d.setOnDismissListener(x -> voz.liberar());
        LinearLayout v = columna(a);
        v.setBackgroundColor(a.getColor(R.color.practica_lectura));
        v.setPadding(dp(a, 18), dp(a, 16), dp(a, 18), dp(a, 22));

        boolean otra = e.comprobacion == Azure.OTRA;
        int color = R.color.encabezado_fondo;
        String titulo;
        Azure.Palabra peor = null;
        int bien = 0, contadas = 0;
        for (Azure.Palabra p : e.palabras) {
            if (!"Insertion".equals(p.error)) contadas++;
            if (falta(p)) continue;
            if (p.nota >= Azure.BIEN) bien++;
            if (peor == null || p.nota < peor.nota) peor = p;
        }
        if (!esPalabra) {
            titulo = a.getString(R.string.az_res_palabras, bien, contadas);
        } else if (e.comprobacion == Azure.IGUAL) {
            titulo = a.getString(R.string.az_ent_igual, texto);
            color = R.color.rep_hoy;
        } else if (e.comprobacion == Azure.DUDOSA) {
            titulo = a.getString(R.string.az_ent_dudosa, e.entendido, texto);
            color = R.color.dic_etimologia;
        } else if (otra) {
            titulo = e.entendido.isEmpty() ? a.getString(R.string.az_ent_nada, texto)
                    : a.getString(R.string.az_ent_otra, e.entendido);
            // Ningún sonido salió en rojo: es duda de Azure, no un error claro
            color = suave(e, peor) ? R.color.dic_etimologia : R.color.grabar_rojo;
        } else {
            titulo = a.getString(R.string.az_ent_sin);
            color = R.color.dic_fuente;
        }
        TextView t = texto(a, titulo, 19);
        t.setTypeface(null, Typeface.BOLD);
        t.setTextColor(a.getColor(color));
        t.setPadding(0, 0, dp(a, 34), 0); // sitio para la ✕
        v.addView(t);
        if (e.repetida) v.addView(gris(a, a.getString(R.string.az_res_repetida)));

        String dudas = dudas(a, e, texto, esPalabra, peor);
        if (!dudas.isEmpty()) {
            TextView w = texto(a, dudas, 13);
            GradientDrawable f = new GradientDrawable();
            f.setColor(a.getColor(R.color.son_amarillo));
            f.setCornerRadius(dp(a, 8));
            f.setStroke(dp(a, 1), a.getColor(R.color.son_amarillo_borde));
            w.setBackground(f);
            w.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));
            v.addView(w, ancho(a, 8));
        }

        LinearLayout detalle = new LinearLayout(a);
        detalle.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable caja = new GradientDrawable();
        caja.setColor(0xFFFFFFFF);
        caja.setCornerRadius(dp(a, 8));
        caja.setStroke(dp(a, 1), a.getColor(R.color.practica_borde));
        detalle.setBackground(caja);
        detalle.setPadding(dp(a, 12), dp(a, 8), dp(a, 12), dp(a, 8));

        if (!esPalabra) {
            ChipGroup g = grupo(a);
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
                b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(
                        a.getColor(falta(p) ? R.color.son_gris : fondo(p.nota))));
                b.setStrokeColor(android.content.res.ColorStateList.valueOf(
                        a.getColor(falta(p) ? R.color.dic_fuente : borde(p.nota))));
                b.setOnClickListener(x -> {
                    TextView fuente = detallar(a, p, detalle, voz);
                    voz.decir(p.texto, fuente);
                });
                g.addView(b);
            }
            v.addView(g);
            v.addView(gris(a, a.getString(R.string.az_res_ayuda)));
        }
        v.addView(detalle, ancho(a, 8));
        if (peor != null) detallar(a, peor, detalle, voz);
        else detalle.addView(texto(a, a.getString(R.string.az_res_sin_palabras), 15));

        Set<String> deb = Azure.debiles(a, e);
        if (!deb.isEmpty() && !otra) {
            v.addView(texto(a, a.getString(R.string.az_res_debiles, "/\u2060" + String.join("\u2060/, /\u2060", deb) + "\u2060/"), 14),
                    ancho(a, 8));
        }
        // Límites generales de Azure: no dicen nada malo de este intento, por eso van aparte y en gris
        if (!esPalabra) v.addView(gris(a, a.getString(R.string.dud_frase)), ancho(a, 8));
        else if (corta(peor) && !otra && e.comprobacion != Azure.DUDOSA) {
            v.addView(gris(a, a.getString(R.string.dud_corta)), ancho(a, 8));
        }
        v.addView(gris(a, a.getString(R.string.az_res_aviso)), ancho(a, 8));

        if (!esPalabra) {
            TextView fuente = gris(a, "");
            Button toda = new com.google.android.material.button.MaterialButton(a, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            toda.setAllCaps(false);
            toda.setText(R.string.az_res_toda);
            boolean[] suena = {false};
            toda.setOnClickListener(x -> {
                if (suena[0]) {
                    voz.callar();
                    return;
                }
                voz.frase(texto, fuente, () -> {
                    suena[0] = false;
                    toda.setText(R.string.az_res_toda);
                });
                suena[0] = true;
                toda.setText(R.string.rep_parar);
            });
            v.addView(toda, ancho(a, 8));
            v.addView(fuente);
        }

        Button cerrar = new com.google.android.material.button.MaterialButton(a);
        cerrar.setAllCaps(false);
        cerrar.setText(R.string.az_res_seguir);
        cerrar.setOnClickListener(x -> d.dismiss());
        v.addView(cerrar, ancho(a, 8));

        androidx.core.widget.NestedScrollView s = new androidx.core.widget.NestedScrollView(a);
        s.addView(v);
        d.setContentView(Cerrar.hoja(d, s));
        d.getBehavior().setSkipCollapsed(true);
        d.getBehavior().setState(BottomSheetBehavior.STATE_EXPANDED);
        d.show();
    }

    private static boolean corta(Azure.Palabra p) {
        return p != null && !p.sonidos.isEmpty() && p.sonidos.size() <= 3;
    }

    private static boolean suave(Azure.Evaluacion e, Azure.Palabra p) {
        return !e.entendido.isEmpty() && p != null && !p.sonidos.isEmpty() && p.minima() >= Azure.FLOJO;
    }

    /** Motivos concretos para desconfiar de este intento ("" si no hay ninguno). */
    private static String dudas(AppCompatActivity a, Azure.Evaluacion e, String texto, boolean esPalabra,
                                Azure.Palabra p) {
        java.util.List<String> l = new java.util.ArrayList<>();
        if (e.sinEvaluar > 0) l.add(a.getString(R.string.dud_incompleto, e.sinEvaluar));
        if (e.baja) l.add(a.getString(R.string.dud_baja));
        if (esPalabra && p != null) {
            int n = p.sonidos.size(), ok = p.logrados();
            if (corta(p) && (e.comprobacion == Azure.OTRA || e.comprobacion == Azure.DUDOSA)) l.add(a.getString(R.string.dud_corta));
            if (e.comprobacion == Azure.IGUAL && ok * 2 < n) l.add(a.getString(R.string.dud_contra_si));
            if (e.comprobacion == Azure.OTRA && !e.entendido.isEmpty()) l.add(a.getString(R.string.dud_adivina, e.entendido));
            if (e.comprobacion == Azure.OTRA) {
                l.add(ok * 2 >= n && n > 0 ? a.getString(R.string.dud_contra_no, texto)
                        : a.getString(R.string.dud_otra, texto));
            }
            if (e.comprobacion == Azure.DUDOSA) l.add(a.getString(R.string.dud_dudosa));
            if (e.comprobacion == Azure.SIN_COMPROBAR) l.add(a.getString(R.string.dud_sin_comprobar));
        }
        return l.isEmpty() ? "" : a.getString(R.string.dud_titulo) + "\n• " + String.join("\n• ", l);
    }

    private static boolean falta(Azure.Palabra p) {
        return !p.evaluada();
    }

    private static int fondo(int nota) {
        return nota >= Azure.BIEN ? R.color.son_verde : nota >= Azure.FLOJO ? R.color.son_amarillo : R.color.son_rojo;
    }

    private static int borde(int nota) {
        return nota >= Azure.BIEN ? R.color.son_verde_borde
                : nota >= Azure.FLOJO ? R.color.son_amarillo_borde : R.color.grabar_rojo;
    }

    private static ChipGroup grupo(AppCompatActivity a) {
        ChipGroup g = new ChipGroup(a);
        g.setChipSpacingHorizontal(dp(a, 6));
        g.setChipSpacingVertical(dp(a, 4));
        g.setPadding(0, dp(a, 6), 0, dp(a, 6));
        return g;
    }

    private static TextView gris(AppCompatActivity a, String t) {
        TextView v = texto(a, t, 12);
        v.setTextColor(a.getColor(R.color.dic_fuente));
        return v;
    }

    private static LinearLayout.LayoutParams ancho(AppCompatActivity a, int arriba) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(a, arriba);
        return lp;
    }

    /** Los sonidos de la palabra (color y número de guía) y, para el más bajo, qué se oyó y qué notar. */
    private static TextView detallar(AppCompatActivity a, Azure.Palabra p, LinearLayout caja, Pronunciador voz) {
        caja.removeAllViews();
        TextView nombre = texto(a, p.texto, 16);
        nombre.setTypeface(null, Typeface.BOLD);
        TextView fuente = gris(a, "");
        LinearLayout fila = new LinearLayout(a);
        fila.setGravity(android.view.Gravity.CENTER_VERTICAL);
        fila.addView(nombre);
        Button oir = new com.google.android.material.button.MaterialButton(a, null, android.R.attr.borderlessButtonStyle);
        oir.setAllCaps(false);
        oir.setText(R.string.rep_oir);
        oir.setOnClickListener(x -> voz.decir(p.texto, fuente));
        fila.addView(oir);
        fila.addView(fuente, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        caja.addView(fila);
        if (falta(p)) {
            caja.addView(texto(a, a.getString("SinEvaluar".equals(p.error) ? R.string.az_det_sin_evaluar
                    : "Omission".equals(p.error) ? R.string.az_det_omitida : R.string.az_det_sobra), 15));
            return fuente;
        }
        Azure.Sonido[] inv = p.vocalInvertida();
        Azure.Sonido bajo = null;
        ChipGroup g = grupo(a);
        StringBuilder dur = new StringBuilder();
        for (Azure.Sonido s : p.sonidos) {
            int n = inv != null && inv[1] == s ? Math.min(s.nota, Azure.BIEN - 1) : s.nota;
            SpannableStringBuilder sb = new SpannableStringBuilder("/" + s.signo + "/\n" + s.nota);
            int c = sb.toString().indexOf('\n');
            sb.setSpan(new android.text.style.RelativeSizeSpan(0.6f), c, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.ForegroundColorSpan(a.getColor(R.color.signo_fonetico)), 0, c,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView t = texto(a, "", 22);
            t.setText(sb);
            t.setTypeface(Typeface.SERIF);
            t.setGravity(android.view.Gravity.CENTER);
            t.setPadding(dp(a, 10), dp(a, 4), dp(a, 10), dp(a, 4));
            GradientDrawable f = new GradientDrawable();
            f.setColor(a.getColor(fondo(n)));
            f.setCornerRadius(dp(a, 8));
            f.setStroke(dp(a, 1), a.getColor(borde(n)));
            t.setBackground(f);
            g.addView(t);
            if (bajo == null || s.nota < bajo.nota) bajo = s;
            if (s.ms > 0 && Azure.esVocal(s.signo)) {
                dur.append(dur.length() == 0 ? "" : " · ").append("/").append(s.signo).append("/ ").append(s.ms).append(" ms");
            }
        }
        if (bajo == null) {
            caja.addView(texto(a, a.getString(R.string.az_det_sin_sonidos), 15));
            return fuente;
        }
        caja.addView(g);
        int letras = p.texto.replaceAll("[^\\p{L}]", "").length();
        java.util.List<String> signos = new java.util.ArrayList<>();
        for (Azure.Sonido s : p.sonidos) signos.add(s.signo);
        String porque = LetrasSonidos.explicar(p.texto, signos);
        if (porque != null && !porque.isEmpty()) { // qué letras son mudas y cuáles van juntas, en esta palabra
            TextView nota = texto(a, "", 13);
            nota.setText(Sonidos.signos(a, a.getString(R.string.az_det_letras_de, letras, p.sonidos.size(), porque)));
            caja.addView(nota);
        } else if (letras != p.sonidos.size()) {
            caja.addView(gris(a, a.getString(R.string.az_det_letras, letras, p.sonidos.size())));
        }
        SpannableStringBuilder sb = new SpannableStringBuilder(
                a.getString(R.string.az_det_cuenta, p.logrados(), p.sonidos.size()));
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        if (dur.length() > 0) sb.append("\n").append(a.getString(R.string.az_det_duracion, dur.toString()));
        if (inv != null) sb.append("\n").append(a.getString(R.string.az_det_invertida, inv[1].signo, inv[0].signo));
        if (bajo.nota < Azure.BIEN) {
            sb.append("\n").append(bajo.oido != null
                    ? a.getString(R.string.az_det_oido, bajo.signo, bajo.oido)
                    : a.getString(R.string.az_det_pulir, bajo.signo));
            String[] guia = Sonidos.guia(a, bajo.signo);
            if (guia != null && guia[1] != null && !guia[1].equals("—")) {
                sb.append("\n").append(a.getString(R.string.son_guia_nota)).append(" ").append(guia[1]);
            }
        }
        caja.addView(texto(a, "", 14));
        ((TextView) caja.getChildAt(caja.getChildCount() - 1)).setText(sb);
        final String signo = bajo.signo;
        if (bajo.nota < Azure.BIEN && !Sonidos.desglosar(signo).isEmpty()) {
            Button b = new com.google.android.material.button.MaterialButton(a, null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle);
            b.setAllCaps(false);
            b.setText(a.getString(R.string.az_det_ver, signo));
            b.setOnClickListener(x -> a.startActivity(new Intent(a, SonidosActivity.class)
                    .putExtra(SonidosActivity.EXTRA_IPA, "/" + signo + "/")));
            caja.addView(b, ancho(a, 4));
            Oido.Contraste x = Oido.con(a, signo);
            if (x != null) {
                Button o = new com.google.android.material.button.MaterialButton(a, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
                o.setAllCaps(false);
                o.setText(a.getString(R.string.oi_entrenar, x.signoA, x.signoB));
                o.setOnClickListener(y -> a.startActivity(new Intent(a, OidoActivity.class)
                        .putExtra(OidoActivity.EXTRA_CONTRASTE, x.clave)));
                caja.addView(o, ancho(a, 2));
            }
        }
        return fuente;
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
