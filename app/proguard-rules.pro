# ML Kit and Play Services ship their own consumer rules.
# Keep line numbers so crash traces map cleanly with mapping.txt.
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# WorkManager instantiates workers by class name.
-keep class com.outbox.factcheck.work.** extends androidx.work.ListenableWorker { <init>(...); }
