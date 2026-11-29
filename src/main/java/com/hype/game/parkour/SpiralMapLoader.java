package com.hype.game.parkour;

import com.hype.config.HypeConfig;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Loads the embedded Spiral Parkour Challenge .hmap.gz binary asset.
 */
public final class SpiralMapLoader {
    public static final String EMBEDDED_RESOURCE = "/data/hype/maps/spiral_parkour.hmap.gz";

    public record SignData(int x, int y, int z, List<String> lines) {}

    public record SpiralMapData(
        int minX, int minY, int minZ,
        int sizeX, int sizeY, int sizeZ,
        HypeConfig.Pos3 spawn,
        HypeConfig.Pos3 finish,
        int fallY,
        List<HypeConfig.Pos3> checkpoints,
        List<String> palette,
        int[] blockDx,
        int[] blockDy,
        int[] blockDz,
        int[] blockPaletteIdx,
        List<SignData> signs
    ) {
        public int blockCount() {
            return blockPaletteIdx.length;
        }
    }

    private SpiralMapLoader() {}

    public static SpiralMapData loadEmbedded() throws IOException {
        try (InputStream is = SpiralMapLoader.class.getResourceAsStream(EMBEDDED_RESOURCE)) {
            if (is == null) {
                throw new IOException("Missing embedded map resource: " + EMBEDDED_RESOURCE);
            }
            return load(is);
        }
    }

    public static SpiralMapData load(InputStream rawStream) throws IOException {
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(rawStream)))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!"HMAP".equals(new String(magic, StandardCharsets.US_ASCII))) {
                throw new IOException("Invalid HMAP header");
            }
            int version = in.readUnsignedShort();
            if (version != 1) {
                throw new IOException("Unsupported HMAP version: " + version);
            }

            int minX = in.readInt();
            int minY = in.readInt();
            int minZ = in.readInt();
            int sizeX = in.readInt();
            int sizeY = in.readInt();
            int sizeZ = in.readInt();

            HypeConfig.Pos3 spawn = new HypeConfig.Pos3(in.readInt(), in.readInt(), in.readInt());
            HypeConfig.Pos3 finish = new HypeConfig.Pos3(in.readInt(), in.readInt(), in.readInt());
            int fallY = in.readInt();

            int cpCount = in.readUnsignedShort();
            List<HypeConfig.Pos3> checkpoints = new ArrayList<>(cpCount);
            for (int i = 0; i < cpCount; i++) {
                checkpoints.add(new HypeConfig.Pos3(in.readInt(), in.readInt(), in.readInt()));
            }

            int palCount = in.readUnsignedShort();
            List<String> palette = new ArrayList<>(palCount);
            for (int i = 0; i < palCount; i++) {
                int len = in.readUnsignedShort();
                byte[] bytes = new byte[len];
                in.readFully(bytes);
                palette.add(new String(bytes, StandardCharsets.UTF_8));
            }

            int blockCount = in.readInt();
            int[] dx = new int[blockCount];
            int[] dy = new int[blockCount];
            int[] dz = new int[blockCount];
            int[] palIdx = new int[blockCount];
            for (int i = 0; i < blockCount; i++) {
                dx[i] = in.readUnsignedByte();
                dy[i] = in.readUnsignedShort();
                dz[i] = in.readUnsignedByte();
                palIdx[i] = in.readUnsignedShort();
            }

            int signCount = in.readUnsignedShort();
            List<SignData> signs = new ArrayList<>(signCount);
            for (int i = 0; i < signCount; i++) {
                int sx = in.readInt();
                int sy = in.readInt();
                int sz = in.readInt();
                int lineCount = in.readUnsignedByte();
                List<String> lines = new ArrayList<>(lineCount);
                for (int j = 0; j < lineCount; j++) {
                    int len = in.readUnsignedShort();
                    byte[] bytes = new byte[len];
                    in.readFully(bytes);
                    lines.add(new String(bytes, StandardCharsets.UTF_8));
                }
                signs.add(new SignData(sx, sy, sz, lines));
            }

            return new SpiralMapData(
                minX, minY, minZ, sizeX, sizeY, sizeZ,
                spawn, finish, fallY, checkpoints, palette,
                dx, dy, dz, palIdx, signs
            );
        }
    }
}
