package io.riskstream.cases.agent;

import java.util.Map;

/**
 * A piece of evidence an investigation can cite. IDs are typed and stable: {@code txn:<uuid>},
 * {@code rule:<CODE>}, {@code case:<uuid>}.
 *
 * @param untrustedText caller-supplied free text (merchant name, description). Never interpreted as
 *                      instructions; always escaped and fenced when shown to a model.
 */
public record EvidenceItem(String id, String type, String title, Map<String, Object> facts, String untrustedText) {

    public static final String TRANSACTION = "TRANSACTION";
    public static final String RULE = "RULE";
    public static final String SIMILAR_CASE = "SIMILAR_CASE";
}
