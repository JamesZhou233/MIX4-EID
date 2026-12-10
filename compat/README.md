# MIX 4 · 5ber system compatibility test

This LSPosed APK targets odin running V14.0.8.0.TKMCNXM. Keep the OpenEUICC and eUICC feature modules enabled. The older Xiaomi LPA module should remain disabled.

Install the APK, activate it in LSPosed, select only the system Phone package (com.android.phone), put the tested 5ber Ultra in SIM slot 1, and reboot. This build targets logical phone ID 0. The mapping matched physical slot 0 in the diagnostic session, but it can differ with a different SIM configuration. The normal ISD-R lookup is attempted first and only status 3 on that path triggers one retry. The fallback is opt-in for that logical phone and does not verify the card serial number. Disable the module before testing other cards in that slot.

Read-only checks after reboot:

```sh
adb shell dumpsys activity service TelephonyDebugService |
  grep -oE 'mDefaultEuiccCardId[[:space:]]*[:=][[:space:]]*-?[0-9]+'
adb logcat -d -s EuiccUiDispatcher |
  tail -n 10
```

Also look for MIX4-5ber in LSPosed's module log. Confirm that the MIUI eSIM management page lists the existing 5ber profiles before attempting changes. The CI build does not validate behavior on a handset.

Disable the module in LSPosed and reboot to roll back. If the Phone process repeatedly fails and LSPosed Manager is inaccessible, disable the active LSPosed Magisk module in Magisk and reboot. This APK does not replace any framework files. GitHub Actions signs each build with an ephemeral debug key, so updating a previous installation may require uninstalling the old test APK first.
