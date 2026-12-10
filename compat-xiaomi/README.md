# MIX 4 Xiaomi LPA slot compatibility

Tested for build compatibility by CI. Intended for odin V14.0.8.0.TKMCNXM and the Xiaomi LPA with the inspected method signatures. Enable the APK in LSPosed only for com.miui.euicc. Keep the framework AID fallback and the Xiaomi LPA selection already tested on the phone. The optional OpenEUICC Manage UI module is not needed.

The LPA's defaults are corrected only when Android reports exactly one eUICC, a removable card with a valid framework card ID and EID in physical slot 0. A missing EID from the LPA's slot-status query may be filled from the same card's UiccCardInfo. Android permission checks and explicitly addressed service slots stay as they were. The module does not log card identifiers. Disable this independent APK in LSPosed and restart the LPA to roll back.

Test by reopening the system eSIM management page and checking that existing profiles are visible before changing profiles. If needed, look for MIX4-XiaomiLPA in LSPosed logs. This change does not expose the Settings menu itself.
