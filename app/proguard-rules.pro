# 知止 R8 规则

# Shizuku：通过 AIDL + 反射访问系统服务，整体保留，避免被裁掉后运行时报错
-keep class moe.shizuku.** { *; }
-keep class rikka.** { *; }
-dontwarn moe.shizuku.**
-dontwarn rikka.**

# Manifest 入口组件（双保险）
-keep class cn.memoryzy.zhizhi.ZhizhiApp { *; }
-keep class cn.memoryzy.zhizhi.MainActivity { *; }
-keep class cn.memoryzy.zhizhi.ShortcutLaunchActivity { *; }
-keep class cn.memoryzy.zhizhi.service.** { *; }

# 保留行号，崩溃栈可读
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile