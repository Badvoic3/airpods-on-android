# Reflection targets in the Bluetooth stack are framework classes; nothing of ours is reflected on.
-dontwarn org.lsposed.hiddenapibypass.**
# Glance instantiates widget action callbacks by class name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
# WorkManager (used by Glance) creates its Room database by reflection; keep the generated impl's constructor.
-keep class * extends androidx.room.RoomDatabase { <init>(...); }
-keep class androidx.work.impl.WorkDatabase_Impl { *; }

# R8 full mode: library rules like "-keep class * extends InputMerger" keep the class but not its constructor.
-keep class * extends androidx.work.InputMerger { <init>(); }
-keep class * extends androidx.work.ListenableWorker { <init>(android.content.Context, androidx.work.WorkerParameters); }
