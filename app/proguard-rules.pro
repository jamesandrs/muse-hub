# Muse Hub R8 / ProGuard keep rules
-dontwarn kotlin.Metadata

# kotlinx.serialization
-keepattributes *Annotation*, InnerClasses
-dontnote kotlinx.serialization.AnnotationsKt
-keepclassmembers class kotlinx.serialization.json.** { *** Companion; }
-keep,includedescriptorclasses class com.bidunnn.musehub.**$$serializer { *; }
-keepclassmembers class com.bidunnn.musehub.** { *** Companion; }

# WireGuard GoBackend JNI (libwg-go.so)
-keep class com.wireguard.android.backend.** { *; }

# Room generated implementations
-keep class * extends androidx.room.RoomDatabase
-dontwarn androidx.room.paging.**

# AndroidX WebKit WebMessageListener callbacks
-keep class androidx.webkit.** { *; }

# Bouncy Castle (pure-Java Argon2id for desktop .mwb import)
-dontwarn org.bouncycastle.**
