# Keep Room entities, DAOs, and generated database classes
-keep class * extends androidx.room.RoomDatabase
-keep @androidx.room.Entity class *
-dontwarn androidx.room.paging.**

# Keep custom Providers & Services declared in AndroidManifest.xml
-keep class com.example.saf.RoverDocumentsProvider { *; }
-keep class com.example.sync.RoverSyncService { *; }
-keep class com.example.media.RoverPlaybackService { *; }

# Keep Media3 session reflection / player hooks cleanly
-keep class androidx.media3.** { *; }
-dontwarn androidx.media3.**
