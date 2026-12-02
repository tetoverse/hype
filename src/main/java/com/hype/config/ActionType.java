package com.hype.config;

public enum ActionType {
    SPAWN_TNT_NORMAL("Normal TNT", "Normal TNT"),
    SPAWN_TNT_FAST("Hızlı TNT", "Fast TNT"),
    SPAWN_TNT_MEGA("Mega TNT", "Mega TNT"),
    SPAWN_TNT_RAIN("TNT Yağmuru", "TNT Rain"),
    SPAWN_TNT_CLUSTER("Küme TNT", "Cluster TNT"),
    SPAWN_TNT_DRILL("Matkap TNT", "Drill TNT"),
    SPAWN_TNT_NUKE("Nükleer TNT", "Nuke TNT"),
    PIT_FILL_BLOCKS("Çukura Blok Ekle", "Pit Fill Blocks"),
    PIT_REMOVE_BLOCKS("Çukurdan Blok Sil", "Pit Remove Blocks"),
    PIT_CLEAR("Çukuru Temizle", "Pit Clear"),
    PIT_RESET("Çukur Turunu Sıfırla", "Pit Reset Round"),
    PIT_WIN_DELTA("Win Sayacı Değiştir", "Adjust Win Counter"),
    PIT_LOSE_DELTA("Lose Sayacı Değiştir", "Adjust Lose Counter"),
    PIT_SHIELD("Çukur Kalkanı", "Pit Energy Shield"),
    PIT_DEFUSE_TNT("TNT İmha Et", "Defuse Active TNT"),
    PIT_WELCOME_SPARK("Çukur Hoş Geldin", "Pit Welcome Spark"),
    PARKOUR_KNOCKBACK("Parkur İtme (Knockback)", "Parkour Knockback"),
    PARKOUR_GLASS_WALL("Parkur Cam Duvar", "Parkour Glass Wall"),
    PARKOUR_VANISH_UNDER("Altındaki Bloğu Sil", "Vanish Block Under"),
    PARKOUR_ICE_FLOOR("Parkur Buz Zemin", "Parkour Ice Floor"),
    PARKOUR_EFFECT("Parkur İksir Efekti", "Parkour Status Effect"),
    PARKOUR_CHECKPOINT_BACK("1 Checkpoint Geri At", "Checkpoint Back 1"),
    PARKOUR_CHECKPOINT_FORWARD("1 Checkpoint İleri Al", "Checkpoint Forward 1"),
    PARKOUR_SAFE_TNT("Parkur Güvenli TNT", "Parkour Safe TNT"),
    PARKOUR_GOLDEN_BRIDGE("Altın Köprü Kur", "Build Golden Bridge"),
    PARKOUR_WELCOME_SPARK("Hoş Geldin Parıltısı", "Welcome Spark"),
    SPAWN_MOB("Mob Spawnla", "Spawn Mob"),
    GIVE_ITEM("Eşya Ver", "Give Item"),
    TITLE_ANNOUNCE("Ekran Duyurusu (Title)", "Screen Title"),
    PLAY_SOUND("Ses Çal", "Play Sound"),
    FIREWORK("Havai Fişek", "Firework"),
    TTS_SPEAK("Sesli Oku (TTS)", "TTS Speak"),
    RUN_COMMAND("Minecraft Komutu", "Minecraft Command");

    private final String labelTr;
    private final String labelEn;

    ActionType(String labelTr, String labelEn) {
        this.labelTr = labelTr;
        this.labelEn = labelEn;
    }

    public String label(boolean tr) {
        return tr ? labelTr : labelEn;
    }

    public boolean isTntAction() {
        return this == SPAWN_TNT_NORMAL
            || this == SPAWN_TNT_FAST
            || this == SPAWN_TNT_MEGA
            || this == SPAWN_TNT_RAIN
            || this == SPAWN_TNT_CLUSTER
            || this == SPAWN_TNT_DRILL
            || this == SPAWN_TNT_NUKE
            || this == PARKOUR_SAFE_TNT;
    }
}
