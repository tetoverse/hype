package com.hype.license;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import com.hype.i18n.HypeText;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;

/**
 * Verifies hype licenses against hype-license API with Ed25519 signed 24-hour offline grace tokens.
 */
public final class LicenseManager {
    // Ed25519 SPKI DER public key corresponding to /opt/hype-license/keys/private.pem
    public static final String DEFAULT_PUBLIC_KEY_B64 = "MCowBQYDK2VwAyEA/Rcf1C9k5g6tbn91J7QbUvVZgPK/r+TDKT7eDUEYBDk=";

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .build();

    private static volatile LicenseState state = LicenseState.CHECKING;
    private static volatile String statusErrorKey = "";
    private static volatile StoredLicense currentLicense;
    private static volatile LicensePayload currentPayload;

    private LicenseManager() {}

    public enum LicenseState {
        CHECKING,
        VALID,
        VALID_OFFLINE,
        UNLICENSED
    }

    public static class StoredLicense {
        public String code = "";
        public String payloadB64 = "";
        public String signatureB64 = "";
    }

    public static boolean isActivated() {
        return state == LicenseState.VALID || state == LicenseState.VALID_OFFLINE;
    }

    public static LicenseState getState() {
        return state;
    }

    public static String getStatusErrorMessage() {
        if (statusErrorKey == null || statusErrorKey.isBlank()) return "";
        String mapped = HypeText.get("license.err." + statusErrorKey);
        return mapped.equals("license.err." + statusErrorKey) ? statusErrorKey : mapped;
    }

    public static String getMaskedCode() {
        if (currentLicense == null || currentLicense.code == null || currentLicense.code.isBlank()) return "-";
        String c = currentLicense.code.trim();
        if (c.length() <= 9) return c;
        return c.substring(0, 5) + "****-****-" + c.substring(c.length() - 4);
    }

    public static LicensePayload getCurrentPayload() {
        return currentPayload;
    }

    private static Path getLicensePath() {
        return ConfigManager.get().getBaseDir().resolve("license.json");
    }

    public static CompletableFuture<Void> startupCheckAsync() {
        state = LicenseState.CHECKING;
        statusErrorKey = "";
        return CompletableFuture.runAsync(() -> {
            StoredLicense stored = loadStored();
            if (stored == null || stored.code == null || stored.code.isBlank()) {
                state = LicenseState.UNLICENSED;
                return;
            }
            currentLicense = stored;
            String hwid = HwidProvider.getHwid();
            String url = ConfigManager.get().config().system.licenseServerUrl;
            try {
                ApiResult res = postJson(url, "/api/v1/verify", stored.code, hwid);
                if (res.ok) {
                    LicensePayload verified = verifyAndDecode(res.payloadB64, res.signatureB64, DEFAULT_PUBLIC_KEY_B64, hwid, Instant.now().getEpochSecond());
                    if (verified != null) {
                        stored.payloadB64 = res.payloadB64;
                        stored.signatureB64 = res.signatureB64;
                        saveStored(stored);
                        currentLicense = stored;
                        currentPayload = verified;
                        state = LicenseState.VALID;
                        statusErrorKey = "";
                        return;
                    }
                }
                if (res.networkError) {
                    tryOfflineGrace(stored, hwid);
                } else {
                    statusErrorKey = res.errorCode;
                    state = LicenseState.UNLICENSED;
                }
            } catch (Exception e) {
                HypeMod.LOGGER.warn("License startup verify error, checking offline grace", e);
                tryOfflineGrace(stored, hwid);
            }
        });
    }

    private static void tryOfflineGrace(StoredLicense stored, String hwid) {
        long now = Instant.now().getEpochSecond();
        LicensePayload payload = verifyAndDecode(stored.payloadB64, stored.signatureB64, DEFAULT_PUBLIC_KEY_B64, hwid, now);
        if (payload != null && now <= payload.verifiedUntil) {
            currentPayload = payload;
            state = LicenseState.VALID_OFFLINE;
            statusErrorKey = "";
            HypeMod.LOGGER.info("hype activated using signed offline token (valid until {})", payload.verifiedUntil);
        } else {
            statusErrorKey = (stored.payloadB64 != null && !stored.payloadB64.isBlank()) ? "OFFLINE_EXPIRED" : "NETWORK";
            state = LicenseState.UNLICENSED;
        }
    }

    public static CompletableFuture<Boolean> activateAsync(String rawCode) {
        String code = rawCode == null ? "" : rawCode.trim().toUpperCase(Locale.ROOT);
        if (code.isBlank()) {
            statusErrorKey = "INVALID_CODE";
            return CompletableFuture.completedFuture(false);
        }
        state = LicenseState.CHECKING;
        statusErrorKey = "";
        return CompletableFuture.supplyAsync(() -> {
            String hwid = HwidProvider.getHwid();
            String url = ConfigManager.get().config().system.licenseServerUrl;
            ApiResult res = postJson(url, "/api/v1/activate", code, hwid);
            if (!res.ok) {
                statusErrorKey = res.networkError ? "NETWORK" : res.errorCode;
                state = LicenseState.UNLICENSED;
                return false;
            }
            LicensePayload verified = verifyAndDecode(res.payloadB64, res.signatureB64, DEFAULT_PUBLIC_KEY_B64, hwid, Instant.now().getEpochSecond());
            if (verified == null) {
                statusErrorKey = "INVALID_SIGNATURE";
                state = LicenseState.UNLICENSED;
                return false;
            }
            StoredLicense stored = new StoredLicense();
            stored.code = code;
            stored.payloadB64 = res.payloadB64;
            stored.signatureB64 = res.signatureB64;
            saveStored(stored);
            currentLicense = stored;
            currentPayload = verified;
            state = LicenseState.VALID;
            statusErrorKey = "";
            return true;
        });
    }

    public static void clearLocalLicense() {
        currentLicense = null;
        currentPayload = null;
        state = LicenseState.UNLICENSED;
        statusErrorKey = "";
        try {
            Files.deleteIfExists(getLicensePath());
        } catch (Exception ignored) {
        }
    }

    /**
     * Verifies Ed25519 signature, HWID binding, and expiration against the provided epoch timestamp.
     * Exposed cleanly for unit tests as well as runtime checks.
     */
    public static LicensePayload verifyAndDecode(String payloadB64, String signatureB64, String publicKeyB64, String expectedHwid, long nowEpochSec) {
        if (payloadB64 == null || payloadB64.isBlank() || signatureB64 == null || signatureB64.isBlank()) {
            return null;
        }
        try {
            byte[] payloadBytes = Base64.getDecoder().decode(payloadB64);
            byte[] sigBytes = Base64.getDecoder().decode(signatureB64);
            byte[] pubBytes = Base64.getDecoder().decode(publicKeyB64);

            KeyFactory kf = KeyFactory.getInstance("Ed25519");
            PublicKey pub = kf.generatePublic(new X509EncodedKeySpec(pubBytes));
            Signature sig = Signature.getInstance("Ed25519");
            sig.initVerify(pub);
            sig.update(payloadBytes);
            if (!sig.verify(sigBytes)) {
                return null;
            }

            String json = new String(payloadBytes, StandardCharsets.UTF_8);
            LicensePayload payload = GSON.fromJson(json, LicensePayload.class);
            if (payload == null || payload.hwid == null || !payload.hwid.equals(expectedHwid)) {
                return null;
            }
            if (payload.expiresAt != null && nowEpochSec > payload.expiresAt) {
                return null;
            }
            if (nowEpochSec > payload.verifiedUntil) {
                return null;
            }
            return payload;
        } catch (Exception e) {
            return null;
        }
    }

    private static StoredLicense loadStored() {
        Path p = getLicensePath();
        if (!Files.exists(p)) return null;
        try {
            return GSON.fromJson(Files.readString(p, StandardCharsets.UTF_8), StoredLicense.class);
        } catch (Exception e) {
            return null;
        }
    }

    private static void saveStored(StoredLicense stored) {
        try {
            Path p = getLicensePath();
            Files.createDirectories(p.getParent());
            Files.writeString(p, GSON.toJson(stored), StandardCharsets.UTF_8);
        } catch (Exception e) {
            HypeMod.LOGGER.error("Failed saving license.json", e);
        }
    }

    private static ApiResult postJson(String baseUrl, String path, String code, String hwid) {
        try {
            String cleanBase = (baseUrl == null || baseUrl.isBlank()) ? "https://hype.iloveteto.com" : baseUrl.replaceAll("/+$", "");
            JsonObject reqBody = new JsonObject();
            reqBody.addProperty("code", code);
            reqBody.addProperty("hwid", hwid);
            reqBody.addProperty("modVersion", HypeMod.MOD_VERSION);

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(cleanBase + path))
                .timeout(Duration.ofSeconds(6))
                .header("Content-Type", "application/json")
                .header("User-Agent", "hype-mod/" + HypeMod.MOD_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(reqBody.toString(), StandardCharsets.UTF_8))
                .build();

            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonObject json = GSON.fromJson(resp.body(), JsonObject.class);
            if (resp.statusCode() == 200 && json != null && json.has("ok") && json.get("ok").getAsBoolean()) {
                return ApiResult.success(
                    json.get("payload").getAsString(),
                    json.get("signature").getAsString()
                );
            }
            String err = (json != null && json.has("error")) ? json.get("error").getAsString() : ("HTTP_" + resp.statusCode());
            boolean transientErr = resp.statusCode() >= 500;
            return ApiResult.fail(err, transientErr);
        } catch (Exception e) {
            return ApiResult.fail("NETWORK", true);
        }
    }

    private record ApiResult(boolean ok, String payloadB64, String signatureB64, String errorCode, boolean networkError) {
        static ApiResult success(String payload, String sig) {
            return new ApiResult(true, payload, sig, "", false);
        }

        static ApiResult fail(String err, boolean net) {
            return new ApiResult(false, "", "", err, net);
        }
    }
}
