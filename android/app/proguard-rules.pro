-keep class com.cairn.app.data.local.entity.** { *; }
-keepattributes *Annotation*
-keep class net.zetetic.database.** { *; }

# kotlinx.serialization DTOs for the backup API (serializers are looked up reflectively)
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.**
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep class com.cairn.app.data.backup.** { *; }

# Retrofit service interface
-keep,allowobfuscation interface com.cairn.app.data.backup.BackupApi
