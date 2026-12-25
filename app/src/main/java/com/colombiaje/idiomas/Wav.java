package com.colombiaje.idiomas;

import java.io.ByteArrayOutputStream;

/** Audio para Azure: baja el PCM mono de 16 bits a 16 kHz (con filtro) y le pone cabecera WAV. */
final class Wav {

    static final int HZ = 16000;
    private static final int LOBULOS = 8; // a cada lado, en muestras de salida

    private Wav() { }

    static short[] a16k(short[] in, int hz) {
        if (hz == HZ) return in;
        int g = mcd(hz, HZ), fases = HZ / g, paso = hz / g;
        double corte = Math.min(1.0, (double) HZ / hz) * 0.92; // fracción de la banda de entrada
        int medio = (int) Math.ceil(LOBULOS / corte);
        int n = 2 * medio;
        float[][] nucleo = new float[fases][n];
        for (int f = 0; f < fases; f++) {
            double frac = (double) f / fases, suma = 0;
            for (int k = 0; k < n; k++) {
                double x = (k - medio + 1) - frac;
                double s = Math.abs(x) < 1e-9 ? 1 : Math.sin(Math.PI * x * corte) / (Math.PI * x * corte);
                double v = Math.abs(x) >= medio ? 0 : 0.5 + 0.5 * Math.cos(Math.PI * x / medio);
                nucleo[f][k] = (float) (s * v);
                suma += s * v;
            }
            for (int k = 0; k < n; k++) nucleo[f][k] /= (float) suma;
        }
        int total = (int) ((long) in.length * HZ / hz);
        short[] out = new short[total];
        for (int i = 0; i < total; i++) {
            long pos = (long) i * paso;
            int base = (int) (pos / fases) - medio + 1;
            float[] h = nucleo[(int) (pos % fases)];
            float s = 0;
            for (int k = 0; k < n; k++) {
                int j = base + k;
                if (j >= 0 && j < in.length) s += in[j] * h[k];
            }
            out[i] = (short) Math.max(-32768, Math.min(32767, Math.round(s)));
        }
        return out;
    }

    /**
     * Acorta a unos 0,3 s las pausas largas (también al comienzo y al final): Azure deja de escuchar
     * en la primera pausa larga y el resto quedaría sin evaluar. Conserva 0,15 s a cada lado de la voz,
     * para no cortar consonantes suaves. La grabación original no cambia.
     */
    static short[] acortarPausas(short[] in) {
        final int v = HZ / 50; // ventanas de 20 ms
        int n = in.length / v;
        if (n < 25) return in;
        double[] e = new double[n];
        double max = 0;
        for (int i = 0; i < n; i++) {
            double s = 0;
            for (int k = i * v; k < (i + 1) * v; k++) s += (double) in[k] * in[k];
            e[i] = s / v;
            max = Math.max(max, e[i]);
        }
        double umbral = max / 2500; // 34 dB por debajo de lo más fuerte
        double[] orden = e.clone();
        java.util.Arrays.sort(orden);
        umbral = Math.max(umbral, Math.min(orden[n / 10] * 4, max / 100)); // ruido de fondo constante
        final int margen = 7;
        boolean[] queda = new boolean[n];
        for (int i = 0; i < n; i++) {
            if (e[i] < umbral) continue;
            for (int k = Math.max(0, i - margen); k <= Math.min(n - 1, i + margen); k++) queda[k] = true;
        }
        short[] out = new short[in.length];
        int m = 0;
        for (int i = 0; i < n; i++) {
            if (!queda[i]) continue;
            System.arraycopy(in, i * v, out, m, v);
            m += v;
        }
        return m == 0 ? in : java.util.Arrays.copyOf(out, m);
    }

    static byte[] conCabecera(short[] pcm) {
        ByteArrayOutputStream o = new ByteArrayOutputStream(44 + pcm.length * 2);
        int datos = pcm.length * 2;
        texto(o, "RIFF");
        entero(o, 36 + datos, 4);
        texto(o, "WAVEfmt ");
        entero(o, 16, 4);
        entero(o, 1, 2);       // PCM
        entero(o, 1, 2);       // mono
        entero(o, HZ, 4);
        entero(o, HZ * 2, 4);
        entero(o, 2, 2);
        entero(o, 16, 2);
        texto(o, "data");
        entero(o, datos, 4);
        for (short s : pcm) entero(o, s, 2);
        return o.toByteArray();
    }

    private static void texto(ByteArrayOutputStream o, String s) {
        for (int i = 0; i < s.length(); i++) o.write(s.charAt(i));
    }

    private static void entero(ByteArrayOutputStream o, int v, int bytes) {
        for (int i = 0; i < bytes; i++) o.write(v >> (8 * i));
    }

    private static int mcd(int a, int b) {
        return b == 0 ? a : mcd(b, a % b);
    }
}
