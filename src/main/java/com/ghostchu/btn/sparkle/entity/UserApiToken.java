package com.ghostchu.btn.sparkle.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import lombok.experimental.Accessors;

import java.time.OffsetDateTime;
import java.util.UUID;

@Getter
@Setter
@Accessors(chain = true)
@TableName("user_api_tokens")
public class UserApiToken {
    @TableId(type = IdType.INPUT)
    private UUID id;
    private Long userId;
    private String name;
    private String prefix;
    @TableField(select = false)
    private String tokenHash;
    private OffsetDateTime createdAt;
    private OffsetDateTime expiresAt;
}
