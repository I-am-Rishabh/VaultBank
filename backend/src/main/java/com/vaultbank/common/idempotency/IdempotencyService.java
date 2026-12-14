package com.vaultbank.common.idempotency;

import com.vaultbank.common.exception.ConflictException;
import com.vaultbank.common.util.HashUtils;
import java.time.Clock;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Exactly-once semantics for money-moving requests, keyed by the client's Idempotency-Key header.
 * <p>
 * The key is claimed, the action runs, and the response is stored, all in the <b>caller's</b>
 * DB transaction (propagation MANDATORY). So it is atomic: either the money moved AND the key
 * records the response, or neither happened. There is no window where money moved but a retry
 * would not know it.
 * <ul>
 *   <li>Same key and same request: the stored response is returned; money never moves twice.</li>
 *   <li>Same key, different request: 409. That is a client bug, and guessing would be dangerous.</li>
 *   <li>The action fails (e.g. insufficient funds): everything rolls back, key included, so the
 *       client may retry with the same key once the problem is fixed.</li>
 * </ul>
 * Keys are scoped per user: two customers can never collide or read each other's responses.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IdempotencyService {

    private final IdempotencyRepository repository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    @Transactional(propagation = Propagation.MANDATORY)
    public <T> IdempotentResult<T> execute(Long userId, String key, String operation, Object request,
                                           Class<T> responseType, Supplier<T> action) {
        String requestHash = HashUtils.sha256Hex(operation + ':' + jsonMapper.writeValueAsString(request));

        if (repository.tryClaim(userId, key, operation, requestHash, clock.instant()) == 0) {
            IdempotencyRecord existing = repository.findByUserIdAndIdempotencyKey(userId, key)
                    .orElseThrow(() -> new IllegalStateException("Idempotency key vanished after conflict"));
            if (!existing.getOperation().equals(operation) || !existing.getRequestHash().equals(requestHash)) {
                throw new ConflictException("This Idempotency-Key was already used for a different request");
            }
            if (existing.getResponseBody() == null) {
                throw new ConflictException("A request with this Idempotency-Key is still being processed");
            }
            log.info("Replaying idempotent {} for user {} (key {})", operation, userId, key);
            return IdempotentResult.replayed(jsonMapper.readValue(existing.getResponseBody(), responseType));
        }

        T response = action.get();
        repository.storeResponse(userId, key, jsonMapper.writeValueAsString(response));
        return IdempotentResult.fresh(response);
    }
}
