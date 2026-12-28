package com.colombiaje.idiomas;

import android.app.Dialog;
import android.content.Context;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

/** La ✕ de arriba a la derecha en los paneles emergentes. Cierra igual que el botón Atrás. */
final class Cerrar {

    private Cerrar() { }

    static TextView equis(Context c, Runnable alTocar) {
        TextView x = new TextView(c);
        x.setText("✕");
        x.setTextSize(20);
        x.setTextColor(c.getColor(R.color.encabezado_fondo));
        x.setGravity(Gravity.CENTER);
        x.setContentDescription(c.getString(R.string.dic_cerrar));
        TypedValue f = new TypedValue();
        c.getTheme().resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, f, true);
        x.setBackgroundResource(f.resourceId);
        x.setOnClickListener(v -> alTocar.run());
        return x;
    }

    /** Ventana con título, ya mostrada: le pone la ✕ en la esquina. */
    static AlertDialog en(AlertDialog d) {
        View panel = d.findViewById(androidx.appcompat.R.id.parentPanel);
        View titulo = d.findViewById(androidx.appcompat.R.id.alertTitle);
        if (panel == null || !(panel.getParent() instanceof FrameLayout)) return d;
        if (titulo != null) { // un título largo no queda debajo de la ✕
            titulo.setPaddingRelative(titulo.getPaddingStart(), titulo.getPaddingTop(),
                    dp(titulo, 28), titulo.getPaddingBottom());
        }
        FrameLayout.LayoutParams lp = esquina(panel);
        lp.topMargin = lp.rightMargin = dp(panel, 6);
        ((FrameLayout) panel.getParent()).addView(equis(d.getContext(), d::cancel), lp);
        return d;
    }

    /** Contenido de un panel inferior con la ✕ fija en la esquina, aunque se desplace. */
    static View hoja(Dialog d, View contenido) {
        FrameLayout f = new FrameLayout(contenido.getContext());
        f.addView(contenido, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        FrameLayout.LayoutParams lp = esquina(contenido);
        lp.topMargin = lp.rightMargin = dp(contenido, 6);
        f.addView(equis(contenido.getContext(), d::cancel), lp);
        return f;
    }

    private static FrameLayout.LayoutParams esquina(View v) {
        return new FrameLayout.LayoutParams(dp(v, 44), dp(v, 44), Gravity.TOP | Gravity.END);
    }

    private static int dp(View v, int n) {
        return Math.round(n * v.getResources().getDisplayMetrics().density);
    }
}
