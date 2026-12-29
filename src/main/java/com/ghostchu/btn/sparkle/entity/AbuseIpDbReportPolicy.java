package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.time.OffsetDateTime;

@Getter
@Setter
@TableName("abuseipdb_report_policies")
@Accessors(chain = true)
public class AbuseIpDbReportPolicy {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("name")
    private String name;

    @TableField("enabled")
    private Boolean enabled;

    @TableField("source_type")
    private String sourceType;

    @TableField("source_key")
    private String sourceKey;

    @TableField("submit_mode")
    private String submitMode;

    @TableField("categories_json")
    private String categoriesJson;

    @TableField("comment_template")
    private String commentTemplate;

    @TableField("min_ban_count")
    private Integer minBanCount;

    @TableField("min_distinct_apps")
    private Integer minDistinctApps;

    @TableField("ban_window_hours")
    private Integer banWindowHours;

    @TableField("include_user_tags")
    private Boolean includeUserTags;

    @TableField("include_subscriptions")
    private Boolean includeSubscriptions;

    @TableField("created_at")
    private OffsetDateTime createdAt;

    @TableField("updated_at")
    private OffsetDateTime updatedAt;
}
