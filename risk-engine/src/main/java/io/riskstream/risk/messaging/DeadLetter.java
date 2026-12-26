package io.riskstream.risk.messaging;

import java.time.Instant;

public record DeadLetter(long id, String originalTopic, Integer originalPartition, Long originalOffset, String key,
                         String payload, String exceptionClass, String exceptionMessage, Instant receivedAt,
                         Instant replayedAt, int replayCount) {
}
