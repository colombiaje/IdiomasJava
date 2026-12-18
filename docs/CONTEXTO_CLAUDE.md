# Informe de contexto — Crátilo (app Android para aprender idiomas)

Actualizado: 17 dic 2026, build 34. Para continuar en un chat nuevo: leer este archivo completo y `docs/METODO_INGLES.md` (§5 a §7) antes de proponer cambios.

## 0. Siguiente paso (para el chat nuevo)
- **Función 4 del método: Canciones** (`METODO_INGLES.md` §7.4): abrir audio propio + letra (LRC sincronizada o TXT); modos con letra / sin letra; resaltar la línea que suena; repetir una línea; marcar frases para el repaso (usar `Vocabulario.guardar`, ya hecho en build 34). Solo letras obtenidas legalmente por el usuario.
- Decisiones ya tomadas con Jorge: el audio queda **vinculado en su lugar original** (permiso persistente del selector de Android, `takePersistableUriPermission`), sin copiarlo, y **solo en cada equipo** (no se sincroniza por Drive). Si el archivo se mueve o renombra, la app pide volver a elegirlo.
- Cómo empezar: **diagnosticar y mostrar primero una vista previa (mockup) de la pantalla**, esperar aprobación, y después programar. Regla del método: todo es adición; cualquier cambio a lo existente se conversa antes con Jorge.
- Al terminar cada compilación, dar el **enlace directo del APK**: `https://github.com/colombiaje/IdiomasJava/releases/download/build-N/Cratilo-N.apk`.
- Después de Canciones: Azure (voz neuronal y evaluación de pronunciación) cuando Jorge tenga la clave.

## 1. Quién y cómo trabajamos
- Usuario: Jorge (Colombia), hispanohablante, aprendiendo inglés. Prioridad: pronunciación exacta y comprensión.
- Método (el de BalanceJava): diagnosticar y explicar opciones antes de tocar código → preguntar si hay más de un camino razonable → cambios conservadores → push a `main` → lanzar el workflow del APK → Jorge prueba en sus equipos → informe en puntos numerados con la **causa raíz** → corrección.
- Respuestas breves y directas. Primero los pendientes pequeños; lo complejo al final. Antes de proponer alternativas, preguntar si son viables en su situación.
- Equipos: **Xiaomi 13T Pro** (Android 16) y **Xiaomi Pad 5** (Android 13, HyperOS). PC Windows con Android Studio (proyecto clonado en `C:\Mega\Meerkat\Java varios\IdiomasJava`).
- Claude tiene acceso de escritura al repo **colombiaje/IdiomasJava** (pedirlo con add_repo, access push) y lanza los workflows por la API de GitHub (`gh api .../dispatches`).

## 2. Identidad
- App: **Crátilo** (sin tilde en código: `Cratilo`). Paquete: `com.colombiaje.idiomas`. Lema: **Onoma y Rhema · ὄνομα καὶ ῥῆμα**.
- Nombre reservado alternativo: Onorema. Antes de publicar en Play: verificar marca "Crátilo" en la SIC.
- Principios del método: Platón (*Crátilo*): idea raíz y sonidos; Aristóteles (*Peri Hermeneias*): asociar palabra con la idea antes que con la traducción; palabras siempre dentro de una frase.

## 3. Técnico
- Java, Gradle estándar: AGP 8.9.0, Gradle 8.11.1, Java 17, minSdk 26, compile/targetSdk 35 (mismas versiones que BalanceJava, compila en el PC de Jorge). Tema claro fijo.
- Dependencias: appcompat, material, recyclerview, jsoup 1.18.3, pdfbox-android 2.0.27.0, play-services-auth 21.3.0.
- APK: workflow manual **"Compilar Cratilo (APK)"** (`.github/workflows/build-apk.yml`), publica un Release `build-N` con `Cratilo-N.apk`. Firmado con la llave de Jorge (`C:\Claves\Cratilo\cratilo-release.jks`, alias `cratilo`, secretos `RELEASE_*` en GitHub). Se instala encima. Lo instalado desde Android Studio (firma debug) choca con el APK: desinstalar antes.
- Diccionario: workflow manual **"Generar diccionario (Wiktionary)"** → `herramientas/extraer_diccionario.py` descarga kaikki.org (Wiktionary inglés) y extrae solo las palabras de `app/src/main/assets/lecturas/*.json` a `assets/diccionario/ingles.json` (IPA US/UK, sílabas, español, definición, lema, etimología, audios humanos US/UK filtrados para que sean la palabra sola).
- Diccionario completo: workflow manual **"Generar diccionario completo (SQLite)"** (`diccionario-db.yml`) → `herramientas/generar_db.py` (reutiliza `extraer_diccionario.py`): 50.000 palabras más frecuentes (`wordfreq`) + lecturas + lemas y nombres propios → `ingles.db` (tabla `palabras(w, j)` con el mismo JSON compacto, tabla `meta`). Se publica comprimido en el Release fijo **`diccionario`** (`ingles.db.gz`, sin marcarlo como latest). Primera versión: 49.852 palabras, 17.560 con voz humana, 61 MB (8,6 MB comprimido).
- La API GraphQL de GitHub no está disponible desde la sesión de Claude: usar `gh api` REST (p. ej. `gh api repos/colombiaje/IdiomasJava/releases/tags/diccionario`).
- CI: a veces Maven Central responde 429; relanzar el workflow.
- Páginas públicas (rama `gh-pages`): https://colombiaje.github.io/IdiomasJava/ — `privacidad.html`, `condiciones.html`.
- Google Cloud: proyecto **Cratilo**, cliente Android (paquete + SHA-1 de la llave de release), permiso `drive.file`, app **En producción** (sin verificación, sin logo). Cualquier usuario puede usarla con su propio Drive.

## 4. Archivos principales (`app/src/main/java/com/colombiaje/idiomas/`)
- `MainActivity`: inicio "Mis lecturas" (lista, agregar con el selector del sistema, borrar con pulsación larga, Salir), botón ☁ Conectar Drive / Sincronizar.
- `LectorActivity`: lector (4 secciones: encabezado azul, título con 🔍 Buscar, papel, panel con manija que sube/baja). Tocar palabra → resalta, suena, explica; mantener pulsado + tocar = selección libre; Palabra/Frase/Párrafo/Detener; Lento/Medio/Normal; posición por documento.
- `Diccionario`: consulta en orden: completo descargado (`files/diccionario/ingles.db`) → Timeo (`assets/.../ingles.json`, respaldo) → caché en línea (`files/diccionario/cache.db`, guarda también los "no existe") → `DiccionarioEnLinea` (kaikki.org `meaning/<1ª>/<2 primeras>/<palabra>.jsonl`, compactado igual que el script). Colores por propiedad, `audioDe()`.
- `DescargaDiccionario`: consulta el Release `diccionario` por la API REST pública, descarga y descomprime con progreso, verifica la base y la instala; botón **📖 Diccionario** en el inicio (aviso de tamaño, Descargar / Volver a descargar / Borrar).
- `VozHumana`: descarga/caché de grabaciones Wikimedia y reproducción con velocidad sin cambiar el tono (0.5/0.75/1×).
- `Biblioteca`: Timeo incluido (assets) + importados en `files/biblioteca/<id>.json`.
- `Importador`: TXT, EPUB (respeta `<br>`), PDF con texto (quita números de página, encabezados y guiones), DOCX, HTML, enlaces web; quita cabecera/licencia de Gutenberg. No: .doc antiguo ni PDF escaneado.
- `ImportarActivity`: Compartir → Crátilo / Abrir con.
- `Sincronizador`: Drive REST con token de `AuthorizationClient`. Carpeta "Crátilo": `Título · FORMATO [id].json` por documento (build 21; renombra los antiguos `<id>.json`; la clave interna sigue siendo el id) + `LÉAME — no borrar ni renombrar.txt` + `estado.json` (borrados y posiciones). Sincronización completa al abrir el inicio; rápida (solo `estado.json`) en el lector: espera máx. 4 s al abrir, sube 3 s después de tocar, revisa cada 15 s. Gana la posición más reciente; solo se sube si el usuario tocó algo.

## 5. Voz y velocidad
- Palabra: voz humana (Wikimedia) si existe (~3.185 palabras del Timeo); si no, TTS de Android.
- Frase/Párrafo: TTS por cláusulas con resaltado; velocidades TTS 0.3 / 0.55 / 0.85 + pausas 700 / 300 / 0 ms en comas y cortes (medido: 50 / 37,5 / 25 s en un párrafo largo). El motor no baja proporcionalmente de ~0.5; la voz natural lenta para frases vendrá con Azure.

## 6. Estado (15 dic 2026)
- Probado y aprobado por Jorge hasta build 19, incluida la sincronización entre 13T y Pad 5 (con el retraso natural de hasta ~15-20 s si ambos están abiertos).
- Formatos: preferir EPUB sobre PDF.

## 6b. Enfoque de aprendizaje de Jorge (guía para decidir funciones)
- Objetivo: **pensar, comprender y expresarse directamente en inglés**, no traducir. El español queda intacto; el inglés desarrolla sus propias asociaciones (bilingüismo: ambas lenguas activas, ninguna intermediaria permanente).
- El método se trabaja en **otro chat** de Jorge (con referencias científicas); los dos chats se retroalimentan con informes de contexto. Las funciones de Crátilo deben servir a ese método.
- La traducción con Claude (pendiente 3) queda para más adelante y no debe convertirse en el eje del aprendizaje.

## 7. Pendientes, en orden propuesto
- Nota de uso: Gutenberg busca en inglés ("Plato", "Laws"); en la página del libro tocar **EPUB3**, no los íconos de Dropbox/Drive.
1. **Diccionario completo (opción c)**: build 20, **probado OK por Jorge** (13T, con y sin internet). Decisiones: 50.000 palabras, descarga con botón y aviso, Timeo se mantiene de respaldo. Una palabra encontrada en línea suena con TTS la primera vez; la voz humana queda para el siguiente toque.
1b. **Depurar documentos importados**: build 23, en observación. PDF: espacios por los huecos reales (2 pasadas, `ExtractorEspacios`: valle de huecos entre 0,03 y 0,15 em), encabezados con números romanos, notas al pie (marcas en superíndice y líneas `n:n` en la mitad inferior), marcas *†‡§, número de versículo pegado, número de capítulo = corte, página de licencia final, título sin "N páginas". Si el texto viene en versos/líneas sueltas se agrupa en párrafos de frases completas de ~500-700 caracteres (solo PDF). **Acordado con Jorge:** si el agrupamiento no convence en la práctica, dejar solo la limpieza (opción B) con los párrafos originales.
1c. **Volumen de voces humanas** (build 24): `VozHumana` mide cada grabación una vez (MediaExtractor/MediaCodec, nivel de las partes habladas y pico), guarda la ganancia en `<audio>.gan` y sube las bajas hacia −20 dBFS (máx. +15 dB) con `LoudnessEnhancer`; nunca baja las fuertes. **Probado OK por Jorge.**
2. **Base de enlaces** (build 25, **probado OK con Gutenberg**: EPUB3 importa directo; falta probar Standard Ebooks, Wikisource y arXiv): botón **🔗 Buscar** en la barra inferior → panel inferior (`BottomSheetDialog`) con Gutenberg, Standard Ebooks, Wikisource (inglés), arXiv + enlaces propios (★, agregar / borrar con pulsación larga; `Enlaces.java`, sincronizados en `estado.json` → "enlaces"). `NavegadorActivity` (WebView): al tocar un EPUB/PDF/TXT/DOCX (DownloadListener o URL conocida: `.epub3.images`, Gutenberg `.txt.utf-8`, arXiv `/pdf/`) lo descarga e importa vía `ImportarActivity` (extras `ruta`/`mime`); botón "Importar página" (extra `url`).
2b. **Funciones pedidas por el método** (`docs/METODO_INGLES.md` §7; regla: solo adiciones, cualquier cambio a lo existente se conversa antes con Jorge). Orden acordado: 1 modo inglés → 2 grabar mi lectura (grabaciones solo en cada equipo; luego Azure) → 3 guardar + repaso espaciado (sincronizado entre equipos) → 4 canciones (audio vinculado en su lugar original, sin copiarlo, solo en cada equipo).
   - **1. Modo inglés: build 26, probado OK por Jorge** (colores aprobados).
   - **2a. Practicar pronunciación: builds 30-33, probado OK por Jorge** (la build 29 tenía un flujo confuso: Palabra/Frase/Párrafo eligen y reproducen a la vez, y el micrófono grababa la voz de la app). Botón "🎙 Practicar pronunciación" → oculta la fila de lectura y muestra: Frase/Párrafo (solo resaltan, sin sonido; tocar el texto también solo elige), ① Escuchar, ② Grabarme (detiene voces, cuenta 3·2·1, texto en rojo, botones bloqueados, ■ Terminé con cronómetro, máx. 2 min), ③ Comparar (nativa, pausa 0,7 s, la propia), ▶ Oírme, ✕ Salir; línea guía. `Grabadora.java`: AAC m4a en `files/grabaciones/<doc>/<párrafo>_<ini>_<fin>.m4a`, última por texto, no se sincroniza. Jorge: "puliremos en la medida de lo necesario". **Build 31:** en Practicar, Frase = `rangoClausula` (frase partida en comas/raya, uniendo trozos < 35 car.); opción Palabra (voz humana si existe); el diccionario se oculta en Frase/Párrafo y se ve en Palabra. **Build 32:** Frase de práctica 20-55 car. (`PRACTICA_MAX/MIN`; corta en , ; : — y luego antes de conectores, preposiciones o espacio si >75); fondo mandarina en Practicar (`practica_*`); `VozHumana.alTerminar` con respaldo por duración (Comparar en Palabra no seguía con la voz propia); grabación mínima 1 s; borrado único de las grabaciones de la build 29. **Build 33:** en Palabra, cuenta de 1 (0,6 s) y parada automática a los 2,5 s.
   - **3. Guardar y repasar: build 34, probado OK por Jorge**. Panel: "☆ Guardar / ★ Guardada" (frase resaltada ≤150 car. que no sea el párrafo entero, o la palabra; contexto = oración, o trozos de práctica si >220 car.; def en inglés). `Vocabulario.java`: `files/vocabulario.json`, clave = texto en minúsculas, SM-2 simplificado (Otra vez = vuelve en la sesión; Bien 1→3→×fac; Fácil 3→7→×fac×1,3), borrado como marca. Inicio: tarjeta "🔁 Repasar · N para hoy". `RepasoActivity`: oración con hueco (frase: primera palabra de pista) + Meaning → Mostrar (palabra, IPA, voz humana o TTS) → Otra vez/Bien/Fácil; Abrir en el texto (extras `ir_parrafo/ir_ini/ir_fin`), Quitar. Drive: `vocabulario.datos` (sin .json para que versiones viejas no lo tomen por documento), gana `mod` más reciente.
3. **Claude (API de Anthropic)**: traducción en contexto, idea raíz, frases; con caché. Jorge crea la clave; se pega una vez en la app, nunca en el chat ni en el repo.
4. **Azure Speech**: voz neuronal lenta y natural para frases; evaluación de pronunciación (Pronunciation Assessment, plan gratuito 5 h/mes). Jorge crea la cuenta y la clave.
5. Botón **Sonidos** (tabla fija de ~44 sonidos del inglés), vocabulario guardado (SQLite), OCR de PDF escaneados, podcasts sincronizados, música con letra sincronizada (solo letras obtenidas legalmente por el usuario; dominio público antes de 1929 sin restricción).
6. Si algún día va a Google Play: registrar en Google Cloud la huella de firma de Play.
