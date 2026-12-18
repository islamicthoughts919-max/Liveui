# Add project specific ProGuard rules here.
# Preserve source file & line numbers for clear crash diagnostics
-keepattributes SourceFile,LineNumberTable
-keepattributes Signature,InnerClasses,EnclosingMethod,RuntimeVisibleAnnotations,RuntimeVisibleParameterAnnotations

# Moshi reflection & generated adapters
-keepclassmembers class kotlin.Metadata { *; }
-keep class com.squareup.moshi.** { *; }
-dontwarn com.squareup.moshi.**

# OkHttp
-dontwarn okhttp3.**
-dontwarn okio.**
-keepnames class okhttp3.internal.publicsuffix.PublicSuffixDatabase

# Room entities & generated implementations
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Media3 / ExoPlayer
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**

# Preserve app data models & enums
-keep class com.example.data.network.** { *; }
-keep class com.example.data.classification.** { *; }
-keep class com.example.data.db.** { *; }
-keep class com.example.data.prefs.** { *; }
