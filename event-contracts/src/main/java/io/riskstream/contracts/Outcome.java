package io.riskstream.contracts;

/** Result of a risk evaluation. Ordered from least to most severe. */
public enum Outcome {
    APPROVE, REVIEW, DECLINE;

    public Outcome atLeast(Outcome other) {
        return this.ordinal() >= other.ordinal() ? this : other;
    }

    public boolean needsCase() {
        return this != APPROVE;
    }
}
