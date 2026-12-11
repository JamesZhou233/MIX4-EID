package dev.mix4.euicc;

import android.content.Context;
import android.os.Build;
import android.os.SystemClock;
import android.telephony.euicc.DownloadableSubscription;
import android.telephony.IccOpenLogicalChannelResponse;
import android.telephony.TelephonyManager;
import android.telephony.UiccCardInfo;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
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
            installNicknameUiRoute(loader, getApp, sim);
            installNicknameSlotRoute(loader, getApp);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "incompatible LPA: " + error.getClass().getSimpleName());
        }
    }

    private static void installNicknameSlotRoute(ClassLoader loader, Method getApp) {
        try {
            Class<?> repository = Class.forName("l3.l", false, loader);
            Class<?> callback = Class.forName(PACKAGE + ".core.e$a", false, loader);
            Method rename = repository.getDeclaredMethod("g", String.class, byte[].class, callback, int.class);
            if (rename.getReturnType() != void.class) return;

            XposedBridge.hookMethod(rename, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    int slot = (Integer) param.args[3];
                    if (slot == 1 && findTarget(getApp) != null) {
                        // The legacy details screen passes slot 1 as a literal to the profile API.
                        param.args[3] = TARGET_SLOT;
                        XposedBridge.log(LOG + "nickname request corrected slot 1 -> 0");
                    } else {
                        XposedBridge.log(LOG + "nickname request slot=" + slot);
                    }
                }
            });
            XposedBridge.log(LOG + "nickname slot hook installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "nickname slot hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static void installNicknameUiRoute(ClassLoader loader, Method getApp, Class<?> sim) {
        try {
            Class<?> presenter = Class.forName(PACKAGE + ".ui.mvp.presenter.ESimControllerPresenter",
                    false, loader);
            Class<?> profile = Class.forName(PACKAGE + ".profileassistant.android.AndroidProfile", false, loader);
            Method edit = presenter.getDeclaredMethod("E", int.class, String.class, profile);
            Method renameSubscription = sim.getDeclaredMethod("x", String.class, int.class);
            Class<?> profileApi = Class.forName(PACKAGE + ".core.e", false, loader);
            Method profileSlot = profileApi.getMethod("g");
            if (!profileApi.isAssignableFrom(profile) || edit.getReturnType() != void.class
                    || renameSubscription.getReturnType() != boolean.class || profileSlot.getReturnType() != int.class) {
                XposedBridge.log(LOG + "nickname UI hook: incompatible signatures");
                return;
            }
            profileSlot.setAccessible(true);
            ThreadLocal<Boolean> verifiedEdit = new ThreadLocal<>();

            XposedBridge.hookMethod(renameSubscription, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (!Boolean.TRUE.equals(verifiedEdit.get())) return;
                    // Select the presenter's existing card-level fallback instead of writing a local display name.
                    param.setResult(false);
                    XposedBridge.log(LOG + "nickname UI: using card rename fallback");
                }
            });
            XposedBridge.hookMethod(edit, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws ReflectiveOperationException {
                    Object entry = param.args[2];
                    if (entry == null) {
                        XposedBridge.log(LOG + "nickname UI: no profile");
                        return;
                    }
                    Object slot = profileSlot.invoke(entry);
                    XposedBridge.log(LOG + "nickname UI: requested slot=" + slot);
                    if (Integer.valueOf(TARGET_SLOT).equals(slot) && findTarget(getApp) != null) {
                        verifiedEdit.set(Boolean.TRUE);
                    }
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    verifiedEdit.remove();
                }
            });
            XposedBridge.log(LOG + "nickname UI hook installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "nickname UI hook unavailable: " + error.getClass().getSimpleName());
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
            ThreadLocal<String> downloadEid = new ThreadLocal<>();
            XposedBridge.hookMethod(readSlotEid, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    String eid = profileEid.get();
                    if (eid == null) eid = downloadEid.get();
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
                    // p3.q is Xiaomi's setNickname job, using q3.w on the framework path.
                    boolean renaming = "p3.q".equals(request.getClass().getName());
                    boolean mutating = switching || renaming;
                    if ((!mutating && request.getClass() != profiles)
                            || requestSlot.getInt(request) != TARGET_SLOT) return;
                    String operation = "framework profile " + (renaming ? "nickname" : switching ? "switch" : "query");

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
                        if (mutating) {
                            XposedBridge.log(LOG + operation + " completed");
                        } else {
                            XposedBridge.log(LOG + operation + (result == null
                                    ? " returned no result" : " returned a result"));
                        }
                    } catch (InvocationTargetException error) {
                        Throwable failure = error.getTargetException();
                        XposedBridge.log(LOG + operation + " threw " + failure.getClass().getSimpleName());
                        if (mutating) param.setThrowable(failure);
                    } finally {
                        profileEid.remove();
                    }
                }
            });
            XposedBridge.log(LOG + "framework profile hook installed");
            installDownloadRoute(loader, getApp, job, jobBase, requestSlot, execute,
                    executeThroughFramework, downloadEid);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "framework profile hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static void installDownloadRoute(ClassLoader loader, Method getApp, Class<?> job,
                                             Class<?> jobBase, Field requestSlot, Method execute,
                                             Method frameworkExecute, ThreadLocal<String> downloadEid) {
        try {
            String protocol = PACKAGE + ".core.internal.protocol.";
            Class<?> versionProbe = downloadClass(loader, "l3.b");
            Class<?> framework = downloadClass(loader, "q3.g");
            Class<?> command = downloadClass(loader, "q3.b");
            installDownloadTrace(loader, getApp, downloadEid, command);
            Class<?> readInfo1 = downloadClass(loader, "q3.k");
            Method detectVersion = versionProbe.getDeclaredMethod("a", int.class);
            Method parseVersion = detectVersion.getReturnType().getDeclaredMethod("parse", byte[].class);
            Method frameworkInstance = framework.getDeclaredMethod("a");
            Method send = framework.getDeclaredMethod("b", command);
            Constructor<?> infoRequest = readInfo1.getDeclaredConstructor(int.class);
            Class<?> packageJob = downloadClass(loader, "p3.l");
            Method loadPackage = packageJob.getDeclaredMethod("g");
            Method loadPackageThroughFramework = packageJob.getDeclaredMethod("h");
            if (detectVersion.getReturnType() != parseVersion.getReturnType()
                    || !command.isAssignableFrom(readInfo1) || packageJob.getSuperclass() != jobBase
                    || loadPackage.getReturnType() != byte[].class
                    || loadPackageThroughFramework.getReturnType() != byte[].class) {
                XposedBridge.log(LOG + "framework download hook: incompatible job signatures");
                return;
            }
            for (Method method : new Method[]{parseVersion, frameworkInstance, send, loadPackageThroughFramework}) {
                method.setAccessible(true);
            }
            infoRequest.setAccessible(true);

            Map<Class<?>, String> steps = new HashMap<>();
            String[][] jobs = {
                    {"p3.h", "card info"}, {"p3.f", "challenge"}, {"p3.b", "authenticate server"},
                    {"p3.m", "prepare download"}, {"p3.c", "cancel session"},
                    {"p3.j", "policy rules"}, {"p3.k", "list notifications"},
                    {"p3.o", "retrieve notification"}, {"p3.n", "acknowledge notification"}
            };
            for (String[] entry : jobs) {
                Class<?> type = downloadClass(loader, entry[0]);
                if (type.getSuperclass() != job) {
                    XposedBridge.log(LOG + "framework download hook: incompatible step " + entry[1]);
                    return;
                }
                steps.put(type, entry[1]);
            }

            XposedBridge.hookMethod(detectVersion, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    if (downloadEid.get() == null || !Integer.valueOf(TARGET_SLOT).equals(param.args[0])) return;
                    try {
                        Object manager = frameworkInstance.invoke(null);
                        Object request = infoRequest.newInstance(TARGET_SLOT);
                        XposedBridge.log(LOG + "framework download: requesting card info for version");
                        byte[] bytes = (byte[]) send.invoke(manager, request);
                        XposedBridge.log(LOG + "framework download: version response bytes="
                                + (bytes == null ? 0 : bytes.length));
                        byte[] svn = readInfo1Version(bytes);
                        if (svn == null) {
                            XposedBridge.log(LOG + "framework download: version response has no valid SVN");
                            return;
                        }
                        Object version = parseVersion.invoke(null, (Object) svn);
                        if (version == null) return;
                        param.setResult(version);
                        XposedBridge.log(LOG + "framework download: card version read");
                    } catch (ReflectiveOperationException | RuntimeException error) {
                        XposedBridge.log(LOG + "framework download: card version read failed "
                                + error.getClass().getSimpleName());
                    }
                }
            });
            XposedBridge.hookMethod(execute, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    if (downloadEid.get() == null || requestSlot.getInt(param.thisObject) != TARGET_SLOT) return;
                    String step = steps.get(param.thisObject.getClass());
                    if (step != null) runDownloadStep(param, frameworkExecute, step);
                }
            });
            XposedBridge.hookMethod(loadPackage, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws IllegalAccessException {
                    if (downloadEid.get() != null && requestSlot.getInt(param.thisObject) == TARGET_SLOT) {
                        runDownloadStep(param, loadPackageThroughFramework, "load profile package");
                    }
                }
            });
            XposedBridge.log(LOG + "framework download: metadata and card steps installed");
            Class<?> agent = downloadClass(loader, PACKAGE + ".profileassistant.internal.AgentService");
            Class<?> progress = downloadClass(loader, PACKAGE + ".core.b");
            Class<?> activation = downloadClass(loader, protocol + "models.ActivationCode");
            Class<?> target = downloadClass(loader, protocol + "DownloadConfiguration$TargetServer");
            Method add = agent.getDeclaredMethod("q", progress, long.class, activation, String.class,
                    target, int.class, boolean.class);

            if (add.getReturnType() != void.class) {
                XposedBridge.log(LOG + "framework download: incompatible agent entry");
                return;
            }
            XposedBridge.hookMethod(add, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    int slotId = (Integer) param.args[5];
                    XposedBridge.log(LOG + "framework download: agent slot=" + slotId
                            + " activation-present=" + (param.args[2] != null));
                    if (param.args[2] == null || downloadEid.get() != null) return;
                    if (slotId != TARGET_SLOT && slotId != 1) return;
                    UiccCardInfo card = findTarget(getApp);
                    if (card == null) {
                        XposedBridge.log(LOG + "framework download: no verified removable eUICC");
                        return;
                    }

                    // The activation-code flow can still default to slot 1 on this LPA.
                    param.args[5] = TARGET_SLOT;
                    downloadEid.set(card.getEid());
                    XposedBridge.log(LOG + "framework download: selected slot 0");
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (downloadEid.get() != null) {
                        XposedBridge.log(LOG + "framework download: agent returned"
                                + " threw=" + param.hasThrowable());
                        downloadEid.remove();
                    }
                }
            });
            XposedBridge.log(LOG + "framework download hook installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "framework download hook unavailable: " + error.getClass().getSimpleName());
        }
    }

    private static void installDownloadTrace(ClassLoader loader, Method getApp, ThreadLocal<String> eid,
                                             Class<?> command) {
        try {
            Class<?> service = downloadClass(loader, PACKAGE + ".services.XmLPAService");
            Method metadata = service.getDeclaredMethod("n", DownloadableSubscription.class);
            Class<?> slots = downloadClass(loader, "k4.b");
            Method defaultSlot = slots.getDeclaredMethod("a");
            if (metadata.getReturnType() != DownloadableSubscription.class
                    || defaultSlot.getReturnType() != int.class) return;

            ThreadLocal<Boolean> metadataActive = new ThreadLocal<>();
            XposedBridge.hookMethod(metadata, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    XposedBridge.log(LOG + "framework download: metadata requested");
                    if (eid.get() != null) return;
                    UiccCardInfo card = findTarget(getApp);
                    if (card == null) {
                        XposedBridge.log(LOG + "framework download: metadata has no verified eUICC");
                        return;
                    }
                    eid.set(card.getEid());
                    metadataActive.set(Boolean.TRUE);
                }

                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (metadataActive.get() == null) return;
                    metadataActive.remove();
                    eid.remove();
                    XposedBridge.log(LOG + "framework download: metadata returned threw=" + param.hasThrowable()
                            + " present=" + (param.getResult() != null));
                }
            });
            XposedBridge.hookMethod(defaultSlot, new XC_MethodHook() {
                @Override
                protected void afterHookedMethod(MethodHookParam param) {
                    if (metadataActive.get() != null && !param.hasThrowable()
                            && Integer.valueOf(1).equals(param.getResult())) {
                        param.setResult(TARGET_SLOT);
                        XposedBridge.log(LOG + "framework download: metadata slot 1 -> 0");
                    }
                }
            });
            for (Method entry : service.getDeclaredMethods()) {
                String operation = entry.getName();
                if ((!operation.equals("onDownloadSubscription")
                        && !operation.equals("onGetDownloadableSubscriptionMetadata"))
                        || entry.getParameterCount() == 0 || entry.getParameterTypes()[0] != int.class) {
                    continue;
                }
                XposedBridge.hookMethod(entry, new XC_MethodHook() {
                    @Override
                    protected void beforeHookedMethod(MethodHookParam param) {
                        XposedBridge.log(LOG + "framework download: service " + operation + " slot=" + param.args[0]);
                    }
                });
            }

            Class<?> callback = downloadClass(loader, "q3.b$a");
            Field owner = callback.getDeclaredField("e");
            Method commandId = command.getDeclaredMethod("b");
            Method complete = callback.getDeclaredMethod("onComplete", int.class, Object.class);
            if (owner.getType() != command || commandId.getReturnType() != int.class) return;
            owner.setAccessible(true);
            commandId.setAccessible(true);
            XposedBridge.hookMethod(complete, new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws ReflectiveOperationException {
                    Object request = owner.get(param.thisObject);
                    Object payload = param.args[1];
                    XposedBridge.log(LOG + "framework download: card callback id=" + commandId.invoke(request)
                            + " code=" + param.args[0] + " bytes="
                            + (payload instanceof byte[] ? ((byte[]) payload).length : 0));
                }
            });

            Class<?> observer = downloadClass(loader, PACKAGE + ".services.XmLPAService$g");
            Class<?> failure = downloadClass(loader, PACKAGE + ".core.failures.Failure");
            Method type = failure.getMethod("getType");
            Method origin = failure.getMethod("getOrigin");
            XposedBridge.hookMethod(observer.getDeclaredMethod("a", long.class, int.class), new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    XposedBridge.log(LOG + "framework download: progress=" + param.args[1]);
                }
            });
            XposedBridge.hookMethod(observer.getDeclaredMethod("c", long.class), new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) {
                    XposedBridge.log(LOG + "framework download: installed callback");
                }
            });
            XposedBridge.hookMethod(observer.getDeclaredMethod("f", long.class, failure), new XC_MethodHook() {
                @Override
                protected void beforeHookedMethod(MethodHookParam param) throws ReflectiveOperationException {
                    Object error = param.args[1];
                    if (error != null) {
                        XposedBridge.log(LOG + "framework download: failure type=" + type.invoke(error)
                                + " origin=" + origin.invoke(error));
                    }
                }
            });
            XposedBridge.log(LOG + "framework download: detailed trace installed");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
            XposedBridge.log(LOG + "framework download: trace unavailable " + error.getClass().getSimpleName());
        }
    }

    private static Class<?> downloadClass(ClassLoader loader, String className) throws ClassNotFoundException {
        try {
            return Class.forName(className, false, loader);
        } catch (ClassNotFoundException | LinkageError error) {
            XposedBridge.log(LOG + "framework download: missing class=" + className
                    + " cause=" + error.getClass().getSimpleName());
            throw error;
        }
    }

    private static byte[] readInfo1Version(byte[] response) {
        if (response == null || response.length < 3
                || (response[0] & 0xff) != 0xbf || (response[1] & 0xff) != 0x20) return null;
        int[] position = {2};
        int outerLength = readTlvLength(response, position, response.length);
        if (outerLength < 0 || outerLength != response.length - position[0]) return null;
        int stop = position[0] + outerLength;
        while (position[0] < stop) {
            int tag = response[position[0]++] & 0xff;
            if ((tag & 0x1f) == 0x1f) {
                int part;
                do {
                    if (position[0] >= stop) return null;
                    part = response[position[0]++] & 0xff;
                } while ((part & 0x80) != 0);
            }
            int length = readTlvLength(response, position, stop);
            if (length < 0 || length > stop - position[0]) return null;
            if (tag == 0x82) {
                return length == 3 ? Arrays.copyOfRange(response, position[0], position[0] + length) : null;
            }
            position[0] += length;
        }
        return null;
    }

    private static int readTlvLength(byte[] response, int[] position, int stop) {
        if (position[0] >= stop) return -1;
        int length = response[position[0]++] & 0xff;
        if (length < 0x80) return length;
        int count = length & 0x7f;
        if (count == 0 || count > 3 || count > stop - position[0]) return -1;
        length = 0;
        for (int index = 0; index < count; index++) {
            length = (length << 8) | (response[position[0]++] & 0xff);
        }
        return length;
    }

    private static void runDownloadStep(XC_MethodHook.MethodHookParam param, Method framework, String step) {
        XposedBridge.log(LOG + "framework download: start " + step);
        long start = SystemClock.elapsedRealtime();
        try {
            Object result = framework.invoke(param.thisObject);
            param.setResult(result);
            XposedBridge.log(LOG + "framework download: finish " + step + " result="
                    + (result == null ? "null" : result instanceof byte[] ? "bytes:" + ((byte[]) result).length
                    : result.getClass().getSimpleName()) + " ms=" + (SystemClock.elapsedRealtime() - start));
        } catch (InvocationTargetException error) {
            param.setThrowable(error.getTargetException());
            XposedBridge.log(LOG + "framework download failed: " + step);
        } catch (IllegalAccessException error) {
            param.setThrowable(error);
            XposedBridge.log(LOG + "framework download unavailable: " + step);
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
