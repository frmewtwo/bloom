# Discord Social SDK
-keep class com.discord.** { *; }
-keep class org.webrtc.** { *; }

# Bloom JNI bridge
-keep class com.frmewtwo.bloom.discord.DiscordBridge { *; }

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
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**
