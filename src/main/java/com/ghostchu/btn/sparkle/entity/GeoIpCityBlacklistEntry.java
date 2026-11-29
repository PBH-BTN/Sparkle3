package com.ghostchu.btn.sparkle.entity;

import io.swagger.v3.oas.annotations.media.Schema;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.time.OffsetDateTime;

@Getter
@Setter
@ToString
@Accessors(chain = true)
@TableName("geoip_city_blacklist_entries")
public class GeoIpCityBlacklistEntry {
    @Schema(description = "Id.")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "Country Code.")
    @TableField("country_code")
    private String countryCode;

    @Schema(description = "Province.")
    private String province;

    @Schema(description = "City.")
    private String city;

    @Schema(description = "Enabled.")
    private Boolean enabled;

    @Schema(description = "Ipv4 Cidr Count.")
    @TableField("ipv4_cidr_count")
    private Integer ipv4CidrCount;

    @Schema(description = "Ipv6 Cidr Count.")
    @TableField("ipv6_cidr_count")
    private Integer ipv6CidrCount;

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
