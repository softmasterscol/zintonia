# Zintonia (SoftmastersCol)
Reproductor de listas M3U para TV. La app sale VACIA: el usuario agrega su propia lista.
Diferencial: busqueda tolerante (sin tildes, con errores, cualquier orden; nombre/grupo/numero).

## Estructura
- index.html, appinfo.json, css/, js/, fonts/, img/, icon80.png, icon130.png  -> la app
- js/lib.js (M3U + busqueda), nav.js (control remoto), views.js (pantallas), live.js (TV en vivo), player.js, main.js

## Diseño (0.4.0)
- Menú lateral flotante solo con íconos (Buscar, Inicio, TV en vivo, Favoritos, Mis listas); el nombre aparece al enfocar.
- Barra superior con la lista activa, la hora y la fecha.
- Inicio: banner con el último canal visto y filas "Continuar viendo", "Canales favoritos" y "Grupos".
- TV en vivo: grupos | canales | vista previa. Al moverse por la lista, el canal se ve en el recuadro;
  OK lo pasa a pantalla completa sin recargar y Atrás vuelve al recuadro.
- Colores de marca: fondo #0C0A1A, morado #7C3AED, foco verde lima #A3E635. Fuente Inter.
- herramientas/ -> .bat para empaquetar, instalar en el TV y probar en el PC
- tests/test-lib.js -> `node tests/test-lib.js`
- pruebas/lista-prueba.m3u -> lista de ejemplo (NO va dentro de la app)

## Regla importante
Codigo ES5 (sin let/const/flechas/fetch): el navegador de webOS 3 es antiguo.

## Instalar en el TV LG
1. TV: app "Developer Mode" -> ON, Key Server ON, anotar IP.
2. PC: `npm install -g @webos-tools/cli` (una vez).
3. Doble clic en herramientas\instalar_en_tv.bat.

## Android TV / Fire TV / Onn: app nativa en Kotlin (android-app/) — desde 1.0.0
- App nativa con Jetpack Compose y Media3/ExoPlayer: el mismo diseño y las mismas funciones de la versión web,
  pero más rápida (sin WebView) y con un solo reproductor para la vista previa y la pantalla completa.
- `herramientas\android_compilar.bat` corre las pruebas y genera `dist\Zintonia-android.apk` (necesita Android Studio
  abierto una vez para que instale Java y el SDK). `herramientas\android_instalar.bat` (botón "Android: instalar por red" del Command Center) instala por red la última versión publicada.
  `herramientas\android_instalar_ultima.bat [IP]` no necesita Android Studio: baja adb de Google si falta, baja el APK
  publicado (release apk-latest), lo instala encima por ADB en red y abre la app.
  Con `auto` (`android_instalar_ultima.bat 192.168.1.155 auto`) no pregunta nada ni espera teclas: así lo usa el
  Command Center. Espera hasta 90 s a que se acepte el permiso de depuración en el TV.
- Mismo applicationId (`com.softmasterscol.zintonia`) y misma firma (`android-tv/firma/debug.keystore`):
  instala encima de la versión web sin desinstalar. versionCode = minutos desde 1970 (siempre sube); versionName en
  `android-app/app/build.gradle.kts` (`zVersion`).
- Datos del usuario: al abrir por primera vez, `data/WebMigration.kt` lee lo que guardó la versión web
  (listas, canales, favoritos, recientes, formato) y lo pasa a la app nativa. Se hace una sola vez.
- Listas precargadas (canales abiertos): "Español (prueba)" en equipos nuevos; "Colombia"
  (iptv-org `countries/co.m3u`, canales nacionales), "Free-TV (mundo)" (`Free-TV/IPTV playlist.m3u8`) e
  "iptv-org (todos)" (`index.m3u`, unos 11.000 canales) en todos los equipos. Cada una se agrega una sola vez:
  si el usuario la quita, no vuelve.
- Guía de programación (desde 1.3.0, `data/Epg.kt`): guías XMLTV (.xml o .xml.gz). Vienen dos de Colombia
  (`iptv-epg.org epg-co.xml.gz`, con los mismos tvg-id de iptv-org, y `epgshare01 epg_ripper_CO1.xml.gz`). Se agregan más desde "Agregar lista": si el enlace es una guía, se guarda
  como guía. Muestra "Ahora" (con barra de avance) y "Después" en TV en vivo, y "Ahora / Después" en pantalla
  completa. Los canales se emparejan por tvg-id y, si no, por nombre simplificado y país
  ("Caracol TV (1080p)" = "Caracol", "Canal RCN" = "RCN"). Se descarga de nuevo cada 12 horas; solo se guardan
  los programas de las próximas 36 horas. Pruebas en `EpgTest.kt`.
- Código:
  - `data/` M3U (`M3u.kt`, con `#EXTVLCOPT` y `|User-Agent=` estilo Kodi), búsqueda tolerante (`Search.kt`),
    listas/favoritos/recientes guardados en el equipo (`Repo.kt`), textos (`Text.kt`).
  - `player/ZPlayer.kt`: ExoPlayer con TS y HLS, decodificador por hardware con respaldo por software,
    reconexión automática, vigilancia de imagen congelada (posición y cuadros decodificados) y de carga eterna.
    Sin filtros de video por GPU (el filtro anti-rayas de la versión web era la causa más probable de los canales congelados).
  - `ui/` pantallas en Compose. Todo se diseña a 1280 x 720 y se escala a la pantalla.
- Radios de carro y pantallas táctiles (desde 1.6.0): la escala usa el lado que más limita (ancho/1280 o alto/720),
  así en pantallas alargadas como 1920 x 720 o 1024 x 600 no se corta nada. En pantalla completa, tocar = OK
  (información, lista de canales, reintentar) y deslizar arriba/abajo = cambiar de canal; en la lista de canales
  se toca el canal. Se instala igual por ADB: `herramientas\android_instalar_ultima.bat IP_DEL_RADIO`.
- Control remoto en pantalla completa: ▲▼ o CH+/CH- = cambiar canal, OK o ▶ = lista de canales (o reintentar si falló),
  ◀ = formato (original, llenar, estirar), números = ir al canal, amarillo = favorito, Atrás = volver a la vista previa o salir.
- Campos de texto con control remoto (1.6.1): OK abre el teclado; si se cierra el teclado con Atrás, ▲▼ salen del campo
  (antes las flechas se quedaban atrapadas). Desde el enlace, ▼ va directo a "Guardar lista".
- Pruebas: `cd android-app && gradlew :app:testReleaseUnitTest` (las mismas de `tests/test-lib.js`).
  Capturas de todas las pantallas sin TV: `gradlew :app:testDebugUnitTest -Pcapturas` (quedan en `android-app/capturas/`).
- Decodificadores propios (desde 1.1.0): muchos canales nacionales (Canal 1, Capital, Señal Colombia, Citytv,
  Trece, canales regionales) llegan en MPEG-2 con audio MP2, y Caracol/RCN HD2 en H.264 con audio MP2. Muchos
  TV box y Fire TV no traen decodificador para eso (Jellyfin los convierte en el servidor; la app no puede).
  Por eso la app incluye FFmpeg mediante NextLib (`io.github.anilbeesetti:nextlib-media3ext`): primero usa el
  decodificador del equipo y, si no sabe abrir el formato o falla, usa FFmpeg. Probado en un emulador Android 9
  sin decodificadores MPEG-2/MP2 con segmentos reales de Canal 1 y Caracol HD2.
- Revisar canales (desde 1.2.0, más estricto desde 1.4.0): en "Mis listas", "Revisar ahora" prueba todos los canales
  como lo haría el reproductor (`data/Checker.kt`, pruebas en `CheckerTest.kt`):
  - HLS: baja la lista maestra, elige la calidad más liviana, baja la lista de segmentos y el último segmento.
  - Lo que llega debe ser video de verdad (TS con su byte 0x47 cada 188 bytes, MP4/fMP4, AAC, ID3...). Páginas de
    error con código 200, JSON e imágenes con el video escondido no cuentan (antes bastaba con que llegaran bytes).
  - Marca el motivo: CAÍDO (no responde o no es video), LENTO (el segmento baja más despacio de lo que dura; los
    lentos se prueban otra vez de a 2 para no confundir con la descarga de 8 a la vez), CONGELADO (la hora de la
    lista es vieja y, pedida otra vez, no aparece ningún segmento nuevo), PROTEGIDO (DRM: SAMPLE-AES, Widevine...),
    NO COMPATIBLE (HEVC/AV1 sin decodificador por hardware en el equipo). AES-128 sí se acepta si la llave baja.
  - Además, si el reproductor no logra abrir un canal por un error del canal (respuesta del servidor, formato,
    decodificación; no la red de la casa), lo marca CAÍDO. Si un canal marcado se logra ver, se desmarca solo.
  - "Ocultar los que fallan" los quita de TV en vivo, Buscar e Inicio. No se borran. Se guarda en `caidos.dat`
    (enlace y motivo).
  - "Eliminar los que fallan" (desde 1.5.0) los borra de raíz de las listas guardadas, menos los LENTOS (dependen
    del internet de la casa). Quedan anotados en `eliminados.dat` y se saltan cada vez que se actualiza una lista, así
    no vuelven. "Recuperar eliminados" borra esa nota y descarga otra vez las listas completas. Prueba: `PurgeTest.kt`.
- Solo se empaquetan librerías ARM (armeabi-v7a, arm64-v8a). Para probar en un emulador x86_64:
  `gradlew :app:assembleDebug -PtodasAbi`.
- La carpeta `android-tv/` (Capacitor) queda solo como referencia; ya no se publica.

## Licencia
GPL-3.0 (archivo `LICENSE`), porque la app incluye NextLib, que es GPL-3.0. El código fuente es este repositorio.

## Descarga del APK Android (Downloader)

- Código de Downloader: **2557242** (aftv.news/2557242)
- Apunta a: https://github.com/softmasterscol/zintonia/releases/download/apk-latest/Zintonia-android.apk
- El enlace es fijo: cada push a `main` corre las pruebas, recompila la app nativa y reemplaza el APK.
