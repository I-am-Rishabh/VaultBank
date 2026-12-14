package com.vaultbank.audit;

import com.vaultbank.audit.dto.AuditLogResponse;
import com.vaultbank.common.web.ClientInfo;
import com.vaultbank.common.web.PageResponse;
import com.vaultbank.common.web.Pageables;
import com.vaultbank.user.User;
import com.vaultbank.user.UserRepository;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Writes and reads the audit trail.
 * <p>
 * {@link #record} joins the caller's transaction (REQUIRED): the audit row commits or rolls
 * back together with the action it describes. Services call it INSIDE their idempotent block,
 * so a replayed request is not audited twice. Outside a transaction (a failed login, a job
 * summary) it simply runs in its own.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private static final Set<String> SORTABLE = Set.of("occurredAt");
    private static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "occurredAt");

    private final AuditLogRepository repository;
    private final UserRepository userRepository;
    private final Clock clock;

    @Transactional
    public void record(AuditEvent event) {
        ClientInfo client = ClientInfo.current();
        repository.save(new AuditLog(event, clock.instant(), client.ipAddress(), client.userAgent()));
    }

    /** Admin search. Dates are bank days: from and to are both inclusive. */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(Long actorId, AuditAction action, AuditEntityType entityType,
                                                 String entityId, LocalDate from, LocalDate to, Pageable pageable) {
        Specification<AuditLog> spec = AuditLogSpecifications.any();
        if (actorId != null) {
            spec = spec.and(AuditLogSpecifications.actor(actorId));
        }
        if (action != null) {
            spec = spec.and(AuditLogSpecifications.action(action));
        }
        if (entityType != null) {
            spec = spec.and(AuditLogSpecifications.entityType(entityType));
        }
        if (entityId != null && !entityId.isBlank()) {
            spec = spec.and(AuditLogSpecifications.entityId(entityId.trim()));
        }
        if (from != null) {
            spec = spec.and(AuditLogSpecifications.occurredFrom(from.atStartOfDay(clock.getZone()).toInstant()));
        }
        if (to != null) {
            spec = spec.and(AuditLogSpecifications.occurredBefore(to.plusDays(1).atStartOfDay(clock.getZone()).toInstant()));
        }
        return toPage(repository.findAll(spec, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)));
    }

    /** A customer's own activity (logins, transfers, ...): helps them spot use they don't recognise. */
    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> forActor(Long actorId, Pageable pageable) {
        return toPage(repository.findByActorId(actorId, Pageables.sanitize(pageable, SORTABLE, DEFAULT_SORT)));
    }

    /** Resolves actor emails for the whole page in ONE query (no N+1). */
    private PageResponse<AuditLogResponse> toPage(Page<AuditLog> page) {
        Set<Long> actorIds = page.getContent().stream().map(AuditLog::getActorId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<Long, String> emails = userRepository.findAllById(actorIds).stream()
                .collect(Collectors.toMap(User::getId, User::getEmail));
        Function<AuditLog, AuditLogResponse> mapper = log -> new AuditLogResponse(log.getId(), log.getOccurredAt(),
                log.getActorId(), emails.get(log.getActorId()), log.getAction(), log.getEntityType(),
                log.getEntityId(), log.getAmount(), log.getIpAddress(), log.getUserAgent(), log.getDetails());
        return PageResponse.from(page, mapper);
    }
}
