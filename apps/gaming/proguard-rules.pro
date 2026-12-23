# Started by name in another process, by Shizuku.
-keep class dev.absolutelr.gaming.link.LinkService { public <init>(...); }
-keep class dev.absolutelr.gaming.link.ILink** { *; }
# Readable stack traces.
-keepattributes SourceFile,LineNumberTable
