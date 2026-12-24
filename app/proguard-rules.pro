# Rules for the shrinker (R8) in release builds.
#
# Hilt, Room, Compose, Lifecycle, Navigation, WorkManager, Play services, coroutines and
# kotlinx.serialization bring rules of their own, so nothing is repeated for them here.
# Only what those do not cover is listed. CI starts the minified app on an emulator
# (scripts/smoke_release.py), because a missing rule only shows when the app runs.

# Readable stack traces: line numbers stay, and mapping.txt translates the names
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# --- SQLCipher: its native code looks classes and members up by name
-keep class net.zetetic.database.** { *; }
-dontwarn net.zetetic.database.**

# --- Google Drive client: fills its model classes by reflection, through @Key fields and
# --- their generic types. Kept whole, because CI has no Google account to test it with.
-keepattributes Signature,RuntimeVisibleAnnotations,AnnotationDefault
-keep class com.google.api.** { *; }
-dontwarn com.google.api.**

# --- Tink, under the encrypted preferences that hold the database key
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}

# --- Classes the libraries mention but Android does not have or the app does not use
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**
-dontwarn javax.naming.**
-dontwarn org.apache.http.**
-dontwarn org.ietf.jgss.**
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
-dontwarn edu.umd.cs.findbugs.annotations.**

# --- Debug logs name accounts and files, so they are removed from release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
