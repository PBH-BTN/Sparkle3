package com.ghostchu.btn.sparkle.controller.whatthefuck;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.jetbrains.annotations.NotNull;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class AnnounceController {
    @Operation(
            summary = "Return an unsupported tracker response",
            description = "Compatibility response for BitTorrent tracker announce traffic. Authenticated requests receive a bencoded failure "
                    + "dictionary with the retry policy set to never. Unauthenticated browser requests are redirected to login.")
    @ApiResponse(
            responseCode = "302",
            description = "Redirects an anonymous browser to the login page.",
            content = @Content,
            headers = @Header(
                name = "Location",
                description = "Redirect target URI.",
                schema = @Schema(type = "string", format = "uri-reference")))
    @ApiResponse(
            responseCode = "400",
            description = "Bencoded failure reason and retry policy. No announce is processed.",
            content = @Content(
                mediaType = "text/plain",
                schema = @Schema(type = "string"),
                examples = @ExampleObject(value = "d14:failure reason23:This is not a tracker.e15:retry in nevere")))
    @GetMapping(value = {"/announce", "/tracker/announce"})
    public ResponseEntity<@NotNull String> handleAnnounce() {
        // return a bencoded string that idencate this not a tracker, with retry in never
        return ResponseEntity.badRequest().contentType(MediaType.TEXT_PLAIN).body("d14:failure reason23:This is not a tracker.e15:retry in nevere");
    }
}
