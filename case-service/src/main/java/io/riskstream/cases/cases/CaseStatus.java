package io.riskstream.cases.cases;

public enum CaseStatus {
    OPEN, INVESTIGATING, AWAITING_REVIEW, APPROVED, REJECTED;

    public boolean decided() {
        return this == APPROVED || this == REJECTED;
    }
}
