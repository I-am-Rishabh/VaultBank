package com.vaultbank.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.info.License;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI at /swagger-ui.html. The "bearerAuth" scheme adds the Authorize button:
 * paste an access token once and every request carries {@code Authorization: Bearer <token>}.
 * Public endpoints (login, register) will opt out with {@code @SecurityRequirements} in phase 2.
 */
@Configuration
public class OpenApiConfig {

    public static final String BEARER_AUTH = "bearerAuth";

    @Bean
    OpenAPI vaultBankOpenApi(@Value("${info.app.name:VaultBank}") String appName) {
        return new OpenAPI()
                .info(new Info()
                        .title(appName + " API")
                        .description("Digital banking: accounts, double-entry ledger, fixed deposits and loans.")
                        .version("v1")
                        .license(new License().name("MIT")))
                .components(new Components()
                        .addSecuritySchemes(BEARER_AUTH, new SecurityScheme()
                                .name(BEARER_AUTH)
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")))
                .addSecurityItem(new SecurityRequirement().addList(BEARER_AUTH));
    }
}
