#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p build/stubs build/classes dist
python3 - <<'PY'
from pathlib import Path
base = Path('build/stubs/vendor/qti/hardware/radio/lpa')
def write(version, name, body):
    directory = base / version
    directory.mkdir(parents=True, exist_ok=True)
    (directory / (name + '.java')).write_text(
        'package vendor.qti.hardware.radio.lpa.' + version + ';\n' + body + '\n')
for name in ['UimLpaAddProfileProgressInd', 'UimLpaHttpTransactionInd']:
    write('V1_0', name, 'public final class ' + name + ' {}')
write('V1_0', 'UimLpaUserReq', 'public final class UimLpaUserReq { public int event; }')
write('V1_0', 'UimLpaUserResp', '''public final class UimLpaUserResp {
    public int event, result;
    public java.util.ArrayList<Byte> eid;
}''')
write('V1_0', 'IUimLpaResponse', '''public interface IUimLpaResponse {
    abstract class Stub implements IUimLpaResponse {
        public abstract void UimLpaHttpTxnCompletedResponse(int token, int result);
        public abstract void UimLpaUserResponse(int token, UimLpaUserResp data);
    }
}''')
write('V1_0', 'IUimLpaIndication', 'public interface IUimLpaIndication {}')
write('V1_1', 'UimLpaAddProfileProgressIndV1_1', 'public final class UimLpaAddProfileProgressIndV1_1 {}')
write('V1_1', 'IUimLpaIndication', '''import vendor.qti.hardware.radio.lpa.V1_0.*;
public interface IUimLpaIndication extends vendor.qti.hardware.radio.lpa.V1_0.IUimLpaIndication {
    abstract class Stub implements IUimLpaIndication {
        public abstract void UimLpaAddProfileProgressIndication(UimLpaAddProfileProgressInd data);
        public abstract void UimLpaHttpTxnIndication(UimLpaHttpTransactionInd data);
        public abstract void UimLpaAddProfileProgressIndication_1_1(UimLpaAddProfileProgressIndV1_1 data);
    }
}''')
write('V1_1', 'IUimLpa', '''import vendor.qti.hardware.radio.lpa.V1_0.*;
public interface IUimLpa {
    static IUimLpa getService(String name, boolean retry) { throw new UnsupportedOperationException(); }
    void setCallback(IUimLpaResponse response, vendor.qti.hardware.radio.lpa.V1_0.IUimLpaIndication indication);
    void UimLpaUserRequest(int token, UimLpaUserReq request);
}''')
PY
find build/stubs -name '*.java' -print0 | xargs -0 javac --release 8 -d build/classes
jar cf build/stubs.jar -C build/classes .
mkdir -p build/probe
javac --release 8 -cp build/stubs.jar -d build/probe Probe.java
"${ANDROID_HOME}/build-tools/35.0.0/d8" --min-api 33 \
  --lib "${ANDROID_HOME}/platforms/android-35/android.jar" \
  --classpath build/stubs.jar --output dist/eid_probe.jar build/probe/*.class
"${ANDROID_HOME}/ndk/27.2.12479018/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android33-clang" \
  -Wall -Wextra -Werror -O2 launcher.c -o dist/eid_probe
file dist/eid_probe
unzip -t dist/eid_probe.jar
