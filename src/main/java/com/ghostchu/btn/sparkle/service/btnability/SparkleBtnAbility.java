package com.ghostchu.btn.sparkle.service.btnability;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;

public interface SparkleBtnAbility {
    @JsonProperty("config_key")
    @Schema(description = "Protocol name used to identify this BTN capability.")
    String getConfigKey();

    @JsonIgnore
    default boolean isEnabled() {
        return true;
    }
}
