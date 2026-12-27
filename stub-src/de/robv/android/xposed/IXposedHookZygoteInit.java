package de.robv.android.xposed;

/** Compile-time stub mirroring the real Xposed/LSPosed API (rovo89/XposedBridgeApi-82+). Not shipped in the APK. */
public interface IXposedHookZygoteInit {
    class StartupParam {
        public String modulePath;
        public boolean startsSystemServer;
    }
    void initZygote(StartupParam startupParam) throws Throwable;
}
