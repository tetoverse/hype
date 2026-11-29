package com.hype.live;

import java.util.List;

public final class GiftCatalog {
    public record GiftInfo(String name, int coins) {}

    public static final List<GiftInfo> POPULAR = List.of(
        new GiftInfo("Rose", 1),
        new GiftInfo("TikTok", 1),
        new GiftInfo("GG", 1),
        new GiftInfo("Ice Cream Cone", 1),
        new GiftInfo("Heart Me", 1),
        new GiftInfo("Thumbs Up", 1),
        new GiftInfo("Finger Heart", 5),
        new GiftInfo("Rosa", 10),
        new GiftInfo("Perfume", 20),
        new GiftInfo("Doughnut", 30),
        new GiftInfo("Butterfly", 88),
        new GiftInfo("Paper Crane", 99),
        new GiftInfo("Hand Hearts", 100),
        new GiftInfo("Confetti", 100),
        new GiftInfo("Sunglasses", 199),
        new GiftInfo("Hearts", 199),
        new GiftInfo("Corgi", 299),
        new GiftInfo("Boxing Gloves", 299),
        new GiftInfo("Money Gun", 500),
        new GiftInfo("Swan", 699),
        new GiftInfo("Train", 899),
        new GiftInfo("Galaxy", 1000),
        new GiftInfo("Fireworks", 1088),
        new GiftInfo("Sports Car", 7000),
        new GiftInfo("Whale Diving", 2150),
        new GiftInfo("Castle", 20000),
        new GiftInfo("Lion", 29999),
        new GiftInfo("TikTok Universe", 44999)
    );

    private GiftCatalog() {}

    public static int lookupCoins(String name) {
        if (name == null) return 1;
        for (GiftInfo g : POPULAR) {
            if (g.name().equalsIgnoreCase(name.trim())) {
                return g.coins();
            }
        }
        return 1;
    }
}
