# MIX4-EID

Read-only EID diagnostics for Xiaomi MIX 4 (odin), MIUI Android 13. GitHub Actions builds an ARM64 launcher and an ART DEX jar. Keep the two files together. The launcher uses the Qualcomm interface classes from the ROM's installed LPA APK.

```sh
su -c 'mkdir -p /data/local/tmp/mix4-eid && cp /sdcard/Download/eid_probe /sdcard/Download/eid_probe.jar /data/local/tmp/mix4-eid/ && chmod 700 /data/local/tmp/mix4-eid/eid_probe'
su -c '/data/local/tmp/mix4-eid/eid_probe --inspect 0'
su -c '/data/local/tmp/mix4-eid/eid_probe --inspect 1'
```

`--eid-accept-callback-risk` sends only GET_EID event 8. Registering a HAL callback can replace the existing LPA callback even if the app is idle. Check for active clients before proceeding. If access is refused, leave SELinux unchanged. Output reports result and payload length without printing the EID. A timeout is inconclusive. The separate `MIX4-EID/` C++ prototype requires matching Qualcomm AOSP headers and libraries.
