package com.hype.client.ui;

import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lightweight, frame-rate independent 2D pixel-art particle engine for HUD and UI screens.
 * Renders strictly on integer pixel coordinates with crisp pixel shapes (sparks, stars, hearts, diamonds, confetti).
 */
public final class HypePixelParticles {
    public enum Shape {
        SPARK,
        STAR,
        DIAMOND,
        HEART,
        CONFETTI,
        RING
    }

    public static final class Particle {
        public double x;
        public double y;
        public double vx;
        public double vy;
        public double gravity;
        public double drag;
        public int color;
        public int size;
        public double ageSec;
        public double maxLifeSec;
        public Shape shape;

        Particle(double x, double y, double vx, double vy, double gravity, double drag, int color, int size, double maxLifeSec, Shape shape) {
            this.x = x;
            this.y = y;
            this.vx = vx;
            this.vy = vy;
            this.gravity = gravity;
            this.drag = drag;
            this.color = color;
            this.size = size;
            this.ageSec = 0.0;
            this.maxLifeSec = Math.max(0.05, maxLifeSec);
            this.shape = shape;
        }

        public double progress() {
            return Math.max(0.0, Math.min(1.0, ageSec / maxLifeSec));
        }
    }

    public static final String CHANNEL_HUD = "hud";
    public static final String CHANNEL_UI = "ui";
    private static final int MAX_PARTICLES_PER_CHANNEL = 180;

    private static final Map<String, List<Particle>> CHANNELS = new ConcurrentHashMap<>();
    private static final Map<String, Long> LAST_TICK_NS = new ConcurrentHashMap<>();

    private HypePixelParticles() {}

    private static List<Particle> listFor(String channel) {
        return CHANNELS.computeIfAbsent(channel, k -> new ArrayList<>());
    }

    public static void clear(String channel) {
        CHANNELS.remove(channel);
        LAST_TICK_NS.remove(channel);
    }

    public static int count(String channel) {
        List<Particle> list = CHANNELS.get(channel);
        return list == null ? 0 : list.size();
    }

    public static void spawn(String channel, Particle p) {
        if (p == null || channel == null) return;
        List<Particle> list = listFor(channel);
        synchronized (list) {
            if (list.size() >= MAX_PARTICLES_PER_CHANNEL) {
                list.remove(0);
            }
            list.add(p);
        }
    }

    public static void spawnBurst(
        String channel,
        double x,
        double y,
        int count,
        int[] palette,
        double speedMin,
        double speedMax,
        double gravity,
        double lifeSec,
        Shape shape
    ) {
        if (palette == null || palette.length == 0 || count <= 0) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            double angle = rng.nextDouble(0.0, Math.PI * 2.0);
            double speed = rng.nextDouble(speedMin, Math.max(speedMin + 1.0, speedMax));
            double vx = Math.cos(angle) * speed;
            double vy = Math.sin(angle) * speed - rng.nextDouble(8.0, 22.0);
            int col = palette[rng.nextInt(palette.length)];
            int sz = shape == Shape.CONFETTI ? (rng.nextBoolean() ? 2 : 1) : (rng.nextDouble() < 0.35 ? 2 : 1);
            double life = lifeSec * rng.nextDouble(0.75, 1.25);
            spawn(channel, new Particle(x, y, vx, vy, gravity, 1.6, col, sz, life, shape));
        }
    }

    public static void spawnEmberStream(String channel, double x, double y, double width, int count, int[] palette) {
        if (palette == null || palette.length == 0 || count <= 0) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        for (int i = 0; i < count; i++) {
            double px = x + rng.nextDouble(0.0, Math.max(1.0, width));
            double py = y + rng.nextDouble(-2.0, 2.0);
            double vx = rng.nextDouble(-12.0, 12.0);
            double vy = rng.nextDouble(-38.0, -16.0);
            int col = palette[rng.nextInt(palette.length)];
            Shape shape = rng.nextDouble() < 0.28 ? Shape.STAR : Shape.SPARK;
            spawn(channel, new Particle(px, py, vx, vy, -6.0, 1.2, col, 1, rng.nextDouble(0.45, 0.95), shape));
        }
    }

    /**
     * Spawns an expanding stepped-pixel shockwave ring plus optional radial sparks.
     */
    public static void spawnRadialRing(
        String channel,
        double cx,
        double cy,
        int maxRadiusPx,
        int ringColor,
        int sparkCount,
        int[] sparkPalette,
        double lifeSec
    ) {
        spawn(channel, new Particle(cx, cy, 0.0, 0.0, 0.0, 0.0, ringColor, Math.max(4, maxRadiusPx), lifeSec, Shape.RING));
        if (sparkCount > 0 && sparkPalette != null && sparkPalette.length > 0) {
            ThreadLocalRandom rng = ThreadLocalRandom.current();
            for (int i = 0; i < sparkCount; i++) {
                double angle = (Math.PI * 2.0 * i) / sparkCount + rng.nextDouble(-0.18, 0.18);
                double speed = rng.nextDouble(28.0, 62.0);
                int col = sparkPalette[i % sparkPalette.length];
                spawn(channel, new Particle(cx, cy, Math.cos(angle) * speed, Math.sin(angle) * speed, 15.0, 1.8, col, 1, lifeSec * 0.9, Shape.STAR));
            }
        }
    }

    public static void spawnAmbientMotes(String channel, int screenW, int screenH, int targetCount, int[] palette) {
        if (palette == null || palette.length == 0 || screenW <= 10 || screenH <= 10) return;
        List<Particle> list = listFor(channel);
        int current;
        synchronized (list) {
            current = list.size();
        }
        if (current >= targetCount) return;
        ThreadLocalRandom rng = ThreadLocalRandom.current();
        if (rng.nextDouble() > 0.25) return;
        double px = rng.nextDouble(8.0, screenW - 8.0);
        double py = screenH - rng.nextDouble(4.0, 24.0);
        double vx = rng.nextDouble(-6.0, 6.0);
        double vy = rng.nextDouble(-16.0, -7.0);
        int col = palette[rng.nextInt(palette.length)];
        Shape shape = rng.nextDouble() < 0.2 ? Shape.STAR : Shape.SPARK;
        spawn(channel, new Particle(px, py, vx, vy, 0.0, 0.2, col, 1, rng.nextDouble(2.2, 4.2), shape));
    }

    /**
     * Advances physics for the given channel by dtSec and removes expired particles.
     */
    public static void step(String channel, double dtSec) {
        List<Particle> list = CHANNELS.get(channel);
        if (list == null || list.isEmpty()) return;
        double dt = Math.max(0.001, Math.min(0.08, dtSec));
        synchronized (list) {
            Iterator<Particle> it = list.iterator();
            while (it.hasNext()) {
                Particle p = it.next();
                p.ageSec += dt;
                if (p.ageSec >= p.maxLifeSec) {
                    it.remove();
                    continue;
                }
                double damp = Math.max(0.0, 1.0 - p.drag * dt);
                p.vx *= damp;
                p.vy = p.vy * damp + p.gravity * dt;
                p.x += p.vx * dt;
                p.y += p.vy * dt;
            }
        }
    }

    /**
     * Auto-computes frame delta for the channel, steps physics, and renders all active pixel particles.
     */
    public static void tickAndRender(DrawContext ctx, String channel) {
        long nowNs = System.nanoTime();
        Long prevNs = LAST_TICK_NS.put(channel, nowNs);
        double dt = prevNs == null ? 0.016 : (nowNs - prevNs) / 1_000_000_000.0;
        step(channel, dt);
        render(ctx, channel);
    }

    public static void render(DrawContext ctx, String channel) {
        if (ctx == null) return;
        List<Particle> list = CHANNELS.get(channel);
        if (list == null || list.isEmpty()) return;
        synchronized (list) {
            for (Particle p : list) {
                double prog = p.progress();
                float alpha = prog < 0.15 ? (float) (prog / 0.15) : (prog > 0.65 ? (float) Math.max(0.0, (1.0 - prog) / 0.35) : 1.0f);
                if (alpha <= 0.05f) continue;
                int col = HypeUiTheme.withAlpha(p.color, alpha);
                int ix = (int) Math.round(p.x);
                int iy = (int) Math.round(p.y);
                switch (p.shape) {
                    case SPARK -> {
                        int s = Math.max(1, p.size);
                        ctx.fill(ix, iy, ix + s, iy + s, col);
                    }
                    case CONFETTI -> {
                        boolean flip = ((int) (p.ageSec * 14.0) & 1) == 0;
                        int cw = flip ? 2 : 1;
                        int ch = flip ? 1 : 2;
                        ctx.fill(ix, iy, ix + cw, iy + ch, col);
                    }
                    case STAR -> {
                        if (prog > 0.72 || prog < 0.15) {
                            ctx.fill(ix, iy, ix + 1, iy + 1, col);
                        } else {
                            int core = HypeUiTheme.withAlpha(0xFFF8F8FA, alpha);
                            ctx.fill(ix, iy, ix + 1, iy + 1, core);
                            ctx.fill(ix - 1, iy, ix, iy + 1, col);
                            ctx.fill(ix + 1, iy, ix + 2, iy + 1, col);
                            ctx.fill(ix, iy - 1, ix + 1, iy, col);
                            ctx.fill(ix, iy + 1, ix + 1, iy + 2, col);
                        }
                    }
                    case DIAMOND -> {
                        ctx.fill(ix, iy - 1, ix + 1, iy + 2, col);
                        ctx.fill(ix - 1, iy, ix + 2, iy + 1, col);
                        ctx.fill(ix, iy, ix + 1, iy + 1, HypeUiTheme.withAlpha(0xFFF8F8FA, alpha));
                    }
                    case HEART -> HypeUiTheme.drawPixelHeart(ctx, ix - 2, iy - 2, col);
                    case RING -> {
                        int r = Math.max(3, (int) Math.round(p.size * prog));
                        int flat = Math.max(1, r / 3);
                        // Crisp 8-point stepped pixel octagon shockwave + 4 cardinal white-hot glints
                        ctx.fill(ix - flat, iy - r, ix + flat + 1, iy - r + 1, col);
                        ctx.fill(ix - flat, iy + r, ix + flat + 1, iy + r + 1, col);
                        ctx.fill(ix - r, iy - flat, ix - r + 1, iy + flat + 1, col);
                        ctx.fill(ix + r, iy - flat, ix + r + 1, iy + flat + 1, col);
                        int diag = r - flat;
                        for (int step = 1; step < diag; step++) {
                            int px0 = ix - flat - step;
                            int px1 = ix + flat + step;
                            int py0 = iy - r + step;
                            int py1 = iy + r - step;
                            ctx.fill(px0, py0, px0 + 1, py0 + 1, col);
                            ctx.fill(px1, py0, px1 + 1, py0 + 1, col);
                            ctx.fill(px0, py1, px0 + 1, py1 + 1, col);
                            ctx.fill(px1, py1, px1 + 1, py1 + 1, col);
                        }
                        int glint = HypeUiTheme.withAlpha(0xFFF8F8FA, alpha);
                        ctx.fill(ix, iy - r, ix + 1, iy - r + 1, glint);
                        ctx.fill(ix, iy + r, ix + 1, iy + r + 1, glint);
                        ctx.fill(ix - r, iy, ix - r + 1, iy + 1, glint);
                        ctx.fill(ix + r, iy, ix + r + 1, iy + 1, glint);
                    }
                }
            }
        }
    }
}
