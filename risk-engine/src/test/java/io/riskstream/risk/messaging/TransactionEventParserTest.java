package io.riskstream.risk.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.riskstream.risk.support.Events;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class TransactionEventParserTest {

    final JsonMapper json = JsonMapper.builder().build();
    final TransactionEventParser parser = new TransactionEventParser(json);

    @Test
    void parsesValidEvent() {
        var e = Events.tx().build();
        assertThat(parser.parse(json.writeValueAsString(e))).isEqualTo(e);
    }

    @Test
    void rejectsGarbageAsPoison() {
        assertThatThrownBy(() -> parser.parse("not json at all")).isInstanceOf(PoisonMessageException.class);
        assertThatThrownBy(() -> parser.parse("")).isInstanceOf(PoisonMessageException.class);
        assertThatThrownBy(() -> parser.parse(null)).isInstanceOf(PoisonMessageException.class);
    }

    @Test
    void rejectsContractViolationsAsPoison() {
        String negative = json.writeValueAsString(Events.tx().build()).replaceFirst("\"amountMinor\":\\d+",
                "\"amountMinor\":-5");
        assertThatThrownBy(() -> parser.parse(negative)).isInstanceOf(PoisonMessageException.class)
                .hasMessageContaining("contract violation");
        String missingId = json.writeValueAsString(Events.tx().build()).replaceFirst("\"transactionId\":\"[^\"]+\",", "");
        assertThatThrownBy(() -> parser.parse(missingId)).isInstanceOf(PoisonMessageException.class);
    }

    @Test
    void rejectsUnsupportedSchemaVersion() {
        String v2 = json.writeValueAsString(Events.tx().build()).replaceFirst("\"schemaVersion\":1", "\"schemaVersion\":2");
        assertThatThrownBy(() -> parser.parse(v2)).isInstanceOf(PoisonMessageException.class)
                .hasMessageContaining("schemaVersion");
    }
}
