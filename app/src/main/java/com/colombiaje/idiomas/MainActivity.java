package com.colombiaje.idiomas;

import android.content.Intent;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

/** Pantalla de inicio de Crátilo: nombre de la app, lema y lecturas. */
public class MainActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        findViewById(R.id.btnLeerTimeo).setOnClickListener(v ->
                startActivity(new Intent(this, LectorActivity.class)));
        findViewById(R.id.btnSalirApp).setOnClickListener(v -> finishAffinity());
    }
}
