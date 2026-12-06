package dev.bettercoppergolemsorting.courage;

import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Collected threat data. {@code primary} is the alert candidate or current attack target. */
public record ThreatSnapshot(@Nullable EnemyThreat primary, List<EnemyThreat> secondary) {
    public ThreatSnapshot {
        secondary = List.copyOf(secondary);
    }

    public boolean hasThreat() {
        return primary != null || !secondary.isEmpty();
    }
}
