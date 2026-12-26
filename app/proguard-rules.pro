# BookNest backup and format models are serialized with Gson.
-keep class com.booknest.formats.** { *; }
-keep class com.booknest.app.domain.model.** { *; }
-keep class com.booknest.app.data.local.** { *; }
-keep class * extends androidx.room.RoomDatabase
