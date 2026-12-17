# Xposed/LSPosed 入口与 hook 类不能被裁剪/改名
-keep class io.github.collins.balbar.HookEntry { *; }
-keep class io.github.collins.balbar.Bar { *; }
-keep class io.github.collins.balbar.BalbarA11y { *; }
-keep class io.github.collins.balbar.KeepAlive { *; }
-keep class io.github.collins.balbar.BalbarWidget { *; }
-keep class io.github.collins.balbar.Notify { *; }
-keep class io.github.collins.balbar.SmsReceiver { *; }
-keep class io.github.collins.balbar.Common { *; }
-keep class io.github.collins.balbar.CarrierAuto { *; }
-keep class io.github.collins.balbar.CmccWeb { *; }
-keep class io.github.collins.balbar.CmccCookieFinder { *; }
-keep class io.github.collins.balbar.CbnApi { *; }
-keep class io.github.collins.balbar.UnicomApi { *; }
-keep class io.github.collins.balbar.AutoCookie { *; }
-keep class io.github.collins.balbar.Rot { *; }
-keep class io.github.collins.balbar.PlanLoader { *; }
-keep class io.github.collins.balbar.StatsStore { *; }
-keep class io.github.collins.balbar.Updater { *; }
-keep class io.github.collins.balbar.Ui { *; }
-keep class io.github.collins.balbar.*Activity { *; }

# Xposed API 反射
-dontwarn de.robv.android.xposed.**
-keep class de.robv.android.xposed.** { *; }
-dontwarn java.lang.invoke.**
