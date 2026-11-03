package fi.mstahv.sensorhub.account;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PasskeyRepository extends JpaRepository<Passkey, Long> {

    Optional<Passkey> findByCredentialId(byte[] credentialId);

    List<Passkey> findByUserEntityUserId(byte[] userEntityUserId);

    List<Passkey> findByAccountIdOrderByCreatedAsc(Long accountId);

    long countByAccountId(Long accountId);
}
