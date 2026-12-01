package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.AssistantRequest;
import com.triphuddle.common.repository.BaseJpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link AssistantRequest}.
 */
@Repository
public interface AssistantRequestRepository extends BaseJpaRepository<AssistantRequest, UUID> {

    /**
     * Check if a request was already taken.
     *
     * @param requestId api-chat's ID of the request
     * @return true if it was
     */
    boolean existsByRequestId(UUID requestId);

    /**
     * Lock a request, for its answer.
     *
     * @param requestId api-chat's ID of the request
     * @return the request
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from AssistantRequest r where r.requestId = :requestId")
    Optional<AssistantRequest> lockByRequestId(@Param("requestId") UUID requestId);
}
