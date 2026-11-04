package fi.mstahv.sensorhub.admin;

import java.lang.management.ManagementFactory;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

import javax.sql.DataSource;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the administrator's page shows of the whole installation: a few totals
 * and every device anybody knows of.
 *
 * <p>Plain SQL over several tables rather than a walk through the stores: these
 * are aggregates across everybody, which no store answers and none should.
 * Read-only, and nothing here is a reading — when a device last reported, not
 * what it said, so a Strong device's numbers stay its accounts' own.
 */
@Service
@Transactional(readOnly = true)
public class SystemOverview {

    private final JdbcClient jdbc;

    SystemOverview(DataSource dataSource) {
        this.jdbc = JdbcClient.create(dataSource);
        /*
           The JVM reports CPU load since its previous reading, and the first
           one has nothing to compare with: it says 0. Taking one now means the
           administrator's first look shows a real number.
        */
        if (ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.OperatingSystemMXBean os) {
            os.getProcessCpuLoad();
            os.getCpuLoad();
        }
    }

    /** The totals at the top of the page. */
    public record Statistics(long devices, long devicesReportingToday, long samples, long accounts,
                             long browsers, long databaseBytes) {
    }

    /**
     * One device: anything that has sent a reading, is owned, or is on
     * somebody's list.
     *
     * @param lastReading null for a device that has never reported
     * @param browsers how many browsers list it
     */
    public record DeviceRow(String deviceId, String name, String owner, String accessLevel,
                            boolean encrypted, Instant lastReading, long samples, long browsers) {
    }

    /**
     * This server process and the machine — or container — it runs in.
     *
     * @param processCpu this JVM's share of all processors over the last moment,
     *        0 to 1; negative where the platform cannot tell
     * @param systemCpu the whole machine's (or container's) load, likewise
     * @param memoryTotal the machine's memory, as the JVM sees it — a container's
     *        limit inside one
     */
    public record Server(long heapUsed, long heapMax, double processCpu, double systemCpu,
                         int processors, long memoryTotal, long memoryFree, Duration uptime) {
    }

    /** Read from the JVM, not the database; outside the transaction it does not need. */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public Server server() {
        Runtime runtime = Runtime.getRuntime();
        long heapUsed = runtime.totalMemory() - runtime.freeMemory();
        double processCpu = -1;
        double systemCpu = -1;
        long memoryTotal = -1;
        long memoryFree = -1;
        if (ManagementFactory.getOperatingSystemMXBean()
                instanceof com.sun.management.OperatingSystemMXBean os) {
            processCpu = os.getProcessCpuLoad();
            systemCpu = os.getCpuLoad();
            memoryTotal = os.getTotalMemorySize();
            memoryFree = os.getFreeMemorySize();
        }
        return new Server(heapUsed, runtime.maxMemory(), processCpu, systemCpu,
                runtime.availableProcessors(), memoryTotal, memoryFree,
                Duration.ofMillis(ManagementFactory.getRuntimeMXBean().getUptime()));
    }

    public Statistics statistics(Instant now) {
        Timestamp dayAgo = Timestamp.from(now.minusSeconds(86_400));
        return jdbc.sql("""
                        select
                          (select count(distinct device_id) from measurement_sample) as devices,
                          (select count(distinct device_id) from measurement_sample
                             where received_at > :dayAgo) as reporting,
                          (select count(*) from measurement_sample) as samples,
                          (select count(*) from user_account) as accounts,
                          (select count(*) from client_activity) as browsers,
                          pg_database_size(current_database()) as bytes
                        """)
                .param("dayAgo", dayAgo)
                .query((rs, row) -> new Statistics(rs.getLong("devices"), rs.getLong("reporting"),
                        rs.getLong("samples"), rs.getLong("accounts"), rs.getLong("browsers"),
                        rs.getLong("bytes")))
                .single();
    }

    /** Most recently heard from first; those never heard from last. */
    public List<DeviceRow> devices() {
        return jdbc.sql("""
                        with readings as (
                          select device_id, max(received_at) as last_reading, count(*) as samples
                          from measurement_sample group by device_id),
                        listed as (
                          select device_id, count(*) as browsers from client_device group by device_id),
                        known as (
                          select device_id from readings
                          union select device_id from device_owner
                          union select device_id from listed)
                        select k.device_id, s.name, a.username as owner, o.access_level,
                               dk.current_key is not null as encrypted,
                               r.last_reading, coalesce(r.samples, 0) as samples,
                               coalesce(l.browsers, 0) as browsers
                        from known k
                        left join readings r on r.device_id = k.device_id
                        left join listed l on l.device_id = k.device_id
                        left join device_settings s on s.device_id = k.device_id
                        left join device_owner o on o.device_id = k.device_id
                        left join user_account a on a.id = o.account_id
                        left join device_key dk on dk.device_id = k.device_id
                        order by r.last_reading desc nulls last, k.device_id
                        """)
                .query((rs, row) -> {
                    Timestamp last = rs.getTimestamp("last_reading");
                    return new DeviceRow(rs.getString("device_id"), rs.getString("name"),
                            rs.getString("owner"), rs.getString("access_level"),
                            rs.getBoolean("encrypted"), last == null ? null : last.toInstant(),
                            rs.getLong("samples"), rs.getLong("browsers"));
                })
                .list();
    }
}
