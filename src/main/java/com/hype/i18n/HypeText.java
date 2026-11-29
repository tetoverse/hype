package com.hype.i18n;

import java.util.Map;

/**
 * Runtime bilingual string helper for hype (Turkish default + English).
 * Switches immediately when config.system.language changes without restarting Minecraft.
 */
public final class HypeText {
    private static volatile String activeLanguage = "tr";

    private static final Map<String, String> TR = Map.ofEntries(
        Map.entry("brand", "hype"),
        Map.entry("settings.button", "hype settings"),
        Map.entry("tab.connection", "Bağlantı"),
        Map.entry("tab.rules", "Kurallar"),
        Map.entry("tab.pit", "Çukur & TNT"),
        Map.entry("tab.parkour", "Parkur"),
        Map.entry("tab.hud", "HUD & Görünüm"),
        Map.entry("tab.system", "Sistem"),
        Map.entry("license.title", "hype — Aktivasyon"),
        Map.entry("license.subtitle", "Devam etmek için lisans anahtarınızı girin."),
        Map.entry("license.placeholder", "HYPE-XXXX-XXXX-XXXX"),
        Map.entry("license.activate", "Doğrula"),
        Map.entry("license.quit", "Oyundan Çık"),
        Map.entry("license.checking", "Doğrulanıyor..."),
        Map.entry("license.copy_hwid", "HWID Kopyala"),
        Map.entry("license.copied", "HWID kopyalandı"),
        Map.entry("license.err.INVALID_CODE", "Geçersiz aktivasyon kodu."),
        Map.entry("license.err.REVOKED", "Bu lisans kodu iptal edilmiş."),
        Map.entry("license.err.EXPIRED", "Bu lisans kodunun süresi dolmuş."),
        Map.entry("license.err.HWID_MISMATCH", "Bu kod başka bir cihaza bağlı."),
        Map.entry("license.err.NOT_ACTIVATED", "Kod bu cihazda aktive edilmemiş."),
        Map.entry("license.err.OFFLINE_EXPIRED", "24 saatlik çevrimdışı süre doldu, internet gerekli."),
        Map.entry("license.err.RATE_LIMITED", "Çok fazla deneme. 1 dakika sonra tekrar deneyin."),
        Map.entry("license.err.NETWORK", "Sunucuya ulaşılamadı."),
        Map.entry("license.err.INVALID_SIGNATURE", "Lisans imzası doğrulanamadı."),
        Map.entry("license.err.BAD_REQUEST", "Geçersiz istek formatı."),
        Map.entry("status.connected", "CANLI"),
        Map.entry("status.connecting", "BAĞLANIYOR"),
        Map.entry("status.disconnected", "BAĞLI DEĞİL"),
        Map.entry("common.save", "Kaydet"),
        Map.entry("common.close", "Kapat"),
        Map.entry("common.add", "Ekle"),
        Map.entry("common.edit", "Düzenle"),
        Map.entry("common.copy", "Kopyala"),
        Map.entry("common.delete", "Sil"),
        Map.entry("common.reset", "Sıfırla"),
        Map.entry("common.enabled", "Açık"),
        Map.entry("common.disabled", "Kapalı")
    );

    private static final Map<String, String> EN = Map.ofEntries(
        Map.entry("brand", "hype"),
        Map.entry("settings.button", "hype settings"),
        Map.entry("tab.connection", "Connection"),
        Map.entry("tab.rules", "Rules"),
        Map.entry("tab.pit", "Pit & TNT"),
        Map.entry("tab.parkour", "Parkour"),
        Map.entry("tab.hud", "HUD & Visuals"),
        Map.entry("tab.system", "System"),
        Map.entry("license.title", "hype — Activation"),
        Map.entry("license.subtitle", "Enter your license key to continue."),
        Map.entry("license.placeholder", "HYPE-XXXX-XXXX-XXXX"),
        Map.entry("license.activate", "Activate"),
        Map.entry("license.quit", "Quit Game"),
        Map.entry("license.checking", "Verifying..."),
        Map.entry("license.copy_hwid", "Copy HWID"),
        Map.entry("license.copied", "HWID copied"),
        Map.entry("license.err.INVALID_CODE", "Invalid activation code."),
        Map.entry("license.err.REVOKED", "This license code has been revoked."),
        Map.entry("license.err.EXPIRED", "This license code has expired."),
        Map.entry("license.err.HWID_MISMATCH", "This code is bound to another device."),
        Map.entry("license.err.NOT_ACTIVATED", "Code is not activated on this device."),
        Map.entry("license.err.OFFLINE_EXPIRED", "24h offline grace expired, internet required."),
        Map.entry("license.err.RATE_LIMITED", "Too many requests. Please wait 1 minute."),
        Map.entry("license.err.NETWORK", "Could not reach license server."),
        Map.entry("license.err.INVALID_SIGNATURE", "License signature verification failed."),
        Map.entry("license.err.BAD_REQUEST", "Invalid activation request."),
        Map.entry("status.connected", "LIVE"),
        Map.entry("status.connecting", "CONNECTING"),
        Map.entry("status.disconnected", "OFFLINE"),
        Map.entry("common.save", "Save"),
        Map.entry("common.close", "Close"),
        Map.entry("common.add", "Add"),
        Map.entry("common.edit", "Edit"),
        Map.entry("common.copy", "Copy"),
        Map.entry("common.delete", "Delete"),
        Map.entry("common.reset", "Reset"),
        Map.entry("common.enabled", "On"),
        Map.entry("common.disabled", "Off")
    );

    private HypeText() {}

    public static void setLanguage(String lang) {
        if ("en".equalsIgnoreCase(lang)) {
            activeLanguage = "en";
        } else {
            activeLanguage = "tr";
        }
    }

    public static String getLanguage() {
        return activeLanguage;
    }

    public static boolean isTurkish() {
        return !"en".equals(activeLanguage);
    }

    public static String tr(String trText, String enText) {
        return isTurkish() ? trText : enText;
    }

    public static String get(String key) {
        Map<String, String> map = isTurkish() ? TR : EN;
        return map.getOrDefault(key, key);
    }
}
