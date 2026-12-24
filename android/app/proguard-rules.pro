# WorkManager creates these classes by reflection. Its own rules keep the classes but not their
# constructors, which R8 then removes, and the release app crashes at launch.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
-keep class * extends androidx.work.InputMerger { <init>(); }
