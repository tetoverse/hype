package com.hype.config;

import java.util.ArrayList;
import java.util.List;

public class RuleProfile {
    public String id = "custom";
    public String name = "Custom Profile";
    public GameModeType gameMode = GameModeType.PIT_TNT;
    public List<HypeRule> rules = new ArrayList<>();

    public RuleProfile copyWith(String newId, String newName) {
        RuleProfile p = new RuleProfile();
        p.id = newId;
        p.name = newName;
        p.gameMode = this.gameMode;
        p.rules = new ArrayList<>();
        if (this.rules != null) {
            for (HypeRule r : this.rules) {
                p.rules.add(r.copy());
            }
        }
        return p;
    }
}
