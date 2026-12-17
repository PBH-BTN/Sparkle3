package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.time.OffsetDateTime;

@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("geoip_permissive_entries")
public class GeoIpPermissiveEntry {
    @Schema(description = "Id.")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "Two-letter uppercase ISO country code.")
    @TableField("country_code")
    private String countryCode;

    @Schema(description = "Optional province or state name. Empty string matches the entire country.")
    private String province;

    @Schema(description = "Optional city name. Empty string matches all cities within the country or province.")
    private String city;

    @Schema(description = "Whether this region contributes heartbeat IPs to the permissive list.")
    private Boolean enabled;

    @Schema(description = "Number of unique IPv4 heartbeat addresses matched in the last generation.")
    @TableField("ipv4_count")
    private Integer ipv4Count;

    @Schema(description = "Number of unique IPv6 heartbeat addresses matched in the last generation.")
    @TableField("ipv6_count")
    private Integer ipv6Count;

    @Schema(description = "Last Generated At as an ISO 8601 date-time.")
    @TableField("last_generated_at")
    private OffsetDateTime lastGeneratedAt;

    @Schema(description = "When the resource was created.")
    @TableField("created_at")
    private OffsetDateTime createdAt;

    @Schema(description = "When the resource was last updated.")
    @TableField("updated_at")
    private OffsetDateTime updatedAt;

    @Schema(description = "Created By.")
    @TableField("created_by")
    private Long createdBy;

    @Schema(description = "Updated By.")
    @TableField("updated_by")
    private Long updatedBy;
}
