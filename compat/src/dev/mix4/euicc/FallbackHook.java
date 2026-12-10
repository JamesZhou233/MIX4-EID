package dev.mix4.euicc;

import android.os.Build;
import android.os.Handler;
import android.telephony.IccOpenLogicalChannelResponse;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class FallbackHook implements IXposedHookLoadPackage {
    private static final String PREFIX = "com.android.internal.telephony.uicc.euicc.";
    private static final String STANDARD = "A0000005591010FFFFFFFF8900000100";
    private static final String FIVEBER = "A0000005591010FFFFFFFF8900050500";
    private static final String LOG = "MIX4-5ber: ";
    private final Map<Object, Boolean> eligibleSenders =
            Collections.synchronizedMap(new WeakHashMap<>());
    private final Map<Object, Boolean> retriedCallbacks =
            Collections.synchronizedMap(new WeakHashMap<>());

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam process) {
        if (!"com.android.phone".equals(process.packageName)
                || !"com.android.phone".equals(process.processName)
                || !"odin".equals(Build.DEVICE)
                || !"V14.0.8.0.TKMCNXM".equals(Build.VERSION.INCREMENTAL)) {
            return;
        }
        try {
            install(process.classLoader);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "incompatible framework: " + error.getClass().getSimpleName());
        }
    }

    private void install(ClassLoader loader) throws ReflectiveOperationException {
        Class<?> port = Class.forName(PREFIX + "EuiccPort", false, loader);
        Class<?> uiccPort = port.getSuperclass();
        Class<?> sender = Class.forName(PREFIX + "apdu.ApduSender", false, loader);
        Class<?> callback = Class.forName(PREFIX + "apdu.ApduSender$1", false, loader);
        Class<?> invocation = Class.forName(PREFIX + "async.AsyncMessageInvocation", false, loader);
        Class<?> resultCallback = Class.forName(PREFIX + "async.AsyncResultCallback", false, loader);
        Field portSender = field(port, "mApduSender");
        Field phoneId = field(uiccPort, "mPhoneId");
        Field callbackSender = field(callback, "this$0");
        Field callbackHandler = field(callback, "val$handler");
        Field aid = field(sender, "mAid");
        Field openChannel = field(sender, "mOpenChannel");
        Method invoke = invocation.getDeclaredMethod("invoke", Object.class, resultCallback, Handler.class);
        invoke.setAccessible(true);
        Method onResult = callback.getDeclaredMethod("onResult", IccOpenLogicalChannelResponse.class);

        XposedBridge.hookMethod(onResult, new XC_MethodHook() {
            @Override
            protected void beforeHookedMethod(MethodHookParam param) {
                IccOpenLogicalChannelResponse response =
                        (IccOpenLogicalChannelResponse) param.args[0];
                if (response == null
                        || response.getStatus() != IccOpenLogicalChannelResponse.STATUS_NO_SUCH_ELEMENT) {
                    return;
                }
                try {
                    Object instance = param.thisObject;
                    Object owner = callbackSender.get(instance);
                    if (!eligibleSenders.containsKey(owner) || !STANDARD.equals(aid.get(owner))) {
                        return;
                    }
                    synchronized (retriedCallbacks) {
                        if (retriedCallbacks.put(instance, Boolean.TRUE) != null) {
                            return;
                        }
                    }
                    Object operation = openChannel.get(owner);
                    Object handler = callbackHandler.get(instance);
                    invoke.invoke(operation, FIVEBER, instance, handler);
                    // Keep the original lock and lifecycle until the retried callback finishes.
                    param.setResult(null);
                    XposedBridge.log(LOG + "phone 0: retry scheduled after NO_SUCH_ELEMENT");
                } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                    XposedBridge.log(LOG + "retry unavailable: " + error.getClass().getSimpleName());
                }
            }
        });

        for (Constructor<?> constructor : port.getDeclaredConstructors()) {
            XposedBridge.hookMethod(constructor, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try {
                        if (phoneId.getInt(param.thisObject) != 0) return;
                        Object instance = portSender.get(param.thisObject);
                        if (instance != null && STANDARD.equals(aid.get(instance))) {
                            eligibleSenders.put(instance, Boolean.TRUE);
                        }
                    } catch (IllegalAccessException | RuntimeException error) {
                        XposedBridge.log(LOG + "port not eligible: " + error.getClass().getSimpleName());
                    }
                }
            });
        }
        XposedBridge.log(LOG + "installed for odin MIUI 14.0.8, phone 0 only");
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }
}
