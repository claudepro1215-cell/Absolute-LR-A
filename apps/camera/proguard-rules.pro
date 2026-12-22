# Called from native code by name (cpp/fusion_jni.cpp).
-keep class dev.absolutelr.camera.process.FusionNative { *; }
-keep interface dev.absolutelr.camera.process.PreviewListener { *; }
-keepclassmembers class * implements dev.absolutelr.camera.process.PreviewListener { void onPreview(int, int, byte[]); }
# Readable stack traces in the reports.
-keepattributes SourceFile,LineNumberTable
