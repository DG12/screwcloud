package fi.mstahv.sensorhub.keys;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface DeviceKeyRepository extends JpaRepository<DeviceKey, Long> {

    Optional<DeviceKey> findByDeviceId(String deviceId);

    @Modifying
    @Query("delete from DeviceKey k where k.deviceId = :deviceId")
    int deleteByDeviceId(String deviceId);
}
