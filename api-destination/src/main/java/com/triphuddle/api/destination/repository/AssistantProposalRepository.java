package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.AssistantProposal;
import com.triphuddle.api.destination.entity.ProposalStatus;
import com.triphuddle.common.repository.BaseJpaRepository;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link AssistantProposal}.
 */
@Repository
public interface AssistantProposalRepository extends BaseJpaRepository<AssistantProposal, UUID> {

    /**
     * Lock a proposal, to decide on it.
     *
     * @param id the ID of the proposal
     * @return the proposal
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from AssistantProposal p where p.id = :id and p.deletedAt is null")
    Optional<AssistantProposal> lockById(@Param("id") UUID id);

    /**
     * Lock open proposals past their time, skipping those another instance holds.
     *
     * @param now the current time
     * @param pageable the batch
     * @return the proposals
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    // -2 is SKIP LOCKED, so instances running the job at once split the work instead of waiting.
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "-2"))
    @Query("""
            select p from AssistantProposal p
            where p.status = com.triphuddle.api.destination.entity.ProposalStatus.PROPOSED and p.expiresAt < :now""")
    List<AssistantProposal> lockExpired(@Param("now") Instant now, Pageable pageable);

    /**
     * Find a plan's proposals in some statuses, newest first, after a cursor.
     *
     * @param planId the plan
     * @param statuses the statuses wanted
     * @param isFirst true for the first page, when the cursor keys are ignored
     * @param at the cursor's creation time
     * @param id the cursor's ID
     * @param limit the page size, plus one
     * @return the proposals
     */
    @Query("""
            select p from AssistantProposal p
            where p.planId = :planId and p.deletedAt is null and p.status in :statuses
              and (:isFirst = true or p.createdAt < :at or (p.createdAt = :at and p.id < :id))
            order by p.createdAt desc, p.id desc
            """)
    List<AssistantProposal> findPage(@Param("planId") UUID planId,
                                     @Param("statuses") Collection<ProposalStatus> statuses,
                                     @Param("isFirst") boolean isFirst, @Param("at") Instant at,
                                     @Param("id") UUID id, Pageable limit);
}
