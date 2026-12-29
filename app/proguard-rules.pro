# Keep Xposed entry points and self-hook status methods
-keep class io.github.lockfreemq.hook.** { *; }
-keep class io.github.lockfreemq.core.ModuleStatus { *; }
-keep class io.github.lockfreemq.core.DeliQueueProbe { *; }

-dontwarn de.robv.android.xposed.**
