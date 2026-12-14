-keep class com.mynotch.companion.** { *; }

# Room & WorkManager (used transitively by Jetpack Glance AppWidget)
-keep class * extends androidx.room.RoomDatabase { *; }
-keep class androidx.room.** { *; }
-keep class androidx.work.impl.WorkDatabase { *; }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }
-keep class androidx.work.** { *; }
-keep class androidx.startup.** { *; }

# Jetpack Glance AppWidget & DataStore Protobuf
-keep class androidx.glance.** { *; }
-keep class * implements androidx.glance.appwidget.action.ActionCallback { *; }
-keep class * extends androidx.datastore.preferences.protobuf.GeneratedMessageLite { *; }

-dontwarn java.awt.**
-dontwarn javax.imageio.**
