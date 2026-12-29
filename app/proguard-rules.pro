# Modern libxposed API 102 keep rules
-dontwarn io.github.libxposed.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
-keep class io.github.lockfreemq.hook.** { *; }
-keep class io.github.lockfreemq.core.DeliQueueProbe { *; }
