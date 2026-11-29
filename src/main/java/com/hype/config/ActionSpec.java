package com.hype.config;

public class ActionSpec {
    public ActionType type = ActionType.SPAWN_TNT_NORMAL;
    public int intValue = 1;
    public double doubleValue = 1.0;
    public String stringValue = "";
    public String stringValue2 = "";
    public int durationSec = 4;

    public ActionSpec() {}

    public ActionSpec(ActionType type, int intValue, double doubleValue, String stringValue, String stringValue2, int durationSec) {
        this.type = type;
        this.intValue = intValue;
        this.doubleValue = doubleValue;
        this.stringValue = stringValue == null ? "" : stringValue;
        this.stringValue2 = stringValue2 == null ? "" : stringValue2;
        this.durationSec = durationSec;
    }

    public static ActionSpec simple(ActionType type, int count) {
        return new ActionSpec(type, count, 1.0, "", "", 4);
    }

    public static ActionSpec text(ActionType type, String text) {
        return new ActionSpec(type, 1, 1.0, text, "", 4);
    }

    public ActionSpec copy() {
        return new ActionSpec(type, intValue, doubleValue, stringValue, stringValue2, durationSec);
    }
}
