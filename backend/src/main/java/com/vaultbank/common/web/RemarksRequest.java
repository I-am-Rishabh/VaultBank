package com.vaultbank.common.web;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** The reason an admin gives for a decision (review, freeze, ...). Mandatory: it goes into the audit log. */
public record RemarksRequest(
        @Schema(example = "Verified with the customer by phone")
        @NotBlank @Size(max = 500) String remarks) {
}
