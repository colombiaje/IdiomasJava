package com.colombiaje.idiomas;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.view.WindowCompat;

/** Pantalla de inicio de Crátilo: nombre de la app, lema y lecturas. */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        // Fondo claro: íconos oscuros en las barras del sistema
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightStatusBars(true);
        WindowCompat.getInsetsController(getWindow(), getWindow().getDecorView())
                .setAppearanceLightNavigationBars(true);

        findViewById(R.id.btnLeerTimeo).setOnClickListener(v ->
                startActivity(new Intent(this, LectorActivity.class)));
        findViewById(R.id.btnSalirApp).setOnClickListener(v -> finishAffinity());
    }
}
