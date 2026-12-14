package com.vaultbank.audit;

import com.vaultbank.audit.dto.AuditLogResponse;
import com.vaultbank.common.security.AuthenticatedUser;
import com.vaultbank.common.web.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "Audit log")
@RestController
@RequiredArgsConstructor
public class AuditController {

    private final AuditService auditService;

    @Operation(summary = "Your own recent activity: logins, payments, deposits, loans")
    @GetMapping("/api/v1/users/me/activity")
    public PageResponse<AuditLogResponse> myActivity(@AuthenticationPrincipal AuthenticatedUser me,
                                                     @ParameterObject @PageableDefault(size = 20) Pageable pageable) {
        return auditService.forActor(me.id(), pageable);
    }

    @Operation(summary = "Admin: search the audit log (all filters optional; dates are inclusive bank days)")
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping("/api/v1/admin/audit-logs")
    public PageResponse<AuditLogResponse> search(
            @RequestParam(required = false) Long actorId,
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) AuditEntityType entityType,
            @RequestParam(required = false) String entityId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @ParameterObject @PageableDefault(size = 50) Pageable pageable) {
        return auditService.search(actorId, action, entityType, entityId, from, to, pageable);
    }
}
