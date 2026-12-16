# kotlinx.serialization: keep generated serializers and companion lookups for @Serializable models
# (incl. sealed/polymorphic hierarchies and the persisted JSON state).
-keepattributes *Annotation*, InnerClasses, Signature, EnclosingMethod
-dontnote kotlinx.serialization.**
-keepclassmembers class app.seatcue.** {
    *** Companion;
}
-keepclasseswithmembers class app.seatcue.** {
    kotlinx.serialization.KSerializer serializer(...);
}
-keep,includedescriptorclasses class app.seatcue.**$$serializer { *; }
-keepclassmembers class app.seatcue.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class **
-keepclassmembers class <1> {
    static <1>$Companion Companion;
}
-if @kotlinx.serialization.Serializable class ** {
    static **$* *;
}
-keepclassmembers class <2>$<3> {
    kotlinx.serialization.KSerializer serializer(...);
}
-if @kotlinx.serialization.Serializable class ** {
    public static ** INSTANCE;
}
-keepclassmembers class <1> {
    public static <1> INSTANCE;
    kotlinx.serialization.KSerializer serializer(...);
}

# Persisted JSON state must keep its field names (they are the stored format).
-keepclassmembers @kotlinx.serialization.Serializable class app.seatcue.** {
    <fields>;
}

# Room: entities/DAOs/database are generated and instantiated reflectively by the runtime.
-keep class * extends androidx.room.RoomDatabase { *; }
-keep @androidx.room.Entity class * { *; }
-keep @androidx.room.Dao interface * { *; }
-dontwarn androidx.room.paging.**

# OkHttp / Okio optional platforms.
-dontwarn okhttp3.internal.platform.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**

# Manifest components are kept by AAPT2 rules; AGSL shaders are plain strings (no reflection).
# Compose, Coil, Haze and MaterialKolor ship consumer rules; nothing further is reflective.
