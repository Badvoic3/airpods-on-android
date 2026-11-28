# Reflection targets in the Bluetooth stack are framework classes; nothing of ours is reflected on.
-dontwarn org.lsposed.hiddenapibypass.**
# Glance instantiates widget action callbacks by class name.
-keep class * implements androidx.glance.appwidget.action.ActionCallback { <init>(); }
