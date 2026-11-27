# JNI: native code resolves these symbols by name at runtime.
-keep class com.shrovia.player.bridge.NativeBridge { *; }
-keep class com.shrovia.player.bridge.NativeBridge$LibraryWatchCallback { *; }
-keep class dev.m4btool.M4bTool { *; }

# WorkManager instantiates workers reflectively.
-keep class com.shrovia.player.download.BookDownloadWorker {
    public <init>(android.content.Context, androidx.work.WorkerParameters);
}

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

# R8 diagnostics
-printusage build/outputs/mapping/release/usage.txt
-printseeds build/outputs/mapping/release/seeds.txt
