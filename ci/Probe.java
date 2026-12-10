import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import vendor.qti.hardware.radio.lpa.V1_0.IUimLpaResponse;
import vendor.qti.hardware.radio.lpa.V1_0.UimLpaAddProfileProgressInd;
import vendor.qti.hardware.radio.lpa.V1_0.UimLpaHttpTransactionInd;
import vendor.qti.hardware.radio.lpa.V1_0.UimLpaUserReq;
import vendor.qti.hardware.radio.lpa.V1_0.UimLpaUserResp;
import vendor.qti.hardware.radio.lpa.V1_1.IUimLpa;
import vendor.qti.hardware.radio.lpa.V1_1.IUimLpaIndication;
import vendor.qti.hardware.radio.lpa.V1_1.UimLpaAddProfileProgressIndV1_1;

public final class Probe {
    static final int GET_EID = 8;
    static final class Reply extends IUimLpaResponse.Stub {
        final CountDownLatch done = new CountDownLatch(1);
        final int token;
        volatile int result = -1;
        Reply(int token) { this.token = token; }
        public void UimLpaHttpTxnCompletedResponse(int token, int result) {}
        public void UimLpaUserResponse(int token, UimLpaUserResp data) {
            if (token != this.token || data.event != GET_EID) return;
            result = data.result;
            System.out.printf("token=%d event=%d result=%d eid_bytes=%d%n",
                token, data.event, result, data.eid.size());
            if (result == 0 && data.eid.isEmpty()) result = -1;
            done.countDown();
        }
    }
    static final class Indication extends IUimLpaIndication.Stub {
        public void UimLpaAddProfileProgressIndication(UimLpaAddProfileProgressInd data) {}
        public void UimLpaHttpTxnIndication(UimLpaHttpTransactionInd data) {}
        public void UimLpaAddProfileProgressIndication_1_1(UimLpaAddProfileProgressIndV1_1 data) {}
    }
    public static void main(String[] args) {
        try {
            System.exit(run(args));
        } catch (Exception | LinkageError failure) {
            System.err.println("HAL access or runtime linkage failed: " + failure);
            System.exit(5);
        }
    }
    static int run(String[] args) throws Exception {
        if (args.length != 2 || !args[1].matches("[01]") ||
            !(args[0].equals("--inspect") || args[0].equals("--eid-accept-callback-risk"))) {
            System.err.println("Usage: eid_probe --inspect|--eid-accept-callback-risk 0|1");
            return 2;
        }
        String instance = "UimLpa" + args[1];
        IUimLpa service = IUimLpa.getService(instance, false);
        if (service == null) {
            System.err.println(instance + " unavailable");
            return 3;
        }
        System.out.println(instance + " resolved");
        if (args[0].equals("--inspect")) return 0;
        Reply reply = new Reply(7200 + Integer.parseInt(args[1]));
        service.setCallback(reply, new Indication());
        UimLpaUserReq request = new UimLpaUserReq();
        request.event = GET_EID;
        service.UimLpaUserRequest(reply.token, request);
        if (!reply.done.await(20, TimeUnit.SECONDS)) {
            System.err.println("No matching callback within 20 seconds");
            return 7;
        }
        return reply.result == 0 ? 0 : 8;
    }
}
