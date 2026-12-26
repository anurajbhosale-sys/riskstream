package io.riskstream.transaction.domain;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class TransactionRepository {

    private static final String COLUMNS = """
            id, client_id, idempotency_key, request_hash, account_id, amount_minor, currency, merchant_id,
            merchant_name, merchant_category, country, device_id, latitude, longitude, description,
            occurred_at, received_at""";

    private final JdbcClient jdbc;

    public TransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Inserts unless a row with the same (client_id, idempotency_key) exists.
     *
     * <p>Under concurrency, a second insert with the same key blocks on the unique index until the first
     * transaction finishes, then either sees the conflict (first committed) or proceeds (first rolled back).
     *
     * @return true if this call inserted the row
     */
    public boolean insertIfAbsent(Transaction t) {
        NewTransaction d = t.details();
        int n = jdbc.sql("INSERT INTO transactions (" + COLUMNS + """
                        ) VALUES (:id, :clientId, :key, :hash, :accountId, :amount, :currency, :merchantId,
                          :merchantName, :mcc, :country, :deviceId, :lat, :lon, :description, :occurredAt, :receivedAt)
                        ON CONFLICT (client_id, idempotency_key) DO NOTHING
                        """)
                .param("id", t.id())
                .param("clientId", t.clientId())
                .param("key", t.idempotencyKey())
                .param("hash", t.requestHash())
                .param("accountId", d.accountId())
                .param("amount", d.amountMinor())
                .param("currency", d.currency())
                .param("merchantId", d.merchantId())
                .param("merchantName", d.merchantName())
                .param("mcc", d.merchantCategory())
                .param("country", d.country())
                .param("deviceId", d.deviceId())
                .param("lat", d.latitude())
                .param("lon", d.longitude())
                .param("description", d.description())
                .param("occurredAt", Timestamp.from(d.occurredAt()))
                .param("receivedAt", Timestamp.from(t.receivedAt()))
                .update();
        return n == 1;
    }

    public Optional<Transaction> findByIdempotencyKey(String clientId, String key) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM transactions WHERE client_id = :c AND idempotency_key = :k")
                .param("c", clientId).param("k", key).query(TransactionRepository::map).optional();
    }

    public Optional<Transaction> findById(UUID id) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM transactions WHERE id = :id")
                .param("id", id).query(TransactionRepository::map).optional();
    }

    public List<Transaction> findByAccount(String accountId, int limit) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM transactions WHERE account_id = :a ORDER BY occurred_at DESC LIMIT :l")
                .param("a", accountId).param("l", limit).query(TransactionRepository::map).list();
    }

    private static Transaction map(ResultSet rs, int i) throws SQLException {
        NewTransaction d = new NewTransaction(
                rs.getString("account_id"), rs.getLong("amount_minor"), rs.getString("currency"),
                rs.getString("merchant_id"), rs.getString("merchant_name"), rs.getString("merchant_category"),
                rs.getString("country"), rs.getString("device_id"), rs.getDouble("latitude"),
                rs.getDouble("longitude"), rs.getString("description"), rs.getTimestamp("occurred_at").toInstant());
        return new Transaction(rs.getObject("id", UUID.class), rs.getString("client_id"),
                rs.getString("idempotency_key"), rs.getString("request_hash").trim(), d,
                rs.getTimestamp("received_at").toInstant());
    }
}
