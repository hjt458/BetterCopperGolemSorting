package dev.bettercoppergolemsorting.courage;

/** Snapshot of everything the calculator needs; collection is separate from calculation. */
public record CourageInputs(
        CourageData data, float healthRatio, float attackDamage, ThreatSnapshot threats, float environment) {}
