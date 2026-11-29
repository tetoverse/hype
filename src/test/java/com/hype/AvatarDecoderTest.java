package com.hype;

import com.hype.client.avatar.AvatarTextureCache;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;

class AvatarDecoderTest {
    // Valid 1x1 RGBA lossless WebP (RIFF/WEBP/VP8L)
    private static final byte[] MINIMAL_1X1_WEBP = Base64.getDecoder().decode(
        "UklGRh4AAABXRUJQVlA4TBEAAAAvAAAAAAfQ//73v/+BiOh/AAA="
    );

    @Test
    void decodesPngAndWebpBytesWithTwelveMonkeysSpi() throws Exception {
        // 1. PNG decode
        BufferedImage src = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        src.setRGB(0, 0, 0xFFC94040);
        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(src, "png", pngOut));
        BufferedImage decodedPng = AvatarTextureCache.decodeImageBytes(pngOut.toByteArray());
        assertNotNull(decodedPng);
        assertEquals(8, decodedPng.getWidth());

        // 2. WebP decode (TikTok CDN serves .webp avatars)
        BufferedImage decodedWebp = AvatarTextureCache.decodeImageBytes(MINIMAL_1X1_WEBP);
        assertNotNull(decodedWebp, "TwelveMonkeys WebP ImageIO reader must decode WebP bytes");
        assertEquals(1, decodedWebp.getWidth());
        assertEquals(1, decodedWebp.getHeight());
    }
}
