package com.eurobuddha.futurecashnext;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;
import org.json.JSONObject;
import org.junit.Test;
import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * R1/R2 of the 2026-12-16 severity fix, through the real AuditRunner completion: a single
 * confirmed re-use goes into the at-risk set (red), and the number of addresses signed 2+ times is
 * persisted so the audit card can show it amber after a restart. No node, network or signing.
 */
public class AuditSeverityTest {
    private static final String PK1 = "0x3A985DA74FE225B2045C172D6BD390BD855F086E3E9D525B46BFE24511431532";
    private static final String PK2 = "0xA7FFC6F8BF1ED76651C14756A061D662F580FF4DE43B49FA82D80A4B80F8434A";

    private static Cfg runAudit(List<KeyAudit.Usage> usage, List<KeyAudit.Reuse> reuse) throws Exception {
        final Node node = mock(Node.class);
        final Cfg cfg = mock(Cfg.class);
        when(cfg.get(anyString(), any())).thenAnswer(i -> i.getArgument(1));
        when(node.cmd("keys action:list")).thenReturn(new JSONObject()
                .put("status", true)
                .put("response", new JSONObject().put("keys", new org.json.JSONArray()
                        .put(new JSONObject().put("publickey", PK1).put("uses", 10).put("maxuses", 262144).put("size", 64).put("depth", 3))
                        .put(new JSONObject().put("publickey", PK2).put("uses", 10).put("maxuses", 262144).put("size", 64).put("depth", 3)))));
        final AuditRunner runner = new AuditRunner(node, cfg, null, Runnable::run);
        final AuditApi api = mock(AuditApi.class);
        doAnswer(i -> { ((AuditApi.Cb) i.getArgument(2)).onResult(usage, reuse, 100); return null; })
                .when(api).audit(anyList(), anyList(), any());
        final Field f = AuditRunner.class.getDeclaredField("api");
        f.setAccessible(true);
        f.set(runner, api);
        final KeyAudit.Result[] out = new KeyAudit.Result[1];
        runner.run(new AuditRunner.Cb() {
            @Override public void onDone(KeyAudit.Result result, long tip) { out[0] = result; }
            @Override public void onError(String message) { fail(message); }
        });
        assertNotNull(out[0]);
        return cfg;
    }

    private static String hex(String pk) { return MinimaAddress.fromPublicKey(pk).hex; }

    @Test public void twoSignaturesArePersistedForTheAmberVerdict() throws Exception {
        final Cfg cfg = runAudit(
                Arrays.asList(new KeyAudit.Usage(PK1, hex(PK1), 2, 2), new KeyAudit.Usage(PK2, hex(PK2), 1, 1)),
                Arrays.asList(new KeyAudit.Reuse(hex(PK1), false, 0), new KeyAudit.Reuse(hex(PK2), false, 0)));
        verify(cfg).set(Cfg.AUDIT_MULTI, "1");
        verify(cfg).set(Cfg.ATRISK_ADDRS, "[]");
    }

    @Test public void reusedOnceIsAtRiskAndNotCountedAsMultiSigned() throws Exception {
        final Cfg cfg = runAudit(
                Arrays.asList(new KeyAudit.Usage(PK1, hex(PK1), 3, 3), new KeyAudit.Usage(PK2, hex(PK2), 0, 0)),
                Arrays.asList(new KeyAudit.Reuse(hex(PK1), true, 1), new KeyAudit.Reuse(hex(PK2), false, 0)));
        verify(cfg).set(Cfg.AUDIT_MULTI, "0");
        verify(cfg).set(eq(Cfg.ATRISK_ADDRS), contains(hex(PK1)));
    }
}
