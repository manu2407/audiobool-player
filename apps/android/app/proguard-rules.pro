# JNI: native code resolves these symbols by name at runtime.
-keep class com.shrovia.player.bridge.NativeBridge { *; }
-keep class com.shrovia.player.bridge.NativeBridge$LibraryWatchCallback { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.shrovia.player.**$$serializer { *; }
-keepclassmembers class com.shrovia.player.** {
    *** Companion;
}
-keepclasseswithmembers class com.shrovia.player.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Domain models & state classes: prevent field renaming or stripping by R8
-keep class com.shrovia.player.model.** { *; }
-keep class com.shrovia.player.discovery.** { *; }
-keep class com.shrovia.player.repository.** { *; }
-keep class com.shrovia.player.playback.** { *; }
-keep class com.shrovia.player.download.** { *; }
-keep class com.shrovia.player.metadata.** { *; }

