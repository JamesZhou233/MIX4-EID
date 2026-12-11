# MIX 4 Xiaomi LPA compatibility

This LSPosed module is scoped to `com.miui.euicc` on odin V14.0.8.0.TKMCNXM. It uses the active, removable eUICC in physical slot 0 after the Android framework supplies a valid card ID and EID.

The module corrects Xiaomi LPA slot selection and routes profile reads, switching, activation-code provisioning, and nickname writes through existing framework methods. Provisioning uses the card-reported specification version and Xiaomi LPA's existing server and card validation. The legacy profile editor's nickname request is corrected to slot 0 before dispatch.

On-device verification covers the MIUI entry, profile listing, switching, activation-code installation and nickname persistence. Profile deletion is unverified. Diagnostic logs include stage names, slot indexes and return codes. See the [full README](../README.md) for installation, log filters and rollback.
