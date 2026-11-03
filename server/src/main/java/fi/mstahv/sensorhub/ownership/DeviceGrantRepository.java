package fi.mstahv.sensorhub.ownership;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DeviceGrantRepository extends JpaRepository<DeviceGrant, Long> {

    Optional<DeviceGrant> findByDeviceIdAndAccountId(String deviceId, Long accountId);

    List<DeviceGrant> findByDeviceIdOrderByOfferedAtAsc(String deviceId);

    List<DeviceGrant> findByAccountIdOrderByDeviceIdAsc(Long accountId);

    @Query("select g.accountId from DeviceGrant g where g.deviceId = :deviceId and g.acceptedAt is not null")
    List<Long> findAcceptedAccounts(String deviceId);

    @Modifying
    @Query("delete from DeviceGrant g where g.deviceId = :deviceId")
    int deleteByDeviceId(String deviceId);
}
