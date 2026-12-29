package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.ghostchu.btn.sparkle.converter.JsonbStringTypeHandler;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

@Getter
@Setter
@TableName(value = "signature_templates", autoResultMap = true)
@Accessors(chain = true)
public class SignatureTemplateEntity {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;
    @TableField("code")
    private String code;
    @TableField("name")
    private String name;
    @TableField("description")
    private String description;
    @TableField("width")
    private Integer width;
    @TableField("height")
    private Integer height;
    @TableField("scale_factor")
    private BigDecimal scaleFactor;
    @TableField("output_format")
    private String outputFormat;
    @TableField(value = "slots_schema", typeHandler = JsonbStringTypeHandler.class)
    private String slotsSchema;
    @TableField("html_template")
    private String htmlTemplate;
    @TableField("css_content")
    private String cssContent;
    @TableField("js_content")
    private String jsContent;
    @TableField("built_in")
    private Boolean builtIn;
    @TableField("enabled")
    private Boolean enabled;
    @TableField("sort_order")
    private Integer sortOrder;
    @TableField("version")
    private Integer version;
    @TableField("created_at")
    private OffsetDateTime createdAt;
    @TableField("updated_at")
    private OffsetDateTime updatedAt;
}
