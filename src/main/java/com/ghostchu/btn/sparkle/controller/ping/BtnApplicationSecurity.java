package com.ghostchu.btn.sparkle.controller.ping;

import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirementEntry;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@SecurityRequirements({
        @SecurityRequirement(combine = {
                @SecurityRequirementEntry(name = "BtnAppId"),
                @SecurityRequirementEntry(name = "BtnAppSecret")
        }),
        @SecurityRequirement(combine = {
                @SecurityRequirementEntry(name = "BtnAppId"),
                @SecurityRequirementEntry(name = "BtnAppSecret"),
                @SecurityRequirementEntry(name = "BtnInstallationId")
        }),
        @SecurityRequirement(name = "BtnLegacyBearer"),
        @SecurityRequirement(name = "BtnLegacyAuthentication"),
        @SecurityRequirement(combine = {
                @SecurityRequirementEntry(name = "BtnLegacyAppId"),
                @SecurityRequirementEntry(name = "BtnLegacyAppSecret")
        }),
        @SecurityRequirement(combine = {
                @SecurityRequirementEntry(name = "BtnQueryAppId"),
                @SecurityRequirementEntry(name = "BtnQueryAppSecret")
        }),
        @SecurityRequirement(combine = {
                @SecurityRequirementEntry(name = "BtnQueryAppId"),
                @SecurityRequirementEntry(name = "BtnQueryAppSecret"),
                @SecurityRequirementEntry(name = "BtnQueryInstallationId")
        })
})
@interface BtnApplicationSecurity {
}
