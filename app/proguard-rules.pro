# Compose and AndroidX ship their own consumer rules. Keep stack traces readable in the log viewer.
-keepattributes SourceFile,LineNumberTable
# Started by app_process over ADB (fast input), never referenced from the app itself.
-keep class com.mohdev.deviceagent.core.Injector { *; }
-dontwarn org.bouncycastle.**
