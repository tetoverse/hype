package com.hype.live;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Curated TikTok LIVE gift catalog with coin tiers for quick visual rule binding.
 */
public final class GiftCatalog {
    public enum Tier {
        ALL("Tümü", "All"),
        MINI("Mini (1-10c)", "Mini (1-10c)"),
        MEDIUM("Orta (11-299c)", "Mid (11-299c)"),
        HIGH("Büyük (300-2999c)", "Big (300-2999c)"),
        LEGENDARY("Efsane (3000+c)", "Legend (3000+c)");

        private final String tr;
        private final String en;

        Tier(String tr, String en) {
            this.tr = tr;
            this.en = en;
        }

        public String label(boolean isTr) {
            return isTr ? tr : en;
        }

        public boolean matchesCoins(int coins) {
            return switch (this) {
                case ALL -> true;
                case MINI -> coins <= 10;
                case MEDIUM -> coins >= 11 && coins <= 299;
                case HIGH -> coins >= 300 && coins <= 2999;
                case LEGENDARY -> coins >= 3000;
            };
        }
    }

    public record GiftInfo(String name, int coins) {
        public Tier tier() {
            if (coins <= 10) return Tier.MINI;
            if (coins <= 299) return Tier.MEDIUM;
            if (coins <= 2999) return Tier.HIGH;
            return Tier.LEGENDARY;
        }
    }

    public static final List<GiftInfo> POPULAR = List.of(
        new GiftInfo("Rose", 1),
        new GiftInfo("TikTok", 1),
        new GiftInfo("GG", 1),
        new GiftInfo("Ice Cream Cone", 1),
        new GiftInfo("Heart Me", 1),
        new GiftInfo("Thumbs Up", 1),
        new GiftInfo("Flame Heart", 1),
        new GiftInfo("Finger Heart", 5),
        new GiftInfo("Rosa", 10),
        new GiftInfo("Tiny Diny", 10),
        new GiftInfo("Perfume", 20),
        new GiftInfo("Doughnut", 30),
        new GiftInfo("Paper Crane", 99),
        new GiftInfo("Butterfly", 88),
        new GiftInfo("Hand Hearts", 100),
        new GiftInfo("Confetti", 100),
        new GiftInfo("Cap", 99),
        new GiftInfo("Sunglasses", 199),
        new GiftInfo("Hearts", 199),
        new GiftInfo("Love You", 199),
        new GiftInfo("Corgi", 299),
        new GiftInfo("Boxing Gloves", 299),
        new GiftInfo("Money Gun", 500),
        new GiftInfo("Swan", 699),
        new GiftInfo("Train", 899),
        new GiftInfo("Travel With You", 999),
        new GiftInfo("Galaxy", 1000),
        new GiftInfo("Fireworks", 1088),
        new GiftInfo("Mystery Fireworks", 1999),
        new GiftInfo("Whale Diving", 2150),
        new GiftInfo("Sports Car", 7000),
        new GiftInfo("Rocket", 20000),
        new GiftInfo("Castle", 20000),
        new GiftInfo("Lion", 29999),
        new GiftInfo("TikTok Universe", 44999)
    );

    private GiftCatalog() {}

    public static int lookupCoins(String name) {
        if (name == null) return 1;
        String clean = name.trim();
        for (GiftInfo g : POPULAR) {
            if (g.name().equalsIgnoreCase(clean)) {
                return g.coins();
            }
        }
        return 1;
    }

    public static List<GiftInfo> filter(Tier tier, String query) {
        Tier t = tier == null ? Tier.ALL : tier;
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        List<GiftInfo> out = new ArrayList<>();
        for (GiftInfo g : POPULAR) {
            if (!t.matchesCoins(g.coins())) continue;
            if (!q.isEmpty() && !g.name().toLowerCase(Locale.ROOT).contains(q)) continue;
            out.add(g);
        }
        return out;
    }
}
