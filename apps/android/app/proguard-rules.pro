# JNI: native code resolves these symbols by name at runtime.
-keep class com.book.player.bridge.NativeBridge { *; }
-keep class com.book.player.bridge.NativeBridge$LibraryWatchCallback { *; }

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keep,includedescriptorclasses class com.book.player.**$$serializer { *; }
-keepclassmembers class com.book.player.** {
    *** Companion;
}
-keepclasseswithmembers class com.book.player.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Domain models & state classes: prevent field renaming or stripping by R8
-keep class com.book.player.model.** { *; }
-keep class com.book.player.discovery.** { *; }
-keep class com.book.player.repository.** { *; }
-keep class com.book.player.playback.** { *; }
-keep class com.book.player.download.** { *; }
-keep class com.book.player.metadata.** { *; }

