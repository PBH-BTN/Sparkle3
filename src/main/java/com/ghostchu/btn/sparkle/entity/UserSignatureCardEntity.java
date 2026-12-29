package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ghostchu.btn.sparkle.converter.JsonbStringTypeHandler;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.time.OffsetDateTime;

@Getter
@Setter
@TableName(value = "user_signature_cards", autoResultMap = true)
@Accessors(chain = true)
public class UserSignatureCardEntity {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    @TableField("public_token")
    private String publicToken;
    @TableField("user_id")
    private Long userId;
    @TableField("template_id")
    private Long templateId;
    @TableField("title")
    private String title;
    @TableField(value = "slot_bindings", typeHandler = JsonbStringTypeHandler.class)
    private String slotBindings;
    @TableField(value = "custom_options", typeHandler = JsonbStringTypeHandler.class)
    private String customOptions;
    @TableField("enabled")
    private Boolean enabled;
    @TableField("view_count")
    private Long viewCount;
    @TableField("click_count")
    private Long clickCount;
    @TableField("config_version")
    private Integer configVersion;
    @TableField("created_at")
    private OffsetDateTime createdAt;
    @TableField("updated_at")
    private OffsetDateTime updatedAt;
}
