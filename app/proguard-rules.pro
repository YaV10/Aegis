# Keep reflection, Binder IPC, and app_process privileged helper entry points
-keep class com.thor.silkoverlay.privileged.** { *; }
-keep class com.thor.silkoverlay.system.** { *; }
-keep class com.thor.silkoverlay.cocoon.CocoonShortcutParser { *; }
-keep class com.thor.silkoverlay.cocoon.CocoonShortcutEntry { *; }
-keep class com.thor.silkoverlay.service.** { *; }
-keep class com.thor.silkoverlay.receiver.** { *; }
-keep class com.thor.silkoverlay.music.** { *; }
-keep class com.thor.silkoverlay.BuildConfig { *; }

# Keep hidden Android framework reflection references quiet under R8
-dontwarn android.os.ServiceManager
-dontwarn dalvik.system.VMRuntime
-dontwarn android.hardware.input.IInputManager**
-dontwarn android.hardware.display.IDisplayManager**
-dontwarn android.view.IWindowManager**
-dontwarn android.app.IActivityManager**
-dontwarn android.app.IActivityTaskManager**
-dontwarn android.content.pm.ILauncherApps**
-dontwarn com.android.internal.statusbar.IStatusBarService**
