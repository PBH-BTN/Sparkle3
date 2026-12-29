package com.ghostchu.btn.sparkle.service.signature;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Logical group of signature card variables.", enumAsRef = true)
public enum SignatureVariableCategory {
    USER,
    CAREER,
    VISITOR,
    SIGNATURE_STATS
}
