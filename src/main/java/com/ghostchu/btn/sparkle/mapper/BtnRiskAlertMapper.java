package com.ghostchu.btn.sparkle.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Mapper
public interface BtnRiskAlertMapper {
    record GeoIpObservationItem(
            long applicationId,
            OffsetDateTime observedAt,
            int addressFamily,
            String country,
            String province
    ) {
    }

    record GeoIpObservationRow(
            long id,
            long applicationId,
            OffsetDateTime observedAt,
            int addressFamily,
            String country,
            String province,
            boolean pending
    ) {
    }

    record BypassAlertCheckpointRow(long recipientId, long applicationId, String matchFingerprint) {
    }

    boolean tryAdvisoryXactLock(@Param("lockName") String lockName);

    boolean acquireAdvisoryXactLock(@Param("lockName") String lockName);

    int insertGeoIpObservationsBatch(@Param("items") List<GeoIpObservationItem> items);

    List<GeoIpObservationRow> scanGeoIpObservationBatch(
            @Param("batchSize") int batchSize,
            @Param("windowMillis") long windowMillis
    );

    int markGeoIpObservationsProcessed(@Param("ids") List<Long> ids);

    int reserveGeoIpDelivery(
            @Param("appId") long appId,
            @Param("recipientId") long recipientId,
            @Param("family") int family,
            @Param("now") OffsetDateTime now,
            @Param("cooldownCutoff") OffsetDateTime cooldownCutoff
    );

    int cleanupGeoIpObservationsBatch(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);

    int cleanupGeoIpDeliveriesBatch(@Param("cutoff") OffsetDateTime cutoff, @Param("limit") int limit);

    List<BypassAlertCheckpointRow> listBypassAlertCheckpoints();

    int deleteBypassAlertCheckpointsBatch(@Param("items") List<BypassAlertCheckpointRow> items);

    int insertBypassAlertCheckpointsBatch(@Param("items") List<BypassAlertCheckpointRow> items);

    boolean existsUserMessageByDispatchId(@Param("dispatchId") UUID dispatchId);
}
