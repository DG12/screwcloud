package fi.mstahv.sensorhub.account;

import java.time.Instant;
import java.util.Arrays;
import java.util.stream.Collectors;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import org.springframework.security.web.webauthn.api.AuthenticatorTransport;
import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutableCredentialRecord;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCose;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialType;

/**
 * One passkey of an account: what Spring Security calls a credential record.
 *
 * <p>The columns are those of Spring Security's own {@code user_credentials}
 * table, so {@link #update} and {@link #asCredentialRecord} copy field for field.
 * A JPA entity rather than Spring's JDBC repository so that a passkey belongs to
 * an {@link UserAccount} by a real foreign key, and goes with it.
 */
@Entity
@Table(name = "passkey", uniqueConstraints =
        @UniqueConstraint(name = "uk_passkey_credential", columnNames = "credentialId"))
public class Passkey {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;

    @Column(nullable = false)
    private byte[] credentialId;

    /** The account's WebAuthn identifier, as the authenticator reports it. */
    @Column(nullable = false)
    private byte[] userEntityUserId;

    @Column(nullable = false)
    private byte[] publicKey;

    private long signatureCount;
    private boolean uvInitialized;
    private boolean backupEligible;
    private boolean backupState;

    /** Comma separated {@link AuthenticatorTransport} values, e.g. "internal,hybrid". */
    private String transports;

    private byte[] attestationObject;

    @Column(name = "attestation_client_data_json")
    private byte[] attestationClientDataJson;

    private Instant created;
    private Instant lastUsed;
    private String label;

    /** JPA requires a default constructor. */
    protected Passkey() {
    }

    Passkey(UserAccount account) {
        this.account = account;
    }

    public Long getId() {
        return id;
    }

    /** The owning account's id, without loading the account. */
    Long getAccountIdForCheck() {
        return account.getId();
    }

    public String getLabel() {
        return label;
    }

    public Instant getCreated() {
        return created;
    }

    public Instant getLastUsed() {
        return lastUsed;
    }

    byte[] getCredentialId() {
        return credentialId;
    }

    byte[] getPublicKey() {
        return publicKey;
    }

    long getSignatureCount() {
        return signatureCount;
    }

    /** A re-authentication used this passkey; the same bookkeeping a sign-in does. */
    void used(long newSignatureCount, Instant at) {
        signatureCount = newSignatureCount;
        lastUsed = at;
    }

    /** Copies Spring Security's view of the credential onto this row. */
    void update(CredentialRecord record) {
        credentialId = record.getCredentialId().getBytes();
        userEntityUserId = record.getUserEntityUserId().getBytes();
        publicKey = record.getPublicKey().getBytes();
        signatureCount = record.getSignatureCount();
        uvInitialized = record.isUvInitialized();
        backupEligible = record.isBackupEligible();
        backupState = record.isBackupState();
        transports = record.getTransports().stream()
                .map(AuthenticatorTransport::getValue)
                .collect(Collectors.joining(","));
        attestationObject = bytesOrNull(record.getAttestationObject());
        attestationClientDataJson = bytesOrNull(record.getAttestationClientDataJSON());
        created = record.getCreated();
        lastUsed = record.getLastUsed();
        label = record.getLabel();
    }

    CredentialRecord asCredentialRecord() {
        return ImmutableCredentialRecord.builder()
                .credentialType(PublicKeyCredentialType.PUBLIC_KEY)
                .credentialId(new Bytes(credentialId))
                .userEntityUserId(new Bytes(userEntityUserId))
                .publicKey(new ImmutablePublicKeyCose(publicKey))
                .signatureCount(signatureCount)
                .uvInitialized(uvInitialized)
                .backupEligible(backupEligible)
                .backupState(backupState)
                .transports(Arrays.stream(transports == null ? new String[0] : transports.split(","))
                        .filter(transport -> !transport.isBlank())
                        .map(AuthenticatorTransport::valueOf)
                        .collect(Collectors.toSet()))
                .attestationObject(attestationObject == null ? null : new Bytes(attestationObject))
                .attestationClientDataJSON(attestationClientDataJson == null
                        ? null : new Bytes(attestationClientDataJson))
                .created(created)
                .lastUsed(lastUsed)
                .label(label)
                .build();
    }

    private static byte[] bytesOrNull(Bytes bytes) {
        return bytes == null ? null : bytes.getBytes();
    }
}
