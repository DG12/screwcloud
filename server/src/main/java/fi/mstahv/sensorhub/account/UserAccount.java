package fi.mstahv.sensorhub.account;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import fi.mstahv.sensorhub.validation.Username;
import fi.mstahv.sensorhub.validation.UsernameValidator;

/**
 * An account: a username and the passkeys that sign in to it.
 *
 * <p>Deliberately nothing else. No email address, no display name, no password:
 * an account exists to own devices and to be shared with, and a username is all
 * either of those needs. Without an address there is no recovery by mail — the
 * defence is several passkeys, and failing that an administrator who can release
 * the account's devices.
 */
@Entity
@Table(name = "user_account", uniqueConstraints = {
        @UniqueConstraint(name = "uk_user_account_username", columnNames = "username"),
        @UniqueConstraint(name = "uk_user_account_webauthn_id", columnNames = "webauthnId")})
public class UserAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @NotBlank
    @Username
    @Column(nullable = false, length = Username.MAX_LENGTH)
    private String username;

    /** Minted by Spring Security with the first passkey; null until then. */
    private byte[] webauthnId;

    @NotNull
    @Column(nullable = false)
    private Instant createdAt;

    /** JPA requires a default constructor. */
    protected UserAccount() {
    }

    public UserAccount(String username, Instant createdAt) {
        this.username = UsernameValidator.normalise(username);
        this.createdAt = createdAt;
    }

    public Long getId() {
        return id;
    }

    public String getUsername() {
        return username;
    }

    public byte[] getWebauthnId() {
        return webauthnId;
    }

    void setWebauthnId(byte[] webauthnId) {
        this.webauthnId = webauthnId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
