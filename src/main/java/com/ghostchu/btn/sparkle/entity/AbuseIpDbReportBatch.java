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
@TableName("abuseipdb_report_batches")
@Accessors(chain = true)
public class AbuseIpDbReportBatch {
    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("mode")
    private String mode;

    @TableField("policy_id")
    private Long policyId;

    @TableField("trigger_source")
    private String triggerSource;

    @TableField("dry_run")
    private Boolean dryRun;

    @TableField("status")
    private String status;

    @TableField("total_count")
    private Integer totalCount;

    @TableField("submitted_count")
    private Integer submittedCount;

    @TableField("skipped_count")
    private Integer skippedCount;

    @TableField("failed_count")
    private Integer failedCount;

    @TableField("rate_limit_remaining")
    private Integer rateLimitRemaining;

    @TableField("error_summary")
    private String errorSummary;

    @TableField("operator_id")
    private Long operatorId;

    @TableField("created_at")
    private OffsetDateTime createdAt;

    @TableField("finished_at")
    private OffsetDateTime finishedAt;
}
