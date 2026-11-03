package fi.mstahv.sensorhub.account;

import java.util.List;

import org.springframework.security.web.webauthn.api.Bytes;
import org.springframework.security.web.webauthn.api.CredentialRecord;
import org.springframework.security.web.webauthn.management.UserCredentialRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Where Spring Security keeps passkeys: the {@code passkey} table.
 *
 * <p>Without a bean of this type Spring Security keeps them in memory, which
 * loses every passkey at a restart. Called both when a passkey is registered and
 * each time one is used, since the signature count and the last-used time change.
 */
@Service
@Transactional
public class PasskeyCredentials implements UserCredentialRepository {

    private final PasskeyRepository passkeys;
    private final UserAccountRepository accounts;

    PasskeyCredentials(PasskeyRepository passkeys, UserAccountRepository accounts) {
        this.passkeys = passkeys;
        this.accounts = accounts;
    }

    @Override
    public void delete(Bytes credentialId) {
        passkeys.findByCredentialId(credentialId.getBytes()).ifPresent(passkeys::delete);
    }

    @Override
    public void save(CredentialRecord record) {
        Passkey passkey = passkeys.findByCredentialId(record.getCredentialId().getBytes())
                .orElseGet(() -> new Passkey(accounts
                        .findByWebauthnId(record.getUserEntityUserId().getBytes())
                        .orElseThrow(() -> new IllegalStateException(
                                "A passkey arrived for an account that does not exist"))));
        passkey.update(record);
        passkeys.save(passkey);
    }

    @Override
    @Transactional(readOnly = true)
    public CredentialRecord findByCredentialId(Bytes credentialId) {
        return passkeys.findByCredentialId(credentialId.getBytes())
                .map(Passkey::asCredentialRecord)
                .orElse(null);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CredentialRecord> findByUserId(Bytes userId) {
        return passkeys.findByUserEntityUserId(userId.getBytes()).stream()
                .map(Passkey::asCredentialRecord)
                .toList();
    }
}
