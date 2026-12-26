package io.riskstream.contracts;

/**
 * A rule that fired during evaluation.
 *
 * @param code   stable rule code, e.g. {@code VELOCITY_1H}
 * @param weight score contribution
 * @param detail human-readable explanation built from feature values, e.g. {@code "7 transactions in 1h > 5"}
 */
public record TriggeredRule(String code, int weight, String detail) {
}
