package com.ghostchu.btn.sparkle.controller.debug;

import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;


@RestController
public class MyIPDebugController {
    @Autowired
    protected HttpServletRequest request;


    @Operation(
            summary = "Read the caller's observed address",
            description = "Returns the source IPv4 or IPv6 address observed by Sparkle after its request forwarding configuration. Requires an administrator.")
    @ApiResponse(
            responseCode = "200",
            description = "The server-observed source address as plain text.",
            content = @Content(mediaType = "text/plain", schema = @Schema(type = "string", example = "192.0.2.1")))
    @ApiResponse(
            responseCode = "302",
            description = "Anonymous callers are redirected to login. Authenticated callers without administrator access are redirected to the homepage.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @GetMapping("/debug/myip")
    public ResponseEntity<@NotNull String> myip() {
        return ResponseEntity.ok(request.getRemoteAddr());
    }
}

