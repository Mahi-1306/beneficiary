package com.example.beneficiary_system_v2.workflow;

/**
 * Explicit four-state jurisdiction applicability classification for scheme retrieval.
 *
 * <p>{@code UNKNOWN} is always preserved separately from {@code OUT_OF_STATE} and
 * {@code CENTRAL_ALL_INDIA} so missing metadata is never silently hidden or assumed nationwide.
 */
public enum JurisdictionStatus {
    IN_STATE_MATCH(0),
    CENTRAL_ALL_INDIA(0),
    UNKNOWN(1),
    OUT_OF_STATE(2);

    private final int tier;

    JurisdictionStatus(int tier) {
        this.tier = tier;
    }

    /**
     * Retrieval priority tier:
     * 0 = verified accessible ({@code IN_STATE_MATCH}, {@code CENTRAL_ALL_INDIA}),
     * 1 = uncertain ({@code UNKNOWN}, requires jurisdiction verification),
     * 2 = excluded when requested state is known ({@code OUT_OF_STATE}).
     */
    public int tier() {
        return tier;
    }

    public boolean isAccessibleWithoutUncertainty() {
        return tier == 0;
    }
}
