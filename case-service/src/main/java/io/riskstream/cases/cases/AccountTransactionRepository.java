package io.riskstream.cases.cases;

import io.riskstream.contracts.RiskDecisionMade;
import java.sql.Timestamp;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountTransactionRepository {

    private final JdbcClient jdbc;

    public AccountTransactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public void record(RiskDecisionMade d) {
        var tx = d.transaction();
        jdbc.sql("""
                INSERT INTO account_transactions (transaction_id, account_id, amount_minor, currency, merchant_name,
                  merchant_category, country, device_id, description, occurred_at, outcome, score)
                VALUES (:id, :account, :amount, :currency, :merchant, :mcc, :country, :device, :description,
                  :occurredAt, :outcome, :score)
                ON CONFLICT (transaction_id) DO NOTHING
                """)
                .param("id", tx.transactionId()).param("account", tx.accountId()).param("amount", tx.amountMinor())
                .param("currency", tx.currency()).param("merchant", tx.merchantName())
                .param("mcc", tx.merchantCategory()).param("country", tx.country()).param("device", tx.deviceId())
                .param("description", tx.description()).param("occurredAt", Timestamp.from(tx.occurredAt()))
                .param("outcome", d.outcome().name()).param("score", d.score())
                .update();
    }
}
