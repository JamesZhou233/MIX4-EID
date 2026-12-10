#!/system/bin/sh
# Inventory only. Does not register callbacks or invoke EID.
echo "=== MIX4 EID preflight ==="
echo "device=$(getprop ro.product.device) build=$(getprop ro.build.version.incremental)"
echo "sim=$(getprop gsm.sim.state)"
echo "SELinux=$(getenforce)"
echo "=== HAL instances ==="
lshal 2>/dev/null | grep -E 'vendor\.qti\.hardware\.radio\.lpa@1\.[01]::IUimLpa/UimLpa[01]'
echo "=== LPA process ==="
ps -A | grep -E 'com\.qualcomm\.qti\.lpa|com\.miui\.euicc|openeuicc' || :
echo "=== LPA service ==="
dumpsys activity services com.qualcomm.qti.lpa 2>/dev/null | head -n 35
echo "=== Module state ==="
for module in XiaomiEsimLPA openeuicc; do
 d=/data/adb/modules/$module
 if [ -d "$d" ]; then
  if [ -f "$d/disable" ]; then echo "$module disabled"; else echo "$module not marked disabled"; fi
 fi
done
echo "Preflight only: no EID request sent."
