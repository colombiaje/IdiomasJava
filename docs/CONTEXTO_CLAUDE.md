# Informe de contexto — App Android de aprendizaje de inglés

Fecha: 13 dic 2026. Origen: chat "Agentes de IA vs skills" (lector web del Timeo).

## 1. Quién y cómo trabajamos
- Usuario: Jorge (Colombia), hispanohablante, principiante en inglés. Quiere hacerse entender (acepta algo de acento), con la mejor exactitud posible, sobre todo en pronunciación.
- Método (el de BalanceJava): diagnosticar y explicar opciones antes de cambiar código → cambios conservadores → push a GitHub → build (APK) con enlace en el chat → prueba en dispositivos → informe en puntos numerados con causa raíz → corrección.
- Dispositivos de prueba: Xiaomi 13T (teléfono) y Xiaomi Pad 5 (tableta).
- Android Studio: el proyecto también se clona en el computador de Jorge y se mantiene al día con `git pull` cuando haga falta (revisar código, compilar localmente). Desde el inicio el proyecto debe abrir y compilar sin cambios en Android Studio (estructura Gradle estándar, sin claves en el repo).
- Primero los pendientes pequeños; lo complejo al final. Respuestas breves y directas.

## 2. Antecedente: lector web (ya existe)
- Repositorio: colombiaje/Idiomas. Lector: `pagina/index.html` (artifact "Lector de inglés: Timeo"). Texto limpio: `ingles/lecturas/platon/timaeus-jowett.json` (Jowett 1871).
- Funciones: tocar palabra/frase → idea raíz, traducción en contexto, IPA, sílabas, guía para hispanohablantes, ejemplo, etimología, formación, aviso de arcaísmo; botón Sonidos; vocabulario guardado; pestaña Pronunciar (pares mínimos + semáforo por sonido).
- Principios del método (README del repo): Platón (*Crátilo*): idea raíz y descomposición en sonidos/sílabas; Aristóteles (*Peri Hermeneias*): asociar palabra con la idea antes que con la traducción; palabras siempre dentro de una frase.
- Límites encontrados (motivo de la app nativa):
  1. Audio: no suena dentro de la app de Claude en Android; sí en Chrome.
  2. Pronunciación: el reconocimiento convierte a texto la palabra más probable y "corrige" errores; solo detecta errores que cambian la palabra (~50-60 %).
- Verificación de exactitud (muestra 13 palabras, `ingles/verificacion/`): IPA 13/13, traducción 13/13, origen etimológico 13/13; 3 fallos en detalles (rutas intermedias, hipótesis dadas como hecho).

## 3. Decisiones tomadas para la app
- Lenguaje: **Java + Android Studio** (no Flutter: el SDK oficial de Azure es para Java/Android).
- Esquema **híbrido**:
  - Diccionario abierto (datos de Wiktionary/kaikki) dentro de la app → IPA y etimología con fuente, gratis y sin internet.
  - API de Anthropic solo para lo que requiere comprensión: traducción en contexto, idea raíz, frases. Guardar respuestas (caché) para no pagar dos veces. Estimado: USD 5-12/mes con ~50 consultas/día.
  - Botón **Sonidos** sin API: tabla fija escrita una vez con los ~44 sonidos del inglés (cómo se forma, comparación con español, error típico) + IPA del diccionario + ejemplos con la voz de Android.
- Audio modelo: TextToSpeech de Android.
- Evaluación de pronunciación: **Azure Speech – Pronunciation Assessment** (puntaje por fonema, palabra y fluidez). Plan gratuito: 5 horas de audio/mes, compartidas con la transcripción de Azure. Además: grabar la propia voz y compararla con la voz modelo.
- Podcasts: RSS; usar transcripción del podcast si existe; si no, dos opciones: (1) gratuita dentro del teléfono (por defecto) y (2) Azure si no alcanza o se necesita más precisión. Texto resaltado sincronizado con el audio; tocar palabra → explicación.
- Música: el usuario carga su audio y sus letras (inglés y, si las tiene, español) obtenidas legalmente; la app sincroniza (archivo LRC, o modo manual de marcar el inicio de cada línea). Tocar palabra/frase → explicación. Claude no suministra letras con derechos ni traduce canciones completas con derechos; canciones de dominio público (antes de 1929): todo disponible.
- Vocabulario y estadísticas de pronunciación persistentes (SQLite).

## 4. Plan por fases (estimado ~4-6 semanas al ritmo de BalanceJava)
1. Lector (textos del repo) + TTS + explicaciones (diccionario + Claude con caché) + vocabulario — 1-2 semanas.
2. Pronunciación con Azure + grabar/comparar + semáforo por sonido — 1 semana.
3. Podcasts sincronizados — 1-2 semanas.
4. Música con letra sincronizada — 1 semana.

## 5. Identidad del proyecto (decidido)
- Repositorio y proyecto de Android Studio: **colombiaje/IdiomasJava**.
- Identificador de la app (applicationId / paquete): **com.colombiaje.idiomas** (neutro; no cambia aunque cambie el nombre visible).
- Nombre visible de la app: **Crátilo** (en código y archivos sin tilde: `Cratilo`).
- Lema en la pantalla de inicio: **Onoma y Rhema** (ὄνομα y ῥῆμα: nombre y verbo; su unión forma el lógos — Platón, *Sofista*; Aristóteles, *Peri Hermeneias*).
- Nombre alternativo reservado: **Onorema** (búsqueda del 13 dic 2026 sin coincidencias). Antes de publicar en Google Play, verificar marca "Crátilo" en la SIC.

## 6. Pendientes al inicio del chat nuevo
- Crear cuentas y claves: API de Anthropic y Azure Speech (el usuario las crea; las claves nunca se escriben en el chat ni en el repo).
- ~~Versión mínima de Android~~ → decidido 13 dic 2026: minSdk 26 (Android 8), compileSdk/targetSdk 35 (mismas versiones de herramientas que BalanceJava; subir a 36 cuando se actualice Android Studio/AGP). Pad 5 = Android 13; 13T Pro = Android 16.

## 7. Estructura inicial (13 dic 2026)
- Proyecto Gradle estándar (AGP 8.9.0, Gradle 8.11.1, Java 17 — igual que BalanceJava, que compila en el PC de Jorge), módulo `app`, pantalla de inicio con nombre y lema.
- APK: workflow manual `.github/workflows/build-apk.yml` (Actions → Run workflow). Con los 4 secretos `RELEASE_*` sale release firmado; sin ellos, APK debug.

## 8. Estado al 13 dic 2026, 19:45 (pausa)
- Fase 1, paso 1 hecho (build 3): botón "Leer: Timeo", texto Jowett en assets, tocar palabra → resalta, suena (TTS) y muestra su frase; botones Palabra/Frase/Párrafo/Detener, interruptor Lento; recuerda el párrafo.
- 13T: build 3 instalado (debug); pendiente su prueba y observaciones.
- Pad 5: corre desde Android Studio (git pull + Run). Los APK debug de GitHub no instalan ("No se instaló la app"); causa no confirmada. Solución prevista: cargar los 4 secretos RELEASE_* (Settings → Secrets and variables → Actions) para tener APK firmado; si se quiere confirmar la causa: `adb install` del APK.
- CI: un fallo transitorio por límite de Maven Central (HTTP 429); al relanzar pasó.

## 9. Firma (14 dic 2026)
- Llave propia de Crátilo creada por Jorge (alias `cratilo`, archivo fuera del repo) y cargada en los 4 secretos RELEASE_*. Desde build 5 los APK de GitHub salen release firmados y se instalan encima. Las versiones de Android Studio (firma debug) no se instalan encima de estas: desinstalar antes, o probar con el APK.

## 10. Estado al 14 dic 2026, 15:50 (build 14)
- Lector: secciones con jerarquía visual (encabezado azul, título, papel, panel con manija que sube/baja), buscador en la obra, selección libre (mantener pulsada la palabra inicial y tocar la final), velocidades Lento/Medio/Normal (TTS 0.3/0.55/0.85 + pausas 700/300 ms en comas y cortes; medición: 50 / 37,5 / 25 s).
- Diccionario Wiktionary (kaikki) solo de las palabras de las lecturas incluidas: IPA, sílabas, español, definición, lema, etimología, cada propiedad con su color. Workflow manual "Generar diccionario".
- Palabra: voz humana Wikimedia (US/UK), descarga una vez, velocidad sin cambiar el tono (0.5/0.75/1x). Se descartan grabaciones que son frases ("was" débil = "I was there").
- Biblioteca: Timeo + documentos importados (TXT, EPUB, PDF con texto, DOCX, HTML) por selector del sistema o Compartir → Crátilo (también enlaces web). Posición por documento. .doc antiguo y PDF escaneado: no.
- Siguiente: diccionario opción C (diccionario completo descargable una vez + consulta en línea si falta). Después: Claude (traducción en contexto, idea raíz) y Azure (voz neuronal lenta para frases, evaluación de pronunciación).

## 11. Ideas anotadas para el desarrollo
- (14 dic 2026, Jorge) Pequeña base de datos de enlaces para buscar libros y documentos de interés o científicos en internet (p. ej. Project Gutenberg, Standard Ebooks, arXiv, etc.), mostrada en un panel inferior desplegable hacia arriba para tocarlos. Pendiente de definir la lista y si el usuario puede agregar enlaces.
- Formatos: preferir EPUB sobre PDF (el EPUB trae los párrafos/versos marcados; el PDF se adivina por posición).

## 12. Estado al 15 dic 2026 (build 19)
- Google Cloud: proyecto "Cratilo", cliente Android (com.colombiaje.idiomas + SHA-1 de cratilo-release.jks), permiso drive.file, app publicada (En producción). Páginas públicas en rama gh-pages: https://colombiaje.github.io/IdiomasJava/ (inicio, privacidad.html, condiciones.html).
- Sincronización con Drive (carpeta "Crátilo": <id>.json por documento + estado.json con borrados y posiciones). Completa al abrir el inicio; rápida (solo estado.json) en el lector: espera máx. 4 s al abrir, sube 3 s después de tocar, revisa cada 15 s.
- Corregido (build 18): la salida del lector sin tocar nada guardaba la posición con hora actual y pisaba la del otro equipo.
- Pendiente de prueba de Jorge: build 19 (posición casi en tiempo real entre 13T y Pad 5).
- Siguiente: diccionario completo (opción c), base de enlaces a libros, Claude (traducción en contexto), Azure (voz neuronal y evaluación de pronunciación).
