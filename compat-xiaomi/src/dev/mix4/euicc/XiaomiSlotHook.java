package dev.mix4.euicc;

import android.content.Context;
import android.os.Build;
import android.telephony.TelephonyManager;
import android.telephony.UiccCardInfo;
import java.lang.reflect.Method;
import java.util.List;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class XiaomiSlotHook implements IXposedHookLoadPackage {
    private static final String PACKAGE = "com.miui.euicc";
    private static final String LOG = "MIX4-XiaomiLPA: ";
    private static final int TARGET_SLOT = 0;

    @Override
    public void handleLoadPackage(XC_LoadPackage.LoadPackageParam process) {
        if (!PACKAGE.equals(process.packageName) || !PACKAGE.equals(process.processName)
                || !"odin".equals(Build.DEVICE)
                || !"V14.0.8.0.TKMCNXM".equals(Build.VERSION.INCREMENTAL)) return;

        try {
            ClassLoader loader = process.classLoader;
            Class<?> app = Class.forName(PACKAGE + ".LpaApplication", false, loader);
            Class<?> sim = Class.forName(PACKAGE + ".profileassistant.util.SimCardUtil", false, loader);
            Class<?> service = Class.forName(PACKAGE + ".services.XmLPAService", false, loader);
            Method getApp = app.getDeclaredMethod("b");
            getApp.setAccessible(true);
            Method appSlot = app.getDeclaredMethod("c");
            Method utilSlot = sim.getDeclaredMethod("a");
            Method readEid = sim.getDeclaredMethod("e", Context.class, int.class);
            Method resolveSlot = service.getDeclaredMethod("v", int.class);
            if (appSlot.getReturnType() != int.class || utilSlot.getReturnType() != int.class
                    || resolveSlot.getReturnType() != int.class || readEid.getReturnType() != String.class) {
                XposedBridge.log(LOG + "incompatible LPA method types");
                return;
            }
            XC_MethodHook slotHook = new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable() && Integer.valueOf(1).equals(param.getResult())
                            && findTarget(getApp) != null) {
                        param.setResult(TARGET_SLOT);
                        XposedBridge.log(LOG + "default slot 1 -> physical slot 0");
                    }
                }
            };
            XposedBridge.hookMethod(appSlot, slotHook);
            XposedBridge.hookMethod(utilSlot, slotHook);
            XposedBridge.hookMethod(resolveSlot, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (!param.hasThrowable() && (Integer) param.args[0] < 0
                            && findTarget(getApp) != null) param.setResult(TARGET_SLOT);
                }
            });
            XposedBridge.hookMethod(readEid, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (param.hasThrowable() || isEid((String) param.getResult())) return;
                    UiccCardInfo card = findTarget((Context) param.args[0]);
                    if (card != null && isEid(card.getEid())) {
                        param.setResult(card.getEid());
                        XposedBridge.log(LOG + "used framework EID for slot 0");
                    }
                }
            });
            XposedBridge.log(LOG + "installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "incompatible LPA: " + error.getClass().getSimpleName());
        }
    }

    private static UiccCardInfo findTarget(Method getApp) {
        try {
            return findTarget((Context) getApp.invoke(null));
        } catch (ReflectiveOperationException | RuntimeException error) {
            return null;
        }
    }

    private static UiccCardInfo findTarget(Context context) {
        if (context == null) return null;
        try {
            TelephonyManager manager = context.getSystemService(TelephonyManager.class);
            if (manager == null) return null;
            List<UiccCardInfo> cards = manager.getUiccCardsInfo();
            if (cards == null) return null;
            UiccCardInfo match = null;
            for (UiccCardInfo card : cards) {
                if (!card.isEuicc()) continue;
                if (match != null || !card.isRemovable()
                        || card.getPhysicalSlotIndex() != TARGET_SLOT
                        || card.getCardId() < 0 || !isEid(card.getEid())) return null;
                match = card;
            }
            return match;
        } catch (RuntimeException | LinkageError error) {
            return null;
        }
    }

    private static boolean isEid(String value) {
        return value != null && value.matches("[0-9]{32}");
    }
}
