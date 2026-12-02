package com.hype.license;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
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
    private static volatile long lastPeriodicVerifyMs = 0L;
    private static final long PERIODIC_VERIFY_INTERVAL_MS = 15L * 60_000L;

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
        if (state != LicenseState.VALID && state != LicenseState.VALID_OFFLINE) {
            return false;
        }
        LicensePayload p = currentPayload;
        if (p != null && p.expiresAt != null && Instant.now().getEpochSecond() > p.expiresAt) {
            statusErrorKey = "EXPIRED";
            state = LicenseState.UNLICENSED;
            return false;
        }
        return true;
    }

    public static boolean isAdmin() {
        return isActivated() && currentPayload != null && currentPayload.isAdmin;
    }

    public static void tickPeriodicVerify() {
        if (!isActivated()) return;
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastPeriodicVerifyMs < PERIODIC_VERIFY_INTERVAL_MS) return;
        lastPeriodicVerifyMs = nowMs;
        StoredLicense stored = currentLicense;
        if (stored == null || stored.code == null || stored.code.isBlank()) return;
        CompletableFuture.runAsync(() -> verifyStoredQuiet(stored));
    }

    private static void verifyStoredQuiet(StoredLicense stored) {
        String hwid = HwidProvider.getHwid();
        String url = ConfigManager.get().config().system.licenseServerUrl;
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
            } else {
                statusErrorKey = "INVALID_SIGNATURE";
                state = LicenseState.UNLICENSED;
            }
        } else if (!res.networkError) {
            statusErrorKey = res.errorCode;
            state = LicenseState.UNLICENSED;
        }
    }

    public static String formatPlanLabel(boolean isTr) {
        LicensePayload p = currentPayload;
        if (p == null) return "-";
        String raw = p.plan == null ? "standard" : p.plan.toLowerCase(Locale.ROOT);
        if (p.isTrial || "trial".equals(raw)) return isTr ? "Deneme (Trial)" : "Trial";
        return switch (raw) {
            case "owner" -> isTr ? "Yönetici (Owner)" : "Owner";
            case "weekly" -> isTr ? "Haftalık" : "Weekly";
            case "monthly" -> isTr ? "Aylık" : "Monthly";
            case "quarterly" -> isTr ? "3 Aylık" : "Quarterly";
            case "yearly" -> isTr ? "Yıllık" : "Yearly";
            case "lifetime" -> isTr ? "Süresiz" : "Lifetime";
            case "timed" -> isTr ? "Süreli" : "Timed";
            default -> p.plan;
        };
    }

    public static String formatRemainingTime(boolean isTr) {
        LicensePayload p = currentPayload;
        if (p == null || p.expiresAt == null) return isTr ? "Süresiz" : "Lifetime";
        long rem = Math.max(0L, p.expiresAt - Instant.now().getEpochSecond());
        if (rem == 0L) return isTr ? "Süresi Doldu" : "Expired";
        long days = rem / 86400L;
        long hrs = (rem % 86400L) / 3600L;
        long mins = (rem % 3600L) / 60L;
        if (days > 0) return days + (isTr ? "g " : "d ") + hrs + (isTr ? "sa" : "h");
        if (hrs > 0) return hrs + (isTr ? "sa " : "h ") + mins + (isTr ? "dk" : "m");
        return Math.max(1L, mins) + (isTr ? "dk" : "m");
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
                    statusErrorKey = "INVALID_SIGNATURE";
                    state = LicenseState.UNLICENSED;
                    return;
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

    public record AdminStats(int total, int active, int unbound, int revoked, int expired, int trials) {}

    public record AdminLicenseRow(
        String code,
        String status,
        String plan,
        boolean isTrial,
        boolean isAdmin,
        int maxDevices,
        int usedDevices,
        Long durationSec,
        Long expiresAt,
        Long remainingSec,
        String note,
        long createdAt
    ) {}

    public record AdminApiResult<T>(boolean ok, T data, String errorCode) {
        public static <T> AdminApiResult<T> ok(T data) {
            return new AdminApiResult<>(true, data, "");
        }

        public static <T> AdminApiResult<T> fail(String error) {
            return new AdminApiResult<>(false, null, error);
        }
    }

    public static String translateErrorCode(String errCode) {
        if (errCode == null || errCode.isBlank()) return HypeText.tr("Bilinmeyen hata", "Unknown error");
        String mapped = HypeText.get("license.err." + errCode);
        return mapped.equals("license.err." + errCode) ? errCode : mapped;
    }

    public static String formatDurationCompact(Long sec, boolean isTr) {
        if (sec == null) return isTr ? "Süresiz" : "Lifetime";
        long s = Math.max(0L, sec);
        if (s == 0L) return "0dk";
        long d = s / 86400L;
        long h = (s % 86400L) / 3600L;
        long m = (s % 3600L) / 60L;
        if (d > 0) return d + (isTr ? "g" : "d") + (h > 0 ? " " + h + (isTr ? "sa" : "h") : "");
        if (h > 0) return h + (isTr ? "sa" : "h") + (m > 0 ? " " + m + (isTr ? "dk" : "m") : "");
        return Math.max(1L, m) + (isTr ? "dk" : "m");
    }

    public static CompletableFuture<AdminApiResult<AdminStats>> adminStatsAsync() {
        return CompletableFuture.supplyAsync(() -> {
            JsonObject raw = postAdminJson("/api/v1/admin/stats", new JsonObject());
            if (!isJsonOk(raw)) {
                return AdminApiResult.fail(extractJsonError(raw));
            }
            AdminStats stats = new AdminStats(
                getInt(raw, "total", 0),
                getInt(raw, "active", 0),
                getInt(raw, "unbound", 0),
                getInt(raw, "revoked", 0),
                getInt(raw, "expired", 0),
                getInt(raw, "trials", 0)
            );
            return AdminApiResult.ok(stats);
        });
    }

    public static CompletableFuture<AdminApiResult<List<AdminLicenseRow>>> adminListAsync(String statusFilter, int limit) {
        return CompletableFuture.supplyAsync(() -> {
            JsonObject body = new JsonObject();
            if (statusFilter != null && !statusFilter.isBlank()) {
                body.addProperty("status", statusFilter);
            }
            body.addProperty("limit", Math.max(1, Math.min(100, limit)));
            JsonObject raw = postAdminJson("/api/v1/admin/list", body);
            if (!isJsonOk(raw)) {
                return AdminApiResult.fail(extractJsonError(raw));
            }
            List<AdminLicenseRow> list = new ArrayList<>();
            JsonArray arr = raw.has("licenses") && raw.get("licenses").isJsonArray() ? raw.getAsJsonArray("licenses") : null;
            if (arr != null) {
                for (JsonElement el : arr) {
                    if (!el.isJsonObject()) continue;
                    JsonObject o = el.getAsJsonObject();
                    list.add(new AdminLicenseRow(
                        getStr(o, "code", ""),
                        getStr(o, "status", "UNBOUND"),
                        getStr(o, "plan", "standard"),
                        getBool(o, "isTrial"),
                        getBool(o, "isAdmin"),
                        getInt(o, "maxDevices", 1),
                        getInt(o, "usedDevices", 0),
                        getNullableLong(o, "durationSec"),
                        getNullableLong(o, "expiresAt"),
                        getNullableLong(o, "remainingSec"),
                        getStr(o, "note", ""),
                        getLong(o, "createdAt", 0L)
                    ));
                }
            }
            return AdminApiResult.ok(list);
        });
    }

    public static CompletableFuture<AdminApiResult<List<String>>> adminCreateAsync(JsonObject params) {
        return CompletableFuture.supplyAsync(() -> {
            JsonObject raw = postAdminJson("/api/v1/admin/create", params != null ? params.deepCopy() : new JsonObject());
            if (!isJsonOk(raw)) {
                return AdminApiResult.fail(extractJsonError(raw));
            }
            List<String> codes = new ArrayList<>();
            JsonArray arr = raw.has("codes") && raw.get("codes").isJsonArray() ? raw.getAsJsonArray("codes") : null;
            if (arr != null) {
                for (JsonElement el : arr) {
                    codes.add(el.getAsString());
                }
            }
            return AdminApiResult.ok(codes);
        });
    }

    public static CompletableFuture<AdminApiResult<String>> adminManageAsync(String op, String targetCode, int addDays, int addHours) {
        return CompletableFuture.supplyAsync(() -> {
            JsonObject body = new JsonObject();
            body.addProperty("op", op);
            body.addProperty("targetCode", targetCode);
            if (addDays > 0) body.addProperty("days", addDays);
            if (addHours > 0) body.addProperty("hours", addHours);
            JsonObject raw = postAdminJson("/api/v1/admin/manage", body);
            if (!isJsonOk(raw)) {
                return AdminApiResult.fail(extractJsonError(raw));
            }
            return AdminApiResult.ok(targetCode);
        });
    }

    private static JsonObject postAdminJson(String path, JsonObject reqBody) {
        if (!isAdmin() || currentLicense == null || currentLicense.code == null || currentLicense.code.isBlank()) {
            JsonObject denied = new JsonObject();
            denied.addProperty("ok", false);
            denied.addProperty("error", "UNAUTHORIZED_ADMIN");
            return denied;
        }
        try {
            String baseUrl = ConfigManager.get().config().system.licenseServerUrl;
            String cleanBase = (baseUrl == null || baseUrl.isBlank()) ? "https://hype.iloveteto.com" : baseUrl.replaceAll("/+$", "");
            reqBody.addProperty("code", currentLicense.code.trim().toUpperCase(Locale.ROOT));
            reqBody.addProperty("hwid", HwidProvider.getHwid());

            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(cleanBase + path))
                .timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json")
                .header("User-Agent", "hype-mod/" + HypeMod.MOD_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(reqBody.toString(), StandardCharsets.UTF_8))
                .build();

            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            JsonObject parsed = GSON.fromJson(resp.body(), JsonObject.class);
            if (parsed == null) {
                parsed = new JsonObject();
                parsed.addProperty("ok", false);
                parsed.addProperty("error", "HTTP_" + resp.statusCode());
            }
            return parsed;
        } catch (Exception e) {
            JsonObject net = new JsonObject();
            net.addProperty("ok", false);
            net.addProperty("error", "NETWORK");
            return net;
        }
    }

    private static boolean isJsonOk(JsonObject o) {
        return o != null && o.has("ok") && o.get("ok").getAsBoolean();
    }

    private static String extractJsonError(JsonObject o) {
        return (o != null && o.has("error") && !o.get("error").isJsonNull()) ? o.get("error").getAsString() : "UNKNOWN";
    }

    private static String getStr(JsonObject o, String key, String def) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsString() : def;
    }

    private static int getInt(JsonObject o, String key, int def) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsInt() : def;
    }

    private static long getLong(JsonObject o, String key, long def) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsLong() : def;
    }

    private static Long getNullableLong(JsonObject o, String key) {
        return (o.has(key) && !o.get(key).isJsonNull()) ? o.get(key).getAsLong() : null;
    }

    private static boolean getBool(JsonObject o, String key) {
        return o.has(key) && !o.get(key).isJsonNull() && o.get(key).getAsBoolean();
    }
}
