package de.robv.android.xposed;

/** Compile-time stub of the Xposed/LSPosed API. Not shipped in the APK. */
public abstract class XC_MethodReplacement extends XC_MethodHook {
    public static final XC_MethodReplacement DO_NOTHING = new XC_MethodReplacement() {
        @Override
        protected Object replaceHookedMethod(MethodHookParam param) { return null; }
    };

    public XC_MethodReplacement() {}

    public static XC_MethodReplacement returnConstant(final Object result) {
        return new XC_MethodReplacement() {
            @Override
            protected Object replaceHookedMethod(MethodHookParam param) { return result; }
        };
    }

    public static XC_MethodReplacement returnConstant(final int result) {
        return returnConstant(Integer.valueOf(result));
    }

    protected abstract Object replaceHookedMethod(MethodHookParam param) throws Throwable;

    @Override
    protected final void beforeHookedMethod(MethodHookParam param) throws Throwable {
        param.setResult(replaceHookedMethod(param));
    }
}
