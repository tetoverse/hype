package com.hype.client.avatar;

import com.hype.HypeMod;
import com.hype.config.ConfigManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import javax.imageio.spi.IIORegistry;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Downloads, decodes (PNG/JPEG/WebP via TwelveMonkeys), scales, and caches
 * TikTok viewer profile photos as Minecraft NativeImageBackedTextures.
 * Also supports procedural flat-color + initial textures for `sim://<name>`.
 */
public final class AvatarTextureCache {
    public static final Identifier DEFAULT_TEXTURE = Identifier.of(HypeMod.MOD_ID, "textures/block/avatar_default.png");
    private static final int MAX_CACHED_TEXTURES = 256;
    private static final int MAX_AVATAR_BYTES = 2 * 1024 * 1024;
    private static final long FAILURE_COOLDOWN_MS = 60_000L;

    static {
        try {
            IIORegistry.getDefaultInstance().registerServiceProvider(
                new com.twelvemonkeys.imageio.plugins.webp.WebPImageReaderSpi()
            );
        } catch (Throwable ignored) {
        }
        ImageIO.scanForPlugins();
    }

    private static final HttpClient HTTP = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(5))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    private static final ExecutorService DOWNLOADER = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "hype-avatar-loader");
        t.setDaemon(true);
        return t;
    });

    private static final Map<String, Identifier> CACHE = new LinkedHashMap<>(64, 0.75f, true);
    private static final Set<String> IN_FLIGHT = ConcurrentHashMap.newKeySet();
    private static final Map<String, Long> FAILED_UNTIL = new ConcurrentHashMap<>();
    private static final AtomicLong CACHE_GENERATION = new AtomicLong(0L);

    private AvatarTextureCache() {}

    public static synchronized Identifier getOrRequest(String url) {
        if (url == null || url.isBlank()) {
            return DEFAULT_TEXTURE;
        }
        Identifier existing = CACHE.get(url);
        if (existing != null) {
            return existing;
        }
        long now = System.currentTimeMillis();
        Long retryAfter = FAILED_UNTIL.get(url);
        if (retryAfter != null) {
            if (now < retryAfter) {
                return DEFAULT_TEXTURE;
            }
            FAILED_UNTIL.remove(url);
        }
        if (IN_FLIGHT.add(url)) {
            int res = Math.max(16, Math.min(256, ConfigManager.get().config().pit.avatarResolution));
            long requestGen = CACHE_GENERATION.get();
            DOWNLOADER.submit(() -> fetchAndUpload(url, res, requestGen));
        }
        return DEFAULT_TEXTURE;
    }

    public static BufferedImage decodeImageBytes(byte[] bytes) {
        if (bytes == null || bytes.length == 0) return null;
        try (ByteArrayInputStream bais = new ByteArrayInputStream(bytes)) {
            return ImageIO.read(bais);
        } catch (Exception e) {
            return null;
        }
    }

    private static void fetchAndUpload(String url, int size, long requestGen) {
        try {
            if (CACHE_GENERATION.get() != requestGen) {
                return;
            }
            BufferedImage img;
            if (url.startsWith("sim://")) {
                img = renderSimulatedAvatar(url.substring("sim://".length()), size);
            } else {
                img = downloadAndDecode(url);
            }
            if (CACHE_GENERATION.get() != requestGen) {
                return;
            }
            if (img == null) {
                synchronized (AvatarTextureCache.class) {
                    if (CACHE_GENERATION.get() == requestGen) {
                        FAILED_UNTIL.put(url, System.currentTimeMillis() + FAILURE_COOLDOWN_MS);
                        IN_FLIGHT.remove(url);
                    }
                }
                return;
            }
            NativeImage nativeImg = toNativeImage(img, size);
            String keyHash = shortHash(url);
            Identifier texId = Identifier.of(HypeMod.MOD_ID, "avatars/" + keyHash);

            MinecraftClient client = MinecraftClient.getInstance();
            if (client == null) {
                nativeImg.close();
                synchronized (AvatarTextureCache.class) {
                    if (CACHE_GENERATION.get() == requestGen) {
                        IN_FLIGHT.remove(url);
                    }
                }
                return;
            }
            client.execute(() -> {
                synchronized (AvatarTextureCache.class) {
                    if (CACHE_GENERATION.get() != requestGen) {
                        nativeImg.close();
                        return;
                    }
                    try {
                        NativeImageBackedTexture tex = new NativeImageBackedTexture(nativeImg);
                        client.getTextureManager().registerTexture(texId, tex);
                        putCache(url, texId);
                    } catch (Exception e) {
                        nativeImg.close();
                    } finally {
                        IN_FLIGHT.remove(url);
                    }
                }
            });
        } catch (Throwable e) {
            synchronized (AvatarTextureCache.class) {
                if (CACHE_GENERATION.get() == requestGen) {
                    FAILED_UNTIL.put(url, System.currentTimeMillis() + FAILURE_COOLDOWN_MS);
                    IN_FLIGHT.remove(url);
                }
            }
        }
    }

    private static synchronized void putCache(String url, Identifier texId) {
        CACHE.put(url, texId);
        if (CACHE.size() > MAX_CACHED_TEXTURES) {
            Iterator<Map.Entry<String, Identifier>> it = CACHE.entrySet().iterator();
            if (it.hasNext()) {
                Map.Entry<String, Identifier> oldest = it.next();
                it.remove();
                MinecraftClient mc = MinecraftClient.getInstance();
                if (mc != null) {
                    mc.getTextureManager().destroyTexture(oldest.getValue());
                }
            }
        }
    }

    public static void clearCache() {
        List<Identifier> toDestroy;
        synchronized (AvatarTextureCache.class) {
            CACHE_GENERATION.incrementAndGet();
            IN_FLIGHT.clear();
            FAILED_UNTIL.clear();
            toDestroy = new ArrayList<>(CACHE.values());
            CACHE.clear();
        }
        MinecraftClient client = MinecraftClient.getInstance();
        if (client != null && !toDestroy.isEmpty()) {
            client.execute(() -> {
                for (Identifier texId : toDestroy) {
                    client.getTextureManager().destroyTexture(texId);
                }
            });
        }
    }

    private static BufferedImage downloadAndDecode(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme();
            if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
                return null;
            }
            HttpRequest req = HttpRequest.newBuilder()
                .uri(uri)
                .timeout(Duration.ofSeconds(6))
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/128.0.0.0 Safari/537.36")
                .header("Accept", "image/webp,image/png,image/jpeg,image/*;q=0.8")
                .header("Referer", "https://www.tiktok.com/")
                .GET()
                .build();
            HttpResponse<InputStream> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofInputStream());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300 || resp.body() == null) {
                if (resp.body() != null) resp.body().close();
                HypeMod.LOGGER.warn("Avatar HTTP {} for {}", resp.statusCode(), url);
                return null;
            }
            byte[] data;
            try (InputStream in = resp.body(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = in.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_AVATAR_BYTES) {
                        return null;
                    }
                    out.write(buf, 0, n);
                }
                data = out.toByteArray();
            }
            return decodeImageBytes(data);
        } catch (Exception e) {
            return null;
        }
    }

    private static BufferedImage renderSimulatedAvatar(String name, int size) {
        String clean = (name == null || name.isBlank()) ? "?" : name.trim();
        int hash = clean.toLowerCase(Locale.ROOT).hashCode();
        int[][] palette = {
            {0x2F, 0x4E, 0x6E},
            {0x73, 0x34, 0x3E},
            {0x2E, 0x61, 0x49},
            {0x6A, 0x50, 0x30},
            {0x4D, 0x40, 0x6C},
            {0x38, 0x5B, 0x63}
        };
        int[] rgb = palette[Math.floorMod(hash, palette.length)];

        BufferedImage bi = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = bi.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(rgb[0], rgb[1], rgb[2]));
        g.fillRect(0, 0, size, size);

        // Sleek studio inner frame + top-left corner tick
        int inset = Math.max(2, size / 16);
        g.setColor(new Color(0x16, 0x16, 0x1B));
        g.drawRect(0, 0, size - 1, size - 1);
        g.setColor(new Color(0xFF, 0xFF, 0xFF, 38));
        g.drawRect(inset, inset, size - 1 - inset * 2, size - 1 - inset * 2);
        int tick = Math.max(4, size / 6);
        g.setColor(new Color(0xC9, 0x40, 0x40));
        g.fillRect(0, 0, tick, Math.max(2, inset / 2));
        g.fillRect(0, 0, Math.max(2, inset / 2), tick);

        try {
            String letter = clean.substring(0, 1).toUpperCase(Locale.ROOT);
            g.setFont(new Font("SansSerif", Font.BOLD, Math.max(12, Math.round(size * 0.54f))));
            FontMetrics fm = g.getFontMetrics();
            int tx = (size - fm.stringWidth(letter)) / 2;
            int ty = (size - fm.getHeight()) / 2 + fm.getAscent();
            int sh = Math.max(1, size / 32);
            g.setColor(new Color(0x10, 0x10, 0x14, 180));
            g.drawString(letter, tx + sh, ty + sh);
            g.setColor(new Color(0xF4, 0xF4, 0xF6));
            g.drawString(letter, tx, ty);
        } catch (Throwable ignored) {
        }
        g.dispose();
        return bi;
    }

    private static NativeImage toNativeImage(BufferedImage src, int size) {
        BufferedImage scaled = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = scaled.createGraphics();
        g.setColor(new Color(0x1B, 0x1B, 0x1F));
        g.fillRect(0, 0, size, size);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, size, size, null);
        g.dispose();

        NativeImage nativeImg = new NativeImage(NativeImage.Format.RGBA, size, size, false);
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                int argb = scaled.getRGB(x, y);
                int r = (argb >>> 16) & 0xFF;
                int gg = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                int abgr = (0xFF << 24) | (b << 16) | (gg << 8) | r;
                nativeImg.setColor(x, y, abgr);
            }
        }
        return nativeImg;
    }

    private static String shortHash(String input) {
        try {
            byte[] d = MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8; i++) {
                sb.append(String.format("%02x", d[i]));
            }
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(input.hashCode());
        }
    }
}
