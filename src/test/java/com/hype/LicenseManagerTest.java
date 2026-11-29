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
    }
}
