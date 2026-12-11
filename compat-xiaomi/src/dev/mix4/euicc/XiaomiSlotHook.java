package dev.mix4.euicc;

import android.content.Context;
import android.os.Build;
import android.telephony.IccOpenLogicalChannelResponse;
import android.telephony.TelephonyManager;
import android.telephony.UiccCardInfo;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import de.robv.android.xposed.IXposedHookLoadPackage;
import de.robv.android.xposed.XC_MethodHook;
import de.robv.android.xposed.XposedBridge;
import de.robv.android.xposed.callbacks.XC_LoadPackage;

public final class XiaomiSlotHook implements IXposedHookLoadPackage {
    private static final String PACKAGE = "com.miui.euicc";
    private static final String LOG = "MIX4-XiaomiLPA: ";
    private static final int TARGET_SLOT = 0;
    private static final byte[] STANDARD_AID = aidBytes("A0000005591010FFFFFFFF8900000100");
    private static final String FIVEBER_AID_HEX = "A0000005591010FFFFFFFF8900050500";
    private static final byte[] FIVEBER_AID = aidBytes(FIVEBER_AID_HEX);
    private static final String XIAOMI_CHANNEL_CLASS = "z3.b";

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
            installChannelHook(loader, getApp);
            installProfileRoute(loader, getApp);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "incompatible LPA: " + error.getClass().getSimpleName());
        }
    }

    private static void installProfileRoute(ClassLoader loader, Method getApp) {
        try {
            Class<?> profiles = Class.forName("p3.i", false, loader);
            Class<?> changeProfileState = Class.forName("p3.s", false, loader);
            Class<?> job = Class.forName("p3.r", false, loader);
            Class<?> jobBase = Class.forName("m3.c", false, loader);
            Class<?> eidSource = Class.forName("v3.c", false, loader);
            Method execute = job.getDeclaredMethod("b");
            Method executeThroughFramework = job.getDeclaredMethod("h");
            Method readSlotEid = eidSource.getDeclaredMethod("a", Context.class, int.class);
            Field requestSlot = jobBase.getDeclaredField("b");
            if (profiles.getSuperclass() != job || changeProfileState.getSuperclass() != job
                    || job.getSuperclass() != jobBase
                    || execute.getReturnType() != Object.class
                    || executeThroughFramework.getReturnType() != Object.class
                    || readSlotEid.getReturnType() != String.class || requestSlot.getType() != int.class) {
                XposedBridge.log(LOG + "framework profile hook: incompatible job signatures");
                return;
            }
            executeThroughFramework.setAccessible(true);
            requestSlot.setAccessible(true);

            ThreadLocal<String> profileEid = new ThreadLocal<>();
            XposedBridge.hookMethod(readSlotEid, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String eid = profileEid.get();
                    if (eid != null && Integer.valueOf(1).equals(param.args[1])) {
                        // This SDK helper hardcodes slot 1 when preparing a framework request.
                        param.setResult(eid);
                    }
                }
            });
            XposedBridge.hookMethod(execute, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    Object request = param.thisObject;
                    boolean switching = request.getClass() == changeProfileState;
                    if ((!switching && request.getClass() != profiles)
                            || requestSlot.getInt(request) != TARGET_SLOT) return;
                    String operation = switching ? "framework profile switch" : "framework profile query";

                    UiccCardInfo card = findTarget(getApp);
                    if (card == null) {
                        XposedBridge.log(LOG + operation + " skipped: no verified removable eUICC");
                        return;
                    }
                    profileEid.set(card.getEid());
                    try {
                        XposedBridge.log(LOG + operation + " on physical slot 0");
                        Object result = executeThroughFramework.invoke(request);
                        param.setResult(result);
                        if (switching) {
                            XposedBridge.log(LOG + operation + " completed");
                        } else {
                            XposedBridge.log(LOG + operation + (result == null
                                    ? " returned no result" : " returned a result"));
                        }
                    } catch (InvocationTargetException error) {
                        Throwable failure = error.getTargetException();
                        XposedBridge.log(LOG + operation + " threw " + failure.getClass().getSimpleName());
                        if (switching) param.setThrowable(failure);
                    } finally {
                        profileEid.remove();
                    }
                }
            });
            XposedBridge.log(LOG + "framework profile hook installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "framework profile hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static void installChannelHook(ClassLoader loader, Method getApp) {
        try {
            Class<?> channel = Class.forName(XIAOMI_CHANNEL_CLASS, false, loader);
            Class<?> baseChannel = channel.getSuperclass();
            Method open = channel.getDeclaredMethod("e");
            Field aid = baseChannel.getDeclaredField("a");
            Field slot = channel.getDeclaredField("h");
            Field response = channel.getDeclaredField("g");
            Field telephony = channel.getDeclaredField("f");
            if (!"j3.a".equals(baseChannel.getName()) || open.getReturnType() != void.class
                    || aid.getType() != byte[].class || slot.getType() != int.class
                    || response.getType() != IccOpenLogicalChannelResponse.class
                    || telephony.getType() != TelephonyManager.class) {
                XposedBridge.log(LOG + "direct 5ber ISD-R hook: incompatible channel fields");
                return;
            }
            aid.setAccessible(true);
            slot.setAccessible(true);
            response.setAccessible(true);
            telephony.setAccessible(true);

            // The Xiaomi SDK calls e() under the same monitor that protects its channel state.
            ThreadLocal<OpenAttempt> currentAttempt = new ThreadLocal<>();
            Set<Method> interceptedMethods = new HashSet<>();
            XposedBridge.hookMethod(open, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    Object channel = param.thisObject;
                    int slotId = slot.getInt(channel);
                    byte[] originalAid = (byte[]) aid.get(channel);
                    if (slotId != TARGET_SLOT || !Arrays.equals(originalAid, STANDARD_AID)) {
                        XposedBridge.log(LOG + "direct 5ber ISD-R skipped: slot=" + slotId
                                + " standardAid=" + Arrays.equals(originalAid, STANDARD_AID));
                        return;
                    }
                    if (findTarget(getApp) == null) {
                        XposedBridge.log(LOG + "direct 5ber ISD-R skipped: no verified removable eUICC");
                        return;
                    }

                    installSelectMode(telephony.get(channel), currentAttempt, interceptedMethods);
                    OpenAttempt attempt = new OpenAttempt(originalAid, response.get(channel));
                    aid.set(channel, FIVEBER_AID.clone());
                    currentAttempt.set(attempt);
                    XposedBridge.log(LOG + "opening 5ber ISD-R on physical slot 0");
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    OpenAttempt attempt = currentAttempt.get();
                    if (attempt == null) return;
                    currentAttempt.remove();
                    aid.set(param.thisObject, attempt.originalAid);
                    Object result = response.get(param.thisObject);
                    if (!(result instanceof IccOpenLogicalChannelResponse) || result == attempt.previousResponse) {
                        XposedBridge.log(LOG + "5ber ISD-R open did not return a channel response");
                        return;
                    }
                    IccOpenLogicalChannelResponse openResponse = (IccOpenLogicalChannelResponse) result;
                    XposedBridge.log(LOG + "5ber ISD-R channel=" + openResponse.getChannel()
                            + " status=" + openResponse.getStatus());
                }
            });
            XposedBridge.log(LOG + "download select diagnostic installed");
            XposedBridge.log(LOG + "direct 5ber ISD-R hook installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "direct 5ber ISD-R hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static void installSelectMode(Object service, ThreadLocal<OpenAttempt> attempt,
                                          Set<Method> interceptedMethods) {
        if (service == null) {
            XposedBridge.log(LOG + "download select: TelephonyManager missing");
            return;
        }
        try {
            Method open = service.getClass().getMethod("iccOpenLogicalChannelBySlot",
                    int.class, String.class, int.class);
            if (open.getReturnType() != IccOpenLogicalChannelResponse.class) return;
            synchronized (interceptedMethods) {
                if (interceptedMethods.contains(open)) return;
                XposedBridge.hookMethod(open, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        if (attempt.get() == null || !Integer.valueOf(TARGET_SLOT).equals(param.args[0])) {
                            return;
                        }
                        if (!FIVEBER_AID_HEX.equalsIgnoreCase((String) param.args[1])) {
                            XposedBridge.log(LOG + "download select: unexpected AID");
                            return;
                        }
                        XposedBridge.log(LOG + "download select: original P2=" + param.args[2]);
                        if (Integer.valueOf(4).equals(param.args[2])) {
                            param.args[2] = 0;
                            XposedBridge.log(LOG + "download select: sent P2=0");
                        }
                    }
                });
                interceptedMethods.add(open);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "download select unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static final class OpenAttempt {
        final byte[] originalAid;
        final Object previousResponse;

        OpenAttempt(byte[] originalAid, Object previousResponse) {
            this.originalAid = originalAid;
            this.previousResponse = previousResponse;
        }
    }

    private static byte[] aidBytes(String hex) {
        byte[] bytes = new byte[hex.length() / 2];
        for (int index = 0; index < bytes.length; index++) {
            bytes[index] = (byte) Integer.parseInt(hex.substring(index * 2, index * 2 + 2), 16);
        }
        return bytes;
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
