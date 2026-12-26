package io.riskstream.sim;

/** Ground-truth label attached to every generated transaction. */
public enum Scenario {
    LEGIT_NORMAL(false),
    LEGIT_TRAVEL(false),
    LEGIT_BIG_PURCHASE(false),
    LEGIT_NEW_DEVICE(false),
    FRAUD_CARD_TESTING(true),
    FRAUD_ACCOUNT_TAKEOVER(true),
    FRAUD_IMPOSSIBLE_TRAVEL(true),
    FRAUD_AMOUNT_ANOMALY(true);

    private final boolean fraud;

    Scenario(boolean fraud) {
        this.fraud = fraud;
    }

    public boolean fraud() {
        return fraud;
    }
}
