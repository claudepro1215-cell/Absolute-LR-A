# Started by name in another process, by Shizuku.
-keep class dev.absolutelr.system.link.LinkService { public <init>(...); }
-keep class dev.absolutelr.system.link.ILink** { *; }
# Readable stack traces.
-keepattributes SourceFile,LineNumberTable
# The report of the app names where a fault was: the names of its own classes have to be readable there.
-keepnames class dev.absolutelr.system.** { *; }
