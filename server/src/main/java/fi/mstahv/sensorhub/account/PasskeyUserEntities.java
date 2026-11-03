package fi.mstahv.sensorhub.account;

import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.ImmutablePublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.api.PublicKeyCredentialUserEntity;
import org.springframework.security.web.webauthn.management.PublicKeyCredentialUserEntityRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Accounts as WebAuthn sees them: a random identifier and a name.
 *
 * <p>The identifier is the only WebAuthn-specific thing an account holds
 * ({@link UserAccount#getWebauthnId()}). Spring Security mints it the first time
 * a passkey is registered for the account and hands it to {@link #save}.
 */
@Service
@Transactional
public class PasskeyUserEntities implements PublicKeyCredentialUserEntityRepository {

    private final UserAccountRepository accounts;

    PasskeyUserEntities(UserAccountRepository accounts) {
        this.accounts = accounts;
    }

    @Override
    @Transactional(readOnly = true)
    public PublicKeyCredentialUserEntity findById(Bytes id) {
        return accounts.findByWebauthnId(id.getBytes())
                .map(PasskeyUserEntities::toUserEntity)
                .orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public PublicKeyCredentialUserEntity findByUsername(String username) {
        return accounts.findByUsername(username)
                .filter(account -> account.getWebauthnId() != null)
                .map(PasskeyUserEntities::toUserEntity)
                .orElse(null);
    }

    @Override
    public void save(PublicKeyCredentialUserEntity userEntity) {
        accounts.findByUsername(userEntity.getName())
                .ifPresent(account -> account.setWebauthnId(userEntity.getId().getBytes()));
    }

    @Override
    public void delete(Bytes id) {
        accounts.findByWebauthnId(id.getBytes()).ifPresent(account -> account.setWebauthnId(null));
    }

    private static PublicKeyCredentialUserEntity toUserEntity(UserAccount account) {
        return ImmutablePublicKeyCredentialUserEntity.builder()
                .id(new Bytes(account.getWebauthnId()))
                .name(account.getUsername())
                .displayName(account.getUsername())
                .build();
    }
}
