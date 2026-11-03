package fi.mstahv.sensorhub.account;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface AccountClientRepository extends JpaRepository<AccountClient, Long> {

    Optional<AccountClient> findByClientId(String clientId);

    List<AccountClient> findByAccountIdOrderByLinkedAtAsc(Long accountId);

    @Query("select c.clientId from AccountClient c where c.accountId in :accountIds")
    List<String> findClientIdsOfAccounts(Collection<Long> accountIds);

    @Modifying
    @Query("delete from AccountClient c where c.clientId in :clientIds")
    int deleteByClientIdIn(Collection<String> clientIds);
}
