package io.riskstream.transaction.api;

import io.riskstream.transaction.domain.NewTransaction;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record SubmitTransactionRequest(
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Za-z0-9_-]+") String accountId,
        @NotNull @Positive @Max(10_000_000_000L) Long amountMinor,
        @NotBlank @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotBlank @Size(max = 64) String merchantId,
        @Size(max = 120) String merchantName,
        @NotBlank @Pattern(regexp = "\\d{4}") String merchantCategory,
        @NotBlank @Pattern(regexp = "[A-Z]{2}") String country,
        @NotBlank @Size(max = 128) String deviceId,
        @NotNull @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @NotNull @DecimalMin("-180") @DecimalMax("180") Double longitude,
        @Size(max = 500) String description,
        @NotNull Instant occurredAt) {

    NewTransaction toDomain() {
        return new NewTransaction(accountId, amountMinor, currency, merchantId, merchantName, merchantCategory,
                country, deviceId, latitude, longitude, description, occurredAt);
    }
}
