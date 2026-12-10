# MIX 4 5ber Manage UI

This independent LSPosed add-on is for odin MIUI V14.0.8.0.TKMCNXM with the tested OpenEUICC layout. The framework compatibility module remains separately installed and enabled for com.android.phone. Enable this add-on only for im.angry.openeuicc and restart OpenEUICC or reboot.

The system still resolves and starts OpenEUICC's permission-protected LUI. Only the management action opens the app's profile list. Provisioning actions keep the existing setup screens. The add-on exposes no activities and changes no access checks.

Check with the same ADB command used for the original dispatcher:
```sh
adb shell am start -W --user 0 -a android.telephony.euicc.action.MANAGE_EMBEDDED_SUBSCRIPTIONS
```

Look for MIX4-5ber-UI in LSPosed logs. Disable only this add-on to revert its behavior. CI checks the APK signature and archive. Runtime behavior and the visibility of the MIUI Settings menu need handset verification. The menu is outside this add-on's scope.
