package com.ghostchu.btn.sparkle.controller.admin.dto;

import java.time.OffsetDateTime;
import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

public final class IpQueryCommentAdminModels {
    private IpQueryCommentAdminModels() {
    }

    public record AdminCommentRow(
            @Schema(description = "Id.")
            long id,
            @Schema(description = "Network.")
            String network,
            @Schema(description = "Parent Comment Id.")
            Long parentCommentId,
            @Schema(description = "Author User Id.")
            String authorUserId,
            @Schema(description = "Author Nickname.")
            String authorNickname,
            @Schema(description = "Author Avatar Url.")
            String authorAvatarUrl,
            @Schema(description = "Content.")
            String content,
            @Schema(description = "Revision.")
            int revision,
            @Schema(description = "Moderation Status.")
            String moderationStatus,
            @Schema(description = "Moderation Reason.")
            String moderationReason,
            @Schema(description = "Review Generation.")
            long reviewGeneration,
            @Schema(description = "Author Ip.")
            String authorIp,
            @Schema(description = "Author User Agent.")
            String authorUserAgent,
            @Schema(description = "Anonymized.")
            boolean anonymized,
            @Schema(description = "Deleted.")
            boolean deleted,
            @Schema(description = "Latest Job Status.")
            String latestJobStatus,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt,
            @Schema(description = "When the resource was last updated.")
            OffsetDateTime updatedAt,
            @Schema(description = "Deleted At as an ISO 8601 date-time.")
            OffsetDateTime deletedAt
    ) {
        public AdminCommentRow forModerator() {
            return new AdminCommentRow(id, network, parentCommentId, authorUserId, null, null, content, revision,
                    moderationStatus, moderationReason, reviewGeneration, null, null, anonymized, deleted,
                    latestJobStatus, createdAt, updatedAt, deletedAt);
        }
    }

    public record AdminCommentRevisionView(
            @Schema(description = "Revision.")
            int revision,
            @Schema(description = "Content.")
            String content,
            @Schema(description = "Moderation Status.")
            String moderationStatus,
            @Schema(description = "Moderation Reason.")
            String moderationReason,
            @Schema(description = "Editor User Id.")
            String editorUserId,
            @Schema(description = "Editor Nickname.")
            String editorNickname,
            @Schema(description = "Editor Ip.")
            String editorIp,
            @Schema(description = "Editor User Agent.")
            String editorUserAgent,
            @Schema(description = "When the resource was created.")
            OffsetDateTime createdAt
    ) {
        public AdminCommentRevisionView forModerator() {
            return new AdminCommentRevisionView(revision, content, moderationStatus, moderationReason,
                    editorUserId, null, null, null, createdAt);
        }
    }

    public record AdminCommentDetail(
            @Schema(description = "Comment.")
            AdminCommentRow comment,
            @Schema(description = "Revisions.")
            List<AdminCommentRevisionView> revisions
    ) {
        public AdminCommentDetail forModerator() {
            return new AdminCommentDetail(comment.forModerator(),
                    revisions.stream().map(AdminCommentRevisionView::forModerator).toList());
        }
    }

    public record AdminCommentCreateRequest(
            @Schema(description = "Network.")
            String network,
            @Schema(description = "Content.", requiredMode = Schema.RequiredMode.REQUIRED)
            String content,
            @Schema(description = "Optional Sparkle user ID as a decimal string.")
            String authorUserId,
            @Schema(description = "Initial moderation state. PENDING requires enabled AI moderation.")
            String moderationStatus,
            @Schema(description = "Moderation Reason.")
            String moderationReason
    ) {
    }

    public record AdminCommentUpdateRequest(
            @Schema(description = "Optional current revision from the previous read.")
            Integer revision,
            @Schema(description = "Content.")
            String content,
            @Schema(description = "Moderation Status.")
            String moderationStatus,
            @Schema(description = "Moderation Reason.")
            String moderationReason
    ) {
    }
}
