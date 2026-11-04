package fi.mstahv.sensorhub.account;

import java.time.Instant;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import in.virit.passkeyreauth.PasskeyReauthentication;
import in.virit.passkeyreauth.PasskeyStore;
import in.virit.passkeyreauth.StoredPasskey;

/**
 * The passkeys a re-authentication may be answered with: those of the account
 * signed in to the current session, and no other.
 *
 * <p>An anonymous session, or a sign-up still waiting for its passkey, has none,
 * so a re-authentication there fails before the browser is asked anything. The
 * public key is stored COSE-encoded, as Spring Security keeps it, which is the
 * form the add-on takes.
 */
@Component
@Transactional
public class ReauthenticationPasskeys implements PasskeyStore {

    private final PasskeyRepository passkeys;
    private final CurrentAccount currentAccount;

    ReauthenticationPasskeys(PasskeyRepository passkeys, CurrentAccount currentAccount) {
        this.passkeys = passkeys;
        this.currentAccount = currentAccount;
    }

    @Override
    @Transactional(readOnly = true)
    public List<StoredPasskey> passkeysOfCurrentUser() {
        return currentAccount.id()
                .map(passkeys::findByAccountIdOrderByCreatedAsc)
                .orElse(List.of()).stream()
                .map(passkey -> new StoredPasskey(passkey.getCredentialId(), passkey.getPublicKey(),
                        passkey.getSignatureCount()))
                .toList();
    }

    @Override
    public void signatureCountUpdated(StoredPasskey used, long newSignatureCount) {
        passkeys.findByCredentialId(used.credentialId()).ifPresent(passkey -> passkey.used(newSignatureCount, Instant.now()));
    }

    /**
     * The same relying party and origins as signing in, so that a passkey made
     * for this server answers here too, and nothing else does.
     */
    @Bean
    static PasskeyReauthentication passkeyReauthentication(ReauthenticationPasskeys passkeys,
            @Value("${sensorhub.webauthn.rp-id}") String relyingPartyId,
            @Value("${sensorhub.webauthn.allowed-origins}") String[] allowedOrigins) {
        return new PasskeyReauthentication(passkeys)
                .withRelyingPartyId(relyingPartyId)
                .withAllowedOrigins(allowedOrigins);
    }
}
