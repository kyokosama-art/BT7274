package de.robv.android.xposed.callbacks;

/** Compile-time stub of the Xposed/LSPosed API. Not shipped in the APK. */
public class XC_LoadPackage {
    public static class LoadPackageParam {
        public String packageName;
        public String processName;
        public ClassLoader classLoader;
        public Object appInfo;
        public boolean isFirstApplication;
        public Object toXposedBridge$live() { return null; }
    }
}
