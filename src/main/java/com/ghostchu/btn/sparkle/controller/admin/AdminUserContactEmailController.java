package com.ghostchu.btn.sparkle.controller.admin;

import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.PageResult;
import com.ghostchu.btn.sparkle.controller.admin.dto.AdminModels.UserContactEmailAuditView;
import com.ghostchu.btn.sparkle.service.AdminUserContactEmailService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.enums.ParameterIn;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/user-contact-emails")
@RequiredArgsConstructor
public class AdminUserContactEmailController {
    private final AdminUserContactEmailService service;

    @GetMapping
    @Operation(summary = "List contact email audit entries",
            description = "Lists contact email delivery audit entries, most recent first, including sender, recipient, subject "
                    + "and originating request metadata.")
    @ApiResponse(responseCode = "200", description = "Page of email audit records.",
            useReturnTypeSchema = true)
    public PageResult<UserContactEmailAuditView> list(
            @Parameter(name = "page", in = ParameterIn.QUERY,
                description = "One-based page number.")
            @RequestParam(defaultValue = "1") int page,
            @Parameter(name = "size", in = ParameterIn.QUERY,
                description = "Requested page size. The effective size is between 1 and 100.")
            @RequestParam(defaultValue = "20") int size,
            @Parameter(name = "keyword", in = ParameterIn.QUERY,
                description = "Matches the sender or recipient name or email, subject, originating IP address, or user "
                        + "agent.")
            @RequestParam(defaultValue = "") String keyword
    ) {
        return service.list(page, size, keyword);
    }
}
