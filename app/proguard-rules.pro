# kotlinx.serialization: keep generated serializers
-keepattributes *Annotation*, InnerClasses
-keepclassmembers @kotlinx.serialization.Serializable class ** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
-keepclasseswithmembers class ** {
    kotlinx.serialization.KSerializer serializer(...);
}
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**


# The signature checker, for downloaded cores.
-keep class com.android.apksig.internal.** { *; }
-dontwarn sun.security.**

# Crash reports have to be readable.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
