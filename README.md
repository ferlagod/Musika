# Musika

Reproductor de música local para Android, hecho con Kotlin, Jetpack Compose y Material 3.

## Funciones

- **Biblioteca**: canciones, álbumes, artistas, géneros, carpetas y listas, con búsqueda que no distingue tildes ni mayúsculas.
- **Varias colas** con nombre y posición guardadas, al estilo de Musicolet.
- **Reproductor completo** con fondo degradado a partir de la carátula, letras sincronizadas, temporizador de apagado, ecualizador y fundido entre canciones.
- **Mini‑reproductor flotante** que se despliega deslizando hacia arriba.
- **Notificación multimedia** con aleatorio y «Me gusta». Al tocarla se abre el reproductor.
- **Android Auto**: pestañas Recientes, Biblioteca, Carpetas y Listas, con carátulas, búsqueda y búsqueda por voz.
- **Editor de etiquetas y letras** (JAudioTagger).
- **Descubrir**: recomendaciones a partir de tus Favoritas. Opcionalmente usa Last.fm con tu propia clave.

## Requisitos

- Android 8.0 (API 26) o superior
- Android Studio con JDK 17 o superior

## Compilar

```bash
./gradlew :app:assembleDebug        # depuración
./gradlew :app:assembleOptimizada   # R8 activado, firmada con la clave de depuración (para probar la fluidez real)
./gradlew :app:testDebugUnitTest    # pruebas unitarias
```

> **Nota:** no uses `connectedAndroidTest` en tu móvil personal. Desinstala la app y se pierden las colas, las listas y las favoritas.

## Arquitectura

- `ui/`: pantallas Compose y ViewModels (Hilt)
- `domain/`: modelos, interfaces de repositorios y casos de uso
- `data/`: Room, DataStore, MediaStore y servicios remotos
- `playback/`: `PlaybackService` (Media3 `MediaLibraryService`), colas, árbol de Android Auto y proveedor de carátulas

## Desarrollador

Fernando Lago (ferlagod) · [ferlagod.eu](https://ferlagod.eu)

## Licencia

Copyright (C) 2026 Fernando Lago Dávila (ferlagod)

Musika es software libre: puedes redistribuirlo y modificarlo bajo los términos de la
[Licencia Pública General de GNU, versión 3](LICENSE) o (a tu elección) cualquier versión posterior.
Se distribuye sin ninguna garantía.
