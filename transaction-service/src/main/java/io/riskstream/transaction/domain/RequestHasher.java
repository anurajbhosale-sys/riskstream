package io.riskstream.transaction.domain;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

/** SHA-256 over a canonical, field-ordered encoding of the request. */
public final class RequestHasher {

    private RequestHasher() {
    }

    public static String hash(NewTransaction t) {
        String canonical = String.join("\u001f",
                t.accountId(), Long.toString(t.amountMinor()), t.currency(), t.merchantId(),
                nullToEmpty(t.merchantName()), t.merchantCategory(), t.country(), t.deviceId(),
                Double.toString(t.latitude()), Double.toString(t.longitude()), nullToEmpty(t.description()),
                t.occurredAt().toString());
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }
}
