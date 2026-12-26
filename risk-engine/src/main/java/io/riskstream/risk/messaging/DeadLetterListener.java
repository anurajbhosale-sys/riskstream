package io.riskstream.risk.messaging;

import io.riskstream.contracts.Topics;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.common.header.Header;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.stereotype.Component;

/** Copies dead letters into Postgres so operators can list them and replay them through the API. */
@Component
public class DeadLetterListener {

    private final JdbcClient jdbc;

    public DeadLetterListener(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @KafkaListener(id = "dead-letters", topics = Topics.TRANSACTIONS_DLT, groupId = "risk-engine-dlt",
            concurrency = "1")
    public void onDeadLetter(ConsumerRecord<String, String> record) {
        jdbc.sql("""
                INSERT INTO dead_letters (dlt_partition, dlt_offset, original_topic, original_partition,
                  original_offset, msg_key, payload, exception_class, exception_message)
                VALUES (:p, :o, :topic, :op, :oo, :key, :payload, :exClass, :exMsg)
                ON CONFLICT (dlt_partition, dlt_offset) DO NOTHING
                """)
                .param("p", record.partition()).param("o", record.offset())
                .param("topic", header(record, KafkaHeaders.DLT_ORIGINAL_TOPIC, Topics.TRANSACTIONS))
                .param("op", intHeader(record, KafkaHeaders.DLT_ORIGINAL_PARTITION))
                .param("oo", longHeader(record, KafkaHeaders.DLT_ORIGINAL_OFFSET))
                .param("key", record.key()).param("payload", record.value())
                .param("exClass", header(record, KafkaHeaders.DLT_EXCEPTION_CAUSE_FQCN,
                        header(record, KafkaHeaders.DLT_EXCEPTION_FQCN, null)))
                .param("exMsg", truncate(header(record, KafkaHeaders.DLT_EXCEPTION_MESSAGE, null)))
                .update();
    }

    private static String header(ConsumerRecord<?, ?> r, String name, String def) {
        Header h = r.headers().lastHeader(name);
        return h == null ? def : new String(h.value(), StandardCharsets.UTF_8);
    }

    private static Integer intHeader(ConsumerRecord<?, ?> r, String name) {
        Header h = r.headers().lastHeader(name);
        return h == null || h.value().length != 4 ? null : ByteBuffer.wrap(h.value()).getInt();
    }

    private static Long longHeader(ConsumerRecord<?, ?> r, String name) {
        Header h = r.headers().lastHeader(name);
        return h == null || h.value().length != 8 ? null : ByteBuffer.wrap(h.value()).getLong();
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 2000 ? s : s.substring(0, 2000);
    }
}
