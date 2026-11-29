package com.hype.config;

public enum GameModeType {
    ALL("Tümü", "All"),
    PIT_TNT("Çukur & TNT", "Pit & TNT"),
    PARKOUR("Parkur", "Parkour"),
    NONE("Pasif", "Passive");

    private final String labelTr;
    private final String labelEn;

    GameModeType(String labelTr, String labelEn) {
        this.labelTr = labelTr;
        this.labelEn = labelEn;
    }

    public String label(boolean tr) {
        return tr ? labelTr : labelEn;
    }
}
