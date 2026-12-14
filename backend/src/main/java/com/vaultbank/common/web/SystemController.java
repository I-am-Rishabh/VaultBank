package com.vaultbank.common.web;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Clock;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.info.BuildProperties;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A lightweight public endpoint for checking the API, Swagger and the error handler.
 * Liveness and DB health checks are on Actuator: /actuator/health.
 */
@Tag(name = "System", description = "Service metadata")
@RestController
@RequestMapping("/api/v1/system")
@RequiredArgsConstructor
public class SystemController {

    private final ObjectProvider<BuildProperties> buildProperties;
    private final Clock clock;

    @Operation(summary = "Application name, version and server time")
    @SecurityRequirements // public: no JWT needed
    @GetMapping("/info")
    public SystemInfoResponse info() {
        BuildProperties build = buildProperties.getIfAvailable();
        return new SystemInfoResponse(
                "VaultBank",
                build != null ? build.getVersion() : "dev",
                clock.instant(),
                clock.getZone().getId());
    }

    public record SystemInfoResponse(String name, String version, Instant serverTime, String businessTimeZone) {
    }
}
