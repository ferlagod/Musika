# Reglas de R8 para la compilación optimizada/release.
# Las librerías habituales (Retrofit, OkHttp, Room, Hilt, kotlinx-serialization, Media3, Coil) traen
# sus propias reglas; aquí solo van las que usan reflexión sin declararlo.

# JAudioTagger instancia los marcos ID3 por nombre (Class.forName("...FrameBody" + id))
-keep class org.jaudiotagger.** { *; }
-dontwarn org.jaudiotagger.**

# NewPipeExtractor ejecuta JavaScript de YouTube con Rhino, que genera y carga clases en tiempo real
-keep class org.schabi.newpipe.extractor.** { *; }
-keep class org.mozilla.javascript.** { *; }
-keep class org.mozilla.classfile.** { *; }
-dontwarn org.mozilla.javascript.**
-dontwarn org.mozilla.classfile.**
-dontwarn java.beans.**
-dontwarn javax.script.**
-dontwarn javax.lang.model.**

# Glance crea los ActionCallback de los widgets por reflexión (Class.newInstance): sin esto R8
# quita el constructor y ningún botón del widget funciona en la versión optimizada
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }

# Trazas de error legibles en los informes de fallos
-keepattributes SourceFile,LineNumberTable
