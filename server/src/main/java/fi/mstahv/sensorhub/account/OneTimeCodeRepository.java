package fi.mstahv.sensorhub.account;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface OneTimeCodeRepository extends JpaRepository<OneTimeCode, Long> {

    Optional<OneTimeCode> findByCodeHash(String codeHash);

    List<OneTimeCode> findByPurposeAndDeviceId(OneTimeCode.Purpose purpose, String deviceId);

    @Modifying
    @Query("delete from OneTimeCode c where c.expiresAt < :now")
    int deleteExpired(Instant now);
}
