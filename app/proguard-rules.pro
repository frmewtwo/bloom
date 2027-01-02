# Discord AIDL Binder interfaces & Social SDK OAuth2 JNI classes
-keep class com.discord.socialsdk.** { *; }
-keep class com.discord.org.webrtc.** { *; }
-keep class com.frmewtwo.bloom.discord.DiscordBridge { *; }

# Keep Android system services for binder rebind & Quick Settings tile
-keep public class com.frmewtwo.bloom.engine.BloomNotificationListener { *; }
-keep public class com.frmewtwo.bloom.engine.BloomTileService { *; }

# Kotlinx Serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** {
    *** Companion;
}
-keepclasseswithmembers class kotlinx.serialization.json.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class com.frmewtwo.bloom.**$$serializer { *; }
-keepclassmembers class com.frmewtwo.bloom.** {
    *** Companion;
}
-keepclasseswithmembers class com.frmewtwo.bloom.** {
    kotlinx.serialization.KSerializer serializer(...);
}

# Room
-keep class * extends androidx.room.RoomDatabase
-keep class * extends androidx.room.migration.Migration
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**
