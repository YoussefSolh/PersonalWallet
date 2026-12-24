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

# --- Tink, under the encrypted preferences that hold the database key
-keepclassmembers class * extends com.google.crypto.tink.shaded.protobuf.GeneratedMessageLite {
    <fields>;
}

# --- Classes the libraries mention but Android does not have or the app does not use
-dontwarn com.google.errorprone.annotations.**
-dontwarn javax.annotation.**

# --- Debug logs are left out of release builds
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
}
