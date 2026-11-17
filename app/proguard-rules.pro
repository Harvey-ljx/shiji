# Compose / Kotlin metadata
-dontwarn org.jetbrains.annotations.**
-keep class kotlin.Metadata { *; }
-keepclassmembers class **$WhenMappings { <fields>; }

# Keep parsed model classes (reflection-free but keeps debugging sane)
-keep class com.harvey.shiji.data.** { *; }
-keep class com.harvey.shiji.capture.** { *; }

# Shizuku
-keep class rikka.shizuku.** { *; }
-keep class moe.shizuku.** { *; }
-keep class com.harvey.shiji.capture.ShizukuShellService { *; }
