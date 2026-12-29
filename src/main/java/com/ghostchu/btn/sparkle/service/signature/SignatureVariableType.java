package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Strongly typed signature card variable/slot data type.", enumAsRef = true)
public enum SignatureVariableType {
    TEXT,
    NUMBER,
    BYTES,
    DURATION,
    IMAGE
}
