package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ghostchu.btn.sparkle.converter.JsonbTypeHandler;
import com.ghostchu.btn.sparkle.util.ipdb.IPGeoData;
import com.ghostchu.btn.sparkle.util.ipdb.StoredPeerGeoIp;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.net.InetAddress;
import java.time.OffsetDateTime;

/**
 * <p>
 *
 * </p>
 *
 * @author Ghost_chu
 * @since 2025-11-29
 */
@Getter
@Setter
@ToString
@TableName(value = "userapps_heartbeat", autoResultMap = true)
@Accessors(chain = true)
public class UserappsHeartbeat implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.INPUT)
    private Long id;

    @TableField("userapp_id")
    private Long userappId;

    @TableField("ip")
    private InetAddress ip;

    @TableField(value = "first_seen_at")
    private OffsetDateTime firstSeenAt;

    @TableField(value = "last_seen_at")
    private OffsetDateTime lastSeenAt;

    @TableField(value = "geoip", typeHandler = JsonbTypeHandler.class)
    private StoredPeerGeoIp geoip;

    // Older rows can have region names but no city code. Only the permissive list needs these names.
    @TableField(exist = false)
    private IPGeoData.CityData legacyCity;

}
