package de.robv.android.xposed;

import java.io.File;

/** Compile-time stub of the Xposed/LSPosed API. Not shipped in the APK. */
public final class XSharedPreferences {
    public XSharedPreferences(String prefFileName) {}
    public XSharedPreferences(String packageName, String prefFileName) {}
    public XSharedPreferences(File prefFile) {}

    @Deprecated
    public boolean makeWorldReadable() { return false; }

    public boolean getBoolean(String key, boolean defValue) { return defValue; }
    public int getInt(String key, int defValue) { return defValue; }
    public long getLong(String key, long defValue) { return defValue; }
    public String getString(String key, String defValue) { return defValue; }
    public boolean hasFileChanged() { return false; }
    public void reload() {}
}
