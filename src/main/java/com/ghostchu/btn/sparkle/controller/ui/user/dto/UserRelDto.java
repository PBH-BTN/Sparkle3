package com.ghostchu.btn.sparkle.controller.ui.user.dto;

import com.ghostchu.btn.sparkle.entity.UserRel;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Data;

@AllArgsConstructor
@Data
public class UserRelDto {
    @Schema(description = "Identifier assigned to the linked account by the sign-in provider.")
    private final String platformUserId;
    @Schema(description = "Sign-in provider that owns the linked account.")
    private final String platform;
    @Schema(description = "Email address obtained from the linked provider, if available.")
    private final String platformUserEmail;
    @Schema(description = "Username obtained from the linked provider, if available.")
    private final String platformUserLogin;

    public UserRelDto(UserRel rel){
        this.platform = rel.getPlatform();
        this.platformUserId = rel.getPlatformUserId();
        this.platformUserEmail = rel.getPlatformUserEmail();
        this.platformUserLogin = rel.getPlatformUserLogin();
    }
}
