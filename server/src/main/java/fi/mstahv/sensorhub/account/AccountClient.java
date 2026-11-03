package fi.mstahv.sensorhub.account;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

/**
 * A browser that belongs to an account.
 *
 * <p>The browser token is the same one every list here is keyed by (see
 * {@code ClientId}), so linking a browser is all it takes for its device list,
 * its notifications and its alert choices to become the account's. A browser
 * belongs to one account at most.
 */
@Entity
@Table(name = "account_client", uniqueConstraints =
        @UniqueConstraint(name = "uk_account_client", columnNames = "clientId"))
public class AccountClient {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long accountId;

    @Column(nullable = false, length = 64)
    private String clientId;

    @Column(nullable = false)
    private Instant linkedAt;

    /** JPA requires a default constructor. */
    protected AccountClient() {
    }

    AccountClient(Long accountId, String clientId, Instant linkedAt) {
        this.accountId = accountId;
        this.clientId = clientId;
        this.linkedAt = linkedAt;
    }

    public Long getAccountId() {
        return accountId;
    }

    void moveTo(Long accountId, Instant linkedAt) {
        this.accountId = accountId;
        this.linkedAt = linkedAt;
    }

    public String getClientId() {
        return clientId;
    }

    public Instant getLinkedAt() {
        return linkedAt;
    }
}
