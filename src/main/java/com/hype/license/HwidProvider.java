package com.hype.license;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Computes a deterministic SHA-256 hardware fingerprint for this machine.
 */
public final class HwidProvider {
    private static volatile String cachedHwid;

    private HwidProvider() {}

    public static String getHwid() {
        if (cachedHwid != null) {
            return cachedHwid;
        }
        String raw = collectRawIdentifiers();
        cachedHwid = sha256Hex(raw).toUpperCase(Locale.ROOT);
        return cachedHwid;
    }

    public static String getShortHwid() {
        String full = getHwid();
        return full.length() > 16 ? full.substring(0, 16) : full;
    }

    private static String collectRawIdentifiers() {
        StringBuilder sb = new StringBuilder();
        sb.append(System.getProperty("os.name", "")).append('|');
        sb.append(System.getProperty("os.arch", "")).append('|');
        sb.append(Runtime.getRuntime().availableProcessors()).append('|');

        String machineGuid = readWindowsMachineGuid();
        if (!machineGuid.isEmpty()) {
            sb.append("MG:").append(machineGuid).append('|');
        } else {
            String linuxId = readLinuxMachineId();
            if (!linuxId.isEmpty()) {
                sb.append("LID:").append(linuxId).append('|');
            }
        }
        String comp = System.getenv("COMPUTERNAME");
        if (comp == null || comp.isBlank()) {
            comp = System.getenv("HOSTNAME");
        }
        if (comp != null && !comp.isBlank()) {
            sb.append("HN:").append(comp.trim()).append('|');
        }
        String user = System.getProperty("user.name", "");
        if (!user.isBlank()) {
            sb.append("UN:").append(user);
        }
        return sb.toString();
    }

    private static String readWindowsMachineGuid() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (!os.contains("win")) {
            return "";
        }
        Process p = null;
        try {
            p = new ProcessBuilder(
                "reg", "query",
                "HKLM\\SOFTWARE\\Microsoft\\Cryptography",
                "/v", "MachineGuid"
            ).redirectErrorStream(true).start();
            String guid = "";
            try (BufferedReader br = new BufferedReader(new InputStreamReader(p.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) {
                    if (line.contains("MachineGuid")) {
                        String[] parts = line.trim().split("\\s+");
                        if (parts.length > 0) {
                            guid = parts[parts.length - 1].trim();
                            break;
                        }
                    }
                }
            }
            if (!p.waitFor(2, TimeUnit.SECONDS)) {
                p.destroyForcibly();
            }
            return guid;
        } catch (Exception ignored) {
        } finally {
            if (p != null && p.isAlive()) {
                p.destroyForcibly();
            }
        }
        return "";
    }

    private static String readLinuxMachineId() {
        try {
            Path p = Path.of("/etc/machine-id");
            if (Files.isReadable(p)) {
                String id = Files.readString(p, StandardCharsets.UTF_8).trim();
                if (!id.isEmpty()) return id;
            }
        } catch (Exception ignored) {
        }
        return "";
    }

    private static String sha256Hex(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
