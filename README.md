# Xiaomi MIX 4 · 5ber Ultra 原生 eSIM 管理

在已经 Root 的 Xiaomi MIX 4 上，把插在卡槽 1 的 5ber Ultra 接入 MIUI 的「管理 eSIM」。实机验证版本为 **odin · MIUI V14.0.8.0.TKMCNXM · Android 13**。从「设置 → 双卡与移动网络 → 管理 eSIM」可以打开小米自己的套餐管理页面，测试卡连续两次返回了 7 条已装套餐。套餐数量由你的卡决定。已在同一台 MIX 4 上实测套餐列表、切换、新增 eSIM 和修改暱称。删除套餐尚未实测。

[下载已编译模块](https://github.com/JamesZhou233/MIX4-EID/releases/tag/mix4-5ber-v1.2.0)

## 三个模块

| 文件 | 安装位置 | 包名 / LSPosed 作用域 | 用途 |
| --- | --- | --- | --- |
| `odin_miui_lpa_test-recovery.zip` | Magisk，从本地安装 | 模块 ID `odin_miui_lpa_test`，提供系统应用 `com.miui.euicc` | 挂载小米 LPA 和相应权限配置，声明 Android eUICC 功能。 |
| `MIX4-5ber-system-compat.apk` | Android 安装 APK，随后在 LSPosed 启用 | APK `dev.mix4.euicc`，只勾选 `com.android.phone` | 在槽 0 对标准 ISD-R AID 返回找不到时重试 5ber AID，帮助框架读取 EID。检测到符合条件的可拔插 eUICC 后，恢复 MIUI 原生「管理 eSIM」入口。 |
| `MIX4-5ber-xiaomi-slot.apk` | Android 安装 APK，随后在 LSPosed 启用 | APK `dev.mix4.euicc.xiaomi.isdr`，只勾选 `com.miui.euicc` | 修正 Xiaomi LPA 的默认卡槽和 EID 查询，让套餐列表、切换、激活码添加和改暱称使用小米 LPA 自带的 Android 框架路径。安装界面显示为 **MIX 4 Xiaomi LPA 5ber ISD-R**。 |

恢复 ZIP 使用 [tehcneko 的 XiaomiEsimLPA v4](https://github.com/tehcneko/XiaomiEsimLPA/releases/tag/v4) 的小米 APK 和权限配置。系统功能声明已包含在 ZIP 内，一台新机用这三个文件即可复现本教程。OpenEUICC 和 Qualcomm EID 探针不参与这条安装流程。MIUI 原生「管理 eSIM」入口仍使用小米原有导航和界面。

## 从 v1.0.0 或 v1.1.0 升级

只更新 `MIX4-5ber-xiaomi-slot.apk`（`dev.mix4.euicc.xiaomi.isdr`）。保留系统兼容 APK 和 Magisk 恢复模块。若安装时提示签名冲突，只卸载 `dev.mix4.euicc.xiaomi.isdr` 再装新版。安装后确认 LSPosed 仍勾选 `com.miui.euicc`，然后重启。若此前试装了修改 P2 的系统兼容测试 APK，可换回本 Release 提供的系统兼容 APK。

## 全新的已 Root MIX 4 安装教程

### 1. 核对机型、ROM 和卡槽

确认 Magisk 已识别当前 Root。新机还没装 LSPosed 时，先在 Magisk 设置里开启 **Zygisk** 并重启，下载支持 Android 13 的 **Zygisk 版 LSPosed ZIP**，在 Magisk「模块 → 从本地安装」刷入并重启。通过 LSPosed 通知打开管理器，确认框架显示已激活。已经有可用 LSPosed 的设备可以直接继续。 [LSPosed 安装说明](https://github.com/LSPosed/LSPosed/wiki/How-to-use-it)

在电脑打开 ADB，手机开启 USB 调试并确认调试授权。也可使用手机 Termux，先在开发者选项完成无线调试配对和连接。先用 `adb devices` 确认手机在线，然后执行：

```sh
adb shell getprop ro.product.device
adb shell getprop ro.build.version.incremental
adb shell getprop ro.build.version.release
```

依次应是 `odin`、`V14.0.8.0.TKMCNXM`、`13`。两个 APK 对机型和版本有精确匹配检查。把 **5ber Ultra 放在卡托的 SIM 1**，它在 Android 日志里的物理索引是 `0`。首次验证时可让另一槽保持空置。

### 2. 安装小米 LPA 的 Magisk ZIP

在 **Magisk → 模块 → 从本地安装** 选 `odin_miui_lpa_test-recovery.zip` 并重启。已有其他小米 LPA 或 OpenEUICC 系统模块的设备，先在 Magisk 停用相关模块，使小米 LPA 成为这一套配置的管理服务。原系统可能带有 Qualcomm LPA，保留它即可。

重启后检查：

```sh
adb shell pm path --user 0 com.miui.euicc
adb shell pm list features | grep 'android.hardware.telephony.euicc'
```

应看到 `/product/priv-app/MIUIEsimLPA/MIUIEsimLPA.apk` 路径和 eUICC 特性。路径为空时，先确认 Magisk 模块已启用并已完整重启，再继续设置 LSPosed 作用域。

### 3. 安装两个 APK，设置各自作用域

1. 通过系统安装器分别安装两个 **APK**。
2. 在 LSPosed 启用 **MIX 4 5ber eUICC Compat**，只勾选 `com.android.phone`。
3. 在 LSPosed 启用 **MIX 4 Xiaomi LPA 5ber ISD-R**，只勾选 `com.miui.euicc`。列表里找不到时，打开「显示系统应用」，并先复查步骤 2 的 APK 路径。
4. 如果以前装过同功能的旧版 LSPosed 模块，停用旧版作用域，避免同一处被两次挂钩。升级出现签名冲突时，只重装发生冲突的兼容 APK，保留 Magisk 恢复模块和系统 LPA。

### 4. 打开小米 LPA 的用户界面开关

先记录当前值，方便回滚。然后把用户 0 的小米 LPA 开关置为 `1`，并重启一次，使 LSPosed 作用域一起生效：

```sh
adb shell settings --user 0 get secure is_enable_esim_for_user
adb shell settings --user 0 put secure is_enable_esim_for_user 1
adb reboot
```

这个安全设置项控制 LPA 的用户界面。教程无需操作 MIUI 内置 eSIM 的硬件开关，也无需写入基带、TEE 或更改 SELinux。

### 5. 在 MIUI 设置里验证套餐

打开 **设置 → 双卡与移动网络 → 管理 eSIM**。核对显示的套餐与你此前在 5ber 上安装的一致。在页面启用或停用套餐后，重新打开页面确认状态已经刷新。如果入口一时未出现，可先通过系统入口打开同一管理流程：

```sh
adb shell am start -W --user 0 \
  -a android.telephony.euicc.action.MANAGE_EMBEDDED_SUBSCRIPTIONS
```

然后核对 Android 选中的 LPA、框架卡 ID 和读取日志：

```sh
adb shell dumpsys econtroller | grep 'mSelectedComponent'
adb shell dumpsys activity service TelephonyDebugService |
  grep -oE 'mDefaultEuiccCardId[[:space:]]*[:=][[:space:]]*-?[0-9]+'
adb logcat -d -b all -v brief |
  grep -oEi 'MIX4-5ber Settings: (installed|restored native Manage eSIM entry)|MIX4-XiaomiLPA: framework profile (query (on physical slot 0|returned a result|returned no result)|switch (on physical slot 0|completed|threw [A-Za-z]+))|onSuccess: Profiles Size[[:space:]]*:[[:space:]]*[0-9]+' |
  tail -n 25
```

| 现象 | 核对项 |
| --- | --- |
| `mSelectedComponent` 显示 `com.miui.euicc.services.XmLPAService` | Android 已选中小米 LPA。 |
| `mDefaultEuiccCardId=0` | `0` 是有效卡 ID。若持续为 `-2`，检查卡是否在 SIM 1，以及系统兼容 APK 是否已注入 `com.android.phone`。 |
| `framework profile query on physical slot 0` 后出现 `Profiles Size` | 框架套餐查询已触发，数字是本次读出的套餐条数。 |
| `framework profile switch on physical slot 0` | 启用或停用请求进入框架路径。以界面中重新读取后的套餐状态为准。 |
| `restored native Manage eSIM entry` | 补丁已将原生管理项放回 MIUI 设置。 |
| 小米页面显示「未开启 eSIM 功能」 | 核对用户 0 的 `is_enable_esim_for_user` 是否为 `1`。 |
| `com.miui.euicc` 无法加入 LSPosed 作用域 | 先查 APK 路径，再确认模块挂载和 LSPosed 的系统应用筛选。 |

### 6. 添加套餐与修改暱称

- **添加**：在「管理 eSIM → 添加 eSIM」扫描运营商二维码或输入激活码，按界面流程完成。返回列表核对新套餐。如果失败，请记录界面错误码。分享日志时只截取下面的过滤输出，避免公开二维码、激活码或运营商确认码。
- **改暱称**：打开套餐详情，保存新暱称，退出并重新打开详情核对。补丁会将旧详情页写死的槽 `1` 纠正到实际的槽 `0`，然后通过框架写入。

```sh
adb logcat -d -b all -v brief |
  grep -oE 'MIX4-XiaomiLPA: (framework download[^[:cntrl:]]*|nickname (slot|request)[^[:cntrl:]]*|framework profile nickname[^[:cntrl:]]*)' |
  tail -n 60
```

`installed callback` 是小米 LPA 确认安装完成的回调。改名以重新打开详情后仍显示新暱称为准。若下载仍提示 `2200 / 14`，先确认安装的是 v1.2.0 的小米 LPA 兼容 APK，日志应显示 `framework download hook installed`。

### 回滚

在 LSPosed 停用两个兼容模块，在 Magisk 停用 `odin_miui_lpa_test`，恢复步骤 4 记录的原始设置，然后重启。如果原始输出是 `null`，用下面的删除命令恢复缺省值；如果原值是数字，用 `settings … put` 写回该数字。

```sh
adb shell settings --user 0 delete secure is_enable_esim_for_user
```

## 代码与验证

- [系统兼容模块](compat/src/dev/mix4/euicc/FallbackHook.java) · [小米 LPA 兼容模块](compat-xiaomi/src/dev/mix4/euicc/XiaomiSlotHook.java)
- Releases 中的 APK 对应已单独编译并签名验证的 Actions 产物。恢复 ZIP 包含原版本的小米 LPA 与权限配置。
- `MIX4-EID/` 里的底层只读诊断原型和仓库原有的 ARM64 构建流程保留供研究。上面的安装教程无需运行探针。
