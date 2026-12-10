package de.robv.android.xposed;
public abstract class XC_MethodHook {
    protected void beforeHookedMethod(MethodHookParam param) throws Throwable {}
    protected void afterHookedMethod(MethodHookParam param) throws Throwable {}
    public static class MethodHookParam {
        public Object thisObject;
        public Object[] args;
        public Object getResult() { throw new AssertionError(); }
        public void setResult(Object value) { throw new AssertionError(); }
        public void setThrowable(Throwable throwable) { throw new AssertionError(); }
        public boolean hasThrowable() { throw new AssertionError(); }
    }
    public final class Unhook {}
}
