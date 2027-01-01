<div align="center">
  <img src="Logo%20Musika.png" alt="Logo de Musika" width="128" />
  <h1>Musika</h1>
  <p>Reproductor de música local para Android, construido con Kotlin, Jetpack Compose, Material 3 y Media3.<br />
  Diseñado para bibliotecas grandes, sin anuncios ni cuentas, rápido, personalizable y 100 % tuyo.</p>
</div>

> **Estado actual:** versión estable **`1.0.5`**. Lista para el día a día; puedes guardar tus listas, colas y ajustes en cualquier momento desde *Ajustes → Copia de seguridad*.

## Capturas

<p align="center">
  <img src="docs/capturas/inicio.webp" alt="Inicio" width="200" />
  <img src="docs/capturas/reproductor.webp" alt="Reproductor" width="200" />
  <img src="docs/capturas/letra.webp" alt="Letras sincronizadas" width="200" />
  <img src="docs/capturas/biblioteca.webp" alt="Biblioteca" width="200" />
</p>
<p align="center">
  <img src="docs/capturas/descubrir.webp" alt="Descubrir" width="200" />
  <img src="docs/capturas/resumen.webp" alt="Tu resumen" width="200" />
  <img src="docs/capturas/ecualizador.webp" alt="Ecualizador" width="200" />
</p>

Más información en [ferlagod.eu/musika](https://ferlagod.eu/musika).

## Instalación y actualizaciones con Obtainium

La forma más cómoda de instalar Musika y mantenerlo actualizado automáticamente desde GitHub Releases es mediante **[Obtainium](https://github.com/ImranR98/Obtainium)**. Con Obtainium ya instalado, pulsa este botón desde el móvil:

<p align="center">
  <a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/ferlagod/Musika">
    <img src="docs/badge_obtainium.png" alt="Añadir Musika a Obtainium" height="60" />
  </a>
</p>

Si prefieres añadirla a mano:

1. Abre **Obtainium** y pulsa **Añadir app** (*Add App*).
2. Introduce la URL del repositorio:
   ```text
   https://github.com/ferlagod/Musika
   ```
3. Pulsa **Añadir** y luego **Instalar**.

A partir de ese momento Obtainium comprobará nuevas versiones automáticamente y las instalará encima conservando tus colas, listas, favoritas y ajustes.

### Instalación manual

También puedes descargar el último archivo `.apk` directamente desde la sección de [Releases](https://github.com/ferlagod/Musika/releases) e instalarlo en tu dispositivo (requiere activar la instalación desde fuentes desconocidas).

> **Nota sobre firmas:** las versiones publicadas en GitHub Releases van firmadas con la clave de lanzamiento. Si vienes de una compilación local `debug` u `optimizada`, haz primero una copia de seguridad en *Ajustes → Copia de seguridad*, desinstala la compilación local, instala el APK de Releases y restaura tu copia.

## Funciones

### Biblioteca y organización
- **Inicio renovado:** accesos rápidos con color propio, tarjeta de estadísticas (*Tu resumen*), tus colas, escuchado recientemente y sección diaria *Redescubre*.
- **Biblioteca completa:** canciones, álbumes, artistas, géneros, carpetas reales y listas, con búsqueda instantánea que ignora tildes y mayúsculas.
- **Listas inteligentes automáticas:** *Añadidas este mes*, *Más escuchadas*, *Nunca escuchadas* y *Alta calidad* (lossless), además de listas propias e **importación M3U desde Musicolet**.
- **Tus propias listas inteligentes:** elige las reglas (género, artista, años, escuchas, fecha en que se añadió, tiempo sin sonar, favoritas, sin pérdida), el orden y el máximo de canciones, y la lista se mantiene sola.
- **Tu resumen:** semana, mes, año o todo el historial, con gráficos de actividad y por horas, comparación con el periodo anterior, rachas, novedades y tus canciones, artistas y géneros por escuchas o por tiempo.
- **Control total de la biblioteca:** opción para limitarla a la carpeta `Music/`, filtro de duración mínima, carpetas excluidas, detector de duplicados y revisión de archivos dañados (enviables a la papelera).
- **Copia de seguridad y restauración:** exportación e importación en JSON de listas (también las inteligentes), favoritas, colas, perfiles de ecualizador, historial y preferencias. Puede hacerse **sola cada día o cada semana** en la carpeta que elijas, conservando las 7 últimas.
- **Cambio de móvil sin pérdidas:** favoritas, listas, colas e historial se vuelven a enlazar con cada canción aunque Android le asigne otro identificador.

### Colas y reproducción
- **Varias colas simultáneas** al estilo Musicolet, con nombre propio, reordenación arrastrando, gestos deslizables para añadir a la cola y posición guardada en cada una.
- **Reproductor inmersivo:** fondo dinámico difuminado con paleta extraída de la carátula, barra de progreso ondulada, indicador de formato y calidad real (`FLAC`, `MP3 · 320 kbps`...), carrusel de carátulas deslizable y selector nativo de salida de audio.
- **Controles avanzados:** repetición A–B, velocidad y tono independientes, temporizador de apagado (minutos o fin de pista), posición recordada con saltos `±15 s` para pistas largas (≥ 20 min) y botón *«No me gusta»* protegido con papelera de Android 11+ y confirmación configurable.
- **Letras sincronizadas:** lectura de archivos `.lrc` locales y descarga desde LRCLIB (individual o masiva en segundo plano), ajuste de desfase `±0,5 s` guardado por canción y **tarjetas compartibles** de canción o de 1–4 versos.

### Sonido y ecualizador
- **Ecualizador de 10 bandas** (`DynamicsProcessing`, 31 Hz–16 kHz en Android 9+, con respaldo de 5 bandas), preamplificador (`-12..+12 dB`), limitador anti-clipping, sliders verticales táctiles con anclaje háptico en `0 dB` y refuerzo de graves.
- **Perfiles de audio:** presets integrados, perfiles personalizados y asignación automática por salida (altavoz, auriculares con cable, Bluetooth).
- **Transiciones y volumen:** fundido cruzado (*crossfade*) entre pistas, fundido suave al reproducir/pausar, normalización ReplayGain (pista o álbum), omitir silencios y reanudación automática por Bluetooth.

### Etiquetas, carátulas y descubrimiento
- **Editor de etiquetas y letras** integrado (JAudioTagger) con búsqueda online.
- **Completado automático en segundo plano:** rellena únicamente campos vacíos (carátulas, álbum, año y género musical) combinando herencia local, iTunes Search (portadas 600×600 y género rápido por artista), MusicBrainz y Cover Art Archive, con compresión automática de portadas, desglose por tipo y reintento selectivo de no encontradas.
- **Descubrir:** recomendaciones a partir de tus Favoritas, tu historial y **tus géneros más escuchados** (chips interactivos por género y playlists recomendadas), escucha previa sin descargar y descargas integradas. Los artistas parecidos y las novedades salen de Deezer (con ListenBrainz y MusicBrainz de reserva) y el resto de YouTube Music, sin clave ni cuenta; opcionalmente puedes poner tu propia clave de Last.fm.
- **Privacidad:** no hay cuentas ni analíticas, y la app solo se conecta para las funciones que se detallan en [Privacidad](#privacidad).

### Integración con Android y diseño
- **Android Auto:** pestañas Recientes, Biblioteca, Carpetas y Listas, con carátulas, búsqueda y búsqueda por voz.
- **Notificación y reanudación del sistema:** controles rápidos y soporte de *Media Resumption* en SystemUI y botones Bluetooth.
- **Widgets y accesos directos:** widgets de pantalla de inicio (compacto y expandido con Jetpack Glance) y accesos directos del launcher (*Mezcla aleatoria*, *Favoritas*, *Buscar*).
- **Personalización:** tema claro/oscuro/sistema, Material You (Android 12+), **Negro puro OLED**, acento dinámico desde la carátula, tipografía *Plus Jakarta Sans*, navegación adaptativa (`NavigationRail` en pantallas anchas) e interfaz en **español, inglés, francés, italiano y alemán**.

## Privacidad

Musika no tiene cuentas, anuncios ni analíticas, y tu música, listas e historial no se suben a ningún servidor de la app. Solo se conecta a servicios externos en estos casos:

| Función | Cuándo se conecta | Qué envía | A quién |
|---|---|---|---|
| *Descubrir* | Al abrir la pestaña, buscar o escuchar una muestra | Artistas, canciones y géneros de tu biblioteca, y lo que busques | YouTube, Deezer, ListenBrainz, MusicBrainz, Cover Art Archive y, si pones tu clave, Last.fm |
| Fotos de artistas de tu biblioteca | Automáticamente, al aparecer un artista en pantalla. Se puede desactivar en *Ajustes → Privacidad → Fotos de artistas en línea* | Nombres de los artistas que aparecen en pantalla | YouTube |
| Letras | Al pedir una descarga, individual o masiva | Título, artista, álbum y duración | LRCLIB |
| Etiquetas y carátulas | Al buscar en el editor o iniciar el completado automático | Título, artista y álbum | MusicBrainz, Cover Art Archive e iTunes Search |
| Descargas | Al descargar, al ver la lista de descargas y, una sola vez, al reparar descargas antiguas sin etiquetas | La dirección del audio o de la carátula | YouTube y el servidor de la carátula |

Como en cualquier conexión, esos servicios ven también tu dirección IP. Aparte, si tienes activada la copia de seguridad de Android, el sistema puede guardar los datos de la app en tu cuenta de Google.

## Requisitos

- **Dispositivo:** Android 8.0 (API 26) o superior (`targetSdk = 37`).
- **Compilación:** Android Studio reciente y **JDK 25** (configurado en `gradle/gradle-daemon-jvm.properties`; compatibilidad bytecode Java 17).

## Compilar

```bash
./gradlew :app:assembleDebug        # depuración
./gradlew :app:assembleOptimizada   # R8 activado, firmada con la clave de debug (para probar la fluidez real)
./gradlew :app:testDebugUnitTest    # pruebas unitarias
./gradlew :app:lintDebug            # análisis estático
```

> **Nota:** no uses `connectedAndroidTest` en tu móvil personal. Desinstala la app y se pierden las colas, las listas y las favoritas.

Cada `push` a `main` y cada *pull request* pasan en GitHub Actions las pruebas unitarias, el lint y la compilación optimizada ([`ci.yml`](.github/workflows/ci.yml)).

## Arquitectura

- `ui/`: pantallas Jetpack Compose, temas, navegación y ViewModels (Hilt).
- `domain/`: modelos, casos de uso e interfaces de repositorios.
- `data/`: Room, DataStore, MediaStore, JAudioTagger, WorkManager y clientes remotos (MusicBrainz, Cover Art Archive, iTunes Search, LRCLIB, Deezer, ListenBrainz, Last.fm, NewPipeExtractor).
- `playback/`: `PlaybackService` (Media3 `MediaLibraryService`), gestión de colas, efectos de audio, árbol de Android Auto y proveedor de carátulas.
- `widget/`: widgets de pantalla de inicio con Jetpack Glance.

## Desarrollador

Fernando Lago (ferlagod) · [ferlagod.eu](https://ferlagod.eu)

## Licencia y marca

Copyright (C) 2026 Fernando Lago Dávila (ferlagod)

Musika es software libre: puedes redistribuirlo y modificarlo bajo los términos de la
[Licencia Pública General de GNU, versión 3](LICENSE) o (a tu elección) cualquier versión posterior.
Se distribuye sin ninguna garantía.

El nombre **Musika** y su logotipo (`Logo Musika.png`) identifican la versión oficial del proyecto. Si creas un fork o redistribuyes una versión modificada, debes usar un nombre y un logotipo distintos para no confundirla con la aplicación oficial.
