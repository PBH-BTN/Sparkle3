package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ghostchu.btn.sparkle.converter.JsonbTypeHandler;
import com.ghostchu.btn.sparkle.util.SuspensionStatus;
import lombok.Getter;
import lombok.Setter;
import lombok.ToString;
import lombok.experimental.Accessors;

import java.io.Serial;
import java.io.Serializable;
import java.net.InetAddress;
import java.time.OffsetDateTime;
import java.util.List;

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
@TableName(value = "userapp", autoResultMap = true)
@Accessors(chain = true)
public class Userapp implements Serializable {

    @Serial
    private static final long serialVersionUID = 1L;

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("app_id")
    private String appId;

    @TableField("app_secret")
    private String appSecret;

    @TableField(value = "created_at")
    private OffsetDateTime createdAt;

    @TableField("owner")
    private Long owner;

    @TableField(value = "banned_at", updateStrategy = FieldStrategy.NEVER)
    private OffsetDateTime bannedAt;

    @TableField(value = "banned_reason", updateStrategy = FieldStrategy.NEVER)
    private String bannedReason;

    @TableField(value = "unban_at", updateStrategy = FieldStrategy.NEVER)
    private OffsetDateTime unbanAt;

    @TableField("comment")
    private String comment;

    @TableField(condition = "delete_at")
    private OffsetDateTime deleteAt;

    @TableField("installation_id")
    private String installationId;

    @TableField("create_ip")
    private InetAddress createIp;

    @TableField("last_seen_at")
    private OffsetDateTime lastSeenAt;

    @TableField("last_user_agent")
    private String lastUserAgent;

    @TableField("btn_bypass")
    private Boolean btnBypass;

    @TableField("use_managed_rules")
    private Boolean useManagedRules;

    @TableField("rule_filter_mode")
    private String ruleFilterMode;

    @TableField(value = "rule_filter_sets", typeHandler = JsonbTypeHandler.class)
    private List<String> ruleFilterSets;

    @TableField(exist = false)
    private Long banCount;

    public boolean isSuspended() {
        return SuspensionStatus.isActive(bannedAt, unbanAt, OffsetDateTime.now());
    }
}
