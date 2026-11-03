package fi.mstahv.sensorhub.ownership;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DeviceOwnerRepository extends JpaRepository<DeviceOwner, Long> {

    Optional<DeviceOwner> findByDeviceId(String deviceId);

    List<DeviceOwner> findByAccountIdOrderByDeviceIdAsc(Long accountId);

    @Query("select o.deviceId from DeviceOwner o where o.deviceId in :deviceIds")
    List<String> findOwnedAmong(Collection<String> deviceIds);

    @Modifying
    @Query("delete from DeviceOwner o where o.deviceId = :deviceId")
    int deleteByDeviceId(String deviceId);
}
