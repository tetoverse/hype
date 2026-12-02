package com.hype;

import com.hype.license.LicenseManager;
import com.hype.license.LicensePayload;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class LicenseManagerTest {

    @Test
    void verifiesValidEd25519TokenAndRejectsTamperWrongHwidAndExpiry() throws Exception {
        KeyPairGenerator kpg = KeyPairGenerator.getInstance("Ed25519");
        KeyPair kp = kpg.generateKeyPair();
        String pubB64 = Base64.getEncoder().encodeToString(kp.getPublic().getEncoded());

        long now = 1_700_000_000L;
        String payloadJson = String.format(
            "{\"code\":\"HYPE-TEST-1234-ABCD\",\"hwid\":\"HWID-ABC-123\",\"plan\":\"standard\",\"issuedAt\":%d,\"verifiedUntil\":%d,\"expiresAt\":null}",
            now, now + 86400L
        );
        byte[] payloadBytes = payloadJson.getBytes(StandardCharsets.UTF_8);
        Signature signer = Signature.getInstance("Ed25519");
        signer.initSign(kp.getPrivate());
        signer.update(payloadBytes);
        String sigB64 = Base64.getEncoder().encodeToString(signer.sign());
        String payB64 = Base64.getEncoder().encodeToString(payloadBytes);

        // Valid within 24h
        LicensePayload ok = LicenseManager.verifyAndDecode(payB64, sigB64, pubB64, "HWID-ABC-123", now + 3600L);
        assertNotNull(ok);
        assertEquals("HYPE-TEST-1234-ABCD", ok.code);

        // Wrong HWID
        assertNull(LicenseManager.verifyAndDecode(payB64, sigB64, pubB64, "OTHER-HWID", now + 3600L));

        // Expired 24h offline grace
        assertNull(LicenseManager.verifyAndDecode(payB64, sigB64, pubB64, "HWID-ABC-123", now + 86401L));

        // Tampered payload
        String tamperedPay = Base64.getEncoder().encodeToString(
            payloadJson.replace("standard", "pro").getBytes(StandardCharsets.UTF_8)
        );
        assertNull(LicenseManager.verifyAndDecode(tamperedPay, sigB64, pubB64, "HWID-ABC-123", now + 10L));

        // Timed trial payload expiration & device slot parsing
        String trialJson = String.format(
            "{\"code\":\"TRL-1111-2222-3333\",\"hwid\":\"HWID-TRIAL-1\",\"plan\":\"trial\",\"isTrial\":true,\"issuedAt\":%d,\"activatedAt\":%d,\"verifiedUntil\":%d,\"expiresAt\":%d,\"maxDevices\":2,\"usedDevices\":1}",
            now, now, now + 7200L, now + 7200L
        );
        byte[] tBytes = trialJson.getBytes(StandardCharsets.UTF_8);
        signer.initSign(kp.getPrivate());
        signer.update(tBytes);
        String tSig = Base64.getEncoder().encodeToString(signer.sign());
        String tPay = Base64.getEncoder().encodeToString(tBytes);

        LicensePayload trialOk = LicenseManager.verifyAndDecode(tPay, tSig, pubB64, "HWID-TRIAL-1", now + 3600L);
        assertNotNull(trialOk);
        assertTrue(trialOk.isTrial);
        assertFalse(trialOk.isAdmin);
        assertEquals(2, trialOk.maxDevices);
        assertEquals(1, trialOk.usedDevices);
        assertNull(LicenseManager.verifyAndDecode(tPay, tSig, pubB64, "HWID-TRIAL-1", now + 7201L));

        // Signed owner/admin payload & tamper escalation guard
        String ownerJson = String.format(
            "{\"code\":\"OWN-9999-8888-7777\",\"hwid\":\"HWID-OWNER-1\",\"plan\":\"owner\",\"isTrial\":false,\"isAdmin\":true,\"issuedAt\":%d,\"activatedAt\":%d,\"verifiedUntil\":%d,\"expiresAt\":null}",
            now, now, now + 86400L
        );
        byte[] oBytes = ownerJson.getBytes(StandardCharsets.UTF_8);
        signer.initSign(kp.getPrivate());
        signer.update(oBytes);
        String oSig = Base64.getEncoder().encodeToString(signer.sign());
        String oPay = Base64.getEncoder().encodeToString(oBytes);

        LicensePayload ownerOk = LicenseManager.verifyAndDecode(oPay, oSig, pubB64, "HWID-OWNER-1", now + 10L);
        assertNotNull(ownerOk);
        assertTrue(ownerOk.isAdmin);
        assertEquals("owner", ownerOk.plan);

        // Tampering trial token to claim isAdmin=true MUST fail signature verification
        String tamperedAdmin = Base64.getEncoder().encodeToString(
            trialJson.replace("\"isTrial\":true", "\"isTrial\":true,\"isAdmin\":true").getBytes(StandardCharsets.UTF_8)
        );
        assertNull(LicenseManager.verifyAndDecode(tamperedAdmin, tSig, pubB64, "HWID-TRIAL-1", now + 10L));
    }
}
