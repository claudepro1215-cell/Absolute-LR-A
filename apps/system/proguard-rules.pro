# Started by name in another process, by Shizuku.
-keep class dev.absolutelr.system.link.LinkService { public <init>(...); }
-keep class dev.absolutelr.system.link.ILink** { *; }
# Readable stack traces.
-keepattributes SourceFile,LineNumberTable
