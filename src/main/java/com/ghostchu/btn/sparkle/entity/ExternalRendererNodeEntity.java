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
@TableName("external_renderer_nodes")
@Accessors(chain = true)
public class ExternalRendererNodeEntity {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    @TableField("name")
    private String name;
    @TableField("base_url")
    private String baseUrl;
    @TableField("public_base_url")
    private String publicBaseUrl;
    @TableField("delivery_mode")
    private String deliveryMode;
    @TableField("secret_key")
    private String secretKey;
    @TableField("base_weight")
    private Integer baseWeight;
    @TableField("timeout_ms")
    private Integer timeoutMs;
    @TableField("enabled")
    private Boolean enabled;
    @TableField("created_at")
    private OffsetDateTime createdAt;
    @TableField("updated_at")
    private OffsetDateTime updatedAt;
}
