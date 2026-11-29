package dev.bettercoppergolemsorting.rule;

/** What happens to the part of the held stack that the destination container cannot take. */
public enum Fallback {
    /** Keep holding the leftovers; the golem retries later. */
    KEEP,
    /** Drop the leftovers on the ground next to the golem. */
    DROP,
    /** Carry the leftovers back to the nearest copper chest (not implemented yet, behaves like KEEP). */
    RETURN_TO_SOURCE;

    public static Fallback parse(String raw) {
        for (Fallback value : values()) {
            if (value.name().equalsIgnoreCase(raw)) {
                return value;
            }
        }
        throw new IllegalArgumentException("unknown fallback '" + raw + "' (expected keep, drop or return_to_source)");
    }
}
