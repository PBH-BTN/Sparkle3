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

import java.io.Serial;
import java.io.Serializable;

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
@TableName(value = "rules", autoResultMap = true)
@Accessors(chain = true)
public class Rule implements Serializable {
    @Serial
    private static final long serialVersionUID = 1L;

    @Schema(description = "Id.")
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @Schema(description = "Category.")
    @TableField("category")
    private String category;

    @Schema(description = "Content.")
    @TableField("content")
    private String content;

    @Schema(description = "Type.")
    @TableField("type")
    private String type;
}
