package dev.mix4.euicc;

import android.app.Activity;
import android.content.Intent;
import android.os.Build;
import java.lang.reflect.Method;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class LuiHook implements IXposedHookLoadPackage {
    private static final String PACKAGE = "im.angry.openeuicc";
    private static final String MANAGE =
            "android.service.euicc.action.MANAGE_EMBEDDED_SUBSCRIPTIONS";
    private static final String LOG = "MIX4-5ber-UI: ";

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam process) {
        if (!PACKAGE.equals(process.packageName) || !PACKAGE.equals(process.processName)
                || !"odin".equals(Build.DEVICE)
                || !"V14.0.8.0.TKMCNXM".equals(Build.VERSION.INCREMENTAL)) {
            return;
        }
        try {
            ClassLoader loader = process.classLoader;
            Class<?> lui = Class.forName(PACKAGE + ".ui.LuiActivity", false, loader);
            Class<?> manager = Class.forName(PACKAGE + ".ui.PrivilegedMainActivity", false, loader);
            Method onStart = lui.getDeclaredMethod("onStart");
            XposedBridge.hookMethod(onStart, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    Activity activity = (Activity) param.thisObject;
                    Intent received = activity.getIntent();
                    if (activity.isFinishing() || received == null
                            || !MANAGE.equals(received.getAction())) return;

                    try {
                        // The protected activity has already passed Android's caller checks.
                        // Open the app's existing profile UI without forwarding setup extras.
                        activity.startActivity(new Intent(activity, manager));
                        activity.finish();
                        XposedBridge.log(LOG + "system manage request opened profile UI");
                    } catch (RuntimeException error) {
                        XposedBridge.log(LOG + "profile UI launch failed: "
                                + error.getClass().getSimpleName());
                    }
                }
            });
            XposedBridge.log(LOG + "installed OpenEUICC manage UI hook");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "incompatible LPA: " + error.getClass().getSimpleName());
        }
    }
}
