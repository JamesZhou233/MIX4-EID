package dev.mix4.euicc;

import android.content.Context;
import android.content.pm.PackageManager;
import android.content.pm.ServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.provider.Settings;
import android.telephony.IccOpenLogicalChannelResponse;
import android.telephony.TelephonyManager;
import android.telephony.UiccCardInfo;
import android.telephony.euicc.EuiccManager;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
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
    private static final String SETTINGS_LOG = "MIX4-5ber Settings: ";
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
        installSettingsEntry(process.classLoader);
        installXiaomiSelectMode(process.classLoader);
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

    private static void installXiaomiSelectMode(ClassLoader loader) {
        try {
            Class<?> manager = Class.forName("com.android.phone.PhoneInterfaceManager", false, loader);
            Class<?> phone = Class.forName("com.android.internal.telephony.Phone", false, loader);
            Class<?> request = Class.forName("com.android.internal.telephony.IccLogicalChannelRequest", false, loader);
            Method open = manager.getDeclaredMethod("iccOpenLogicalChannelWithPermission", phone, request);
            Field aid = field(request, "aid");
            Field caller = field(request, "callingPackage");
            Field slot = field(request, "slotIndex");
            Field p2 = field(request, "p2");
            if (open.getReturnType() != IccOpenLogicalChannelResponse.class
                    || aid.getType() != String.class || caller.getType() != String.class
                    || slot.getType() != int.class || p2.getType() != int.class) {
                XposedBridge.log(LOG + "Xiaomi select mode hook: incompatible signatures");
                return;
            }

            // This platform entry runs after the caller and slot have been validated by TeleService.
            XposedBridge.hookMethod(open, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    Object channelRequest = param.args[1];
                    if (!isXiaomiFiveberRequest(channelRequest) || p2.getInt(channelRequest) != 4) return;
                    p2.setInt(channelRequest, 0);
                    XposedBridge.log(LOG + "Xiaomi 5ber slot 0 select P2=0");
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    Object channelRequest = param.args[1];
                    if (!isXiaomiFiveberRequest(channelRequest) || p2.getInt(channelRequest) != 0) return;
                    if (param.hasThrowable() || !(param.getResult() instanceof IccOpenLogicalChannelResponse)) {
                        XposedBridge.log(LOG + "Xiaomi 5ber select returned no response");
                        return;
                    }
                    IccOpenLogicalChannelResponse response = (IccOpenLogicalChannelResponse) param.getResult();
                    XposedBridge.log(LOG + "Xiaomi 5ber select channel=" + response.getChannel()
                            + " status=" + response.getStatus());
                }

                private boolean isXiaomiFiveberRequest(Object candidate) throws IllegalAccessException {
                    return candidate != null && slot.getInt(candidate) == 0
                            && "com.miui.euicc".equals(caller.get(candidate))
                            && FIVEBER.equals(aid.get(candidate));
                }
            });
            XposedBridge.log(LOG + "Xiaomi select mode hook installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "Xiaomi select mode hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static void installSettingsEntry(ClassLoader loader) {
        try {
            Class<?> fragment = Class.forName("com.android.phone.settings.MobileNetworkSettings"
                    + "$MobileNetworkSettingsFragment", false, loader);
            Class<?> preference = Class.forName("androidx.preference.Preference", false, loader);
            Class<?> group = Class.forName("androidx.preference.PreferenceGroup", false, loader);
            Class<?> connector = Class.forName("com.android.internal.telephony.euicc.EuiccConnector", false, loader);
            Method bestLpa = connector.getDeclaredMethod("findBestComponent", PackageManager.class);
            bestLpa.setAccessible(true);
            Method update = fragment.getDeclaredMethod("updateEsimSettingView");
            Method getContext = fragment.getMethod("getContext");
            Method find = group.getMethod("findPreference", CharSequence.class);
            Method add = group.getMethod("addPreference", preference);
            Method remove = group.getMethod("removePreference", preference);
            Field screen = field(fragment, "mPreferenceScreen");
            Field category = field(fragment, "mPrefEsimSetting");
            Field manage = field(fragment, "mPrefEsimManager");
            Field hardwareSwitch = field(fragment, "mButtonEnableEsim");
            XposedBridge.hookMethod(update, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable()) return;
                    try {
                        Object instance = param.thisObject;
                        Object parent = screen.get(instance);
                        Object section = category.get(instance);
                        Object entry = manage.get(instance);
                        Object toggle = hardwareSwitch.get(instance);
                        if (parent == null || section == null || entry == null
                                || find.invoke(parent, "esim_setting") != null) return;
                        Context context = (Context) getContext.invoke(instance);
                        if (!canManageRemovableCard(context, bestLpa)) return;

                        // Restore the stock navigation preference after MIUI removes its category.
                        if (toggle != null) remove.invoke(section, toggle);
                        if (find.invoke(section, "preference_esim_manager") == null) add.invoke(section, entry);
                        if (Boolean.TRUE.equals(add.invoke(parent, section))) {
                            XposedBridge.log(SETTINGS_LOG + "restored native Manage eSIM entry");
                        }
                    } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                        XposedBridge.log(SETTINGS_LOG + "entry unavailable: " + error.getClass().getSimpleName());
                    }
                }
            });
            XposedBridge.log(SETTINGS_LOG + "installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(SETTINGS_LOG + "hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static boolean canManageRemovableCard(Context context, Method bestLpa)
            throws ReflectiveOperationException {
        if (context == null) return false;
        EuiccManager euicc = context.getSystemService(EuiccManager.class);
        TelephonyManager telephony = context.getSystemService(TelephonyManager.class);
        if (euicc == null || telephony == null || !euicc.isEnabled()
                || Settings.Secure.getInt(context.getContentResolver(), "is_enable_esim_for_user", 0) != 1) {
            return false;
        }

        List<UiccCardInfo> cards = telephony.getUiccCardsInfo();
        if (cards == null) return false;
        UiccCardInfo target = null;
        for (UiccCardInfo card : cards) {
            if (!card.isEuicc()) continue;
            if (target != null || !card.isRemovable() || card.getPhysicalSlotIndex() != 0
                    || card.getCardId() < 0 || card.getEid() == null || !card.getEid().matches("[0-9]{32}")) {
                return false;
            }
            target = card;
        }
        if (target == null) return false;
        ServiceInfo lpa = (ServiceInfo) bestLpa.invoke(null, context.getPackageManager());
        return lpa != null && "com.miui.euicc".equals(lpa.packageName);
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field result = type.getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }
}
