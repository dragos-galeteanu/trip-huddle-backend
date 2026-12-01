package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.AssistantProposal;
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
}
