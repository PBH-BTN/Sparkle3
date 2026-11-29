package com.ghostchu.btn.sparkle.controller.ui.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

public final class MailUnsubscribeModels {
    private MailUnsubscribeModels() { }

    public record Option(
            @Schema(description = "Category.")
            String category,
            @Schema(description = "Email Enabled.")
            boolean emailEnabled
        ) { }

    public record Update(
            @Schema(description = "Categories.")
            List<String> categories
        ) { }
}
