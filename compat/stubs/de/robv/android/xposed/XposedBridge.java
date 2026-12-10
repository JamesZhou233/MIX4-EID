package de.robv.android.xposed;
import java.lang.reflect.Member;
public final class XposedBridge {
    public static XC_MethodHook.Unhook hookMethod(Member member, XC_MethodHook callback) {
        throw new AssertionError();
    }
    public static void log(String message) { throw new AssertionError(); }
}
