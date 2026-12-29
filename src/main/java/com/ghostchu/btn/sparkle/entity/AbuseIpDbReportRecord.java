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
@TableName("abuseipdb_report_records")
@Accessors(chain = true)
public class AbuseIpDbReportRecord {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("batch_id")
    private Long batchId;

    @TableField("policy_id")
    private Long policyId;

    @TableField("ip")
    private String ip;

    @TableField("source_type")
    private String sourceType;

    @TableField("source_name")
    private String sourceName;

    @TableField("categories_json")
    private String categoriesJson;

    @TableField("comment")
    private String comment;

    @TableField("status")
    private String status;

    @TableField("error_summary")
    private String errorSummary;

    @TableField("operator_id")
    private Long operatorId;

    @TableField("created_at")
    private OffsetDateTime createdAt;

    @TableField("reported_at")
    private OffsetDateTime reportedAt;
}
