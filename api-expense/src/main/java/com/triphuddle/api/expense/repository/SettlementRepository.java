package com.triphuddle.api.expense.repository;

import com.triphuddle.api.expense.entity.Settlement;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link Settlement}.
 */
@Repository
public interface SettlementRepository extends BaseJpaRepository<Settlement, UUID> {

    /**
     * Find the settlement a request already recorded.
     *
     * @param clientRequestId the client's ID of the request
     * @return the settlement
     */
    Optional<Settlement> findByClientRequestId(UUID clientRequestId);

    /**
     * Find a plan's live settlements, the newest first.
     *
     * @param planId the plan
     * @return the settlements
     */
    List<Settlement> findByPlanIdAndDeletedAtIsNullOrderByCreatedAtDesc(UUID planId);

    /**
     * Find the plans with a live settlement a user paid or received.
     *
     * @param userId the user
     * @return the plans
     */
    @Query("""
            select distinct s.planId from Settlement s
            where s.deletedAt is null and (s.fromUserId = :userId or s.toUserId = :userId)""")
    List<UUID> findPlanIdsInvolving(@Param("userId") UUID userId);

    /**
     * Check if a user paid or received a live settlement of a plan.
     *
     * @param planId the plan
     * @param userId the user
     * @return true if they did
     */
    @Query("""
            select count(s) > 0 from Settlement s where s.planId = :planId and s.deletedAt is null
              and (s.fromUserId = :userId or s.toUserId = :userId)""")
    boolean isInvolved(@Param("planId") UUID planId, @Param("userId") UUID userId);

    /**
     * Empty the notes a deleted user wrote.
     *
     * @param userId the user
     * @return how many
     */
    @Modifying
    @Query("update Settlement s set s.note = null where s.recordedBy = :userId and s.note is not null")
    int forgetNotes(@Param("userId") UUID userId);

    /**
     * Delete every settlement of some plans.
     *
     * @param planIds the plans
     * @return how many
     */
    @Modifying
    @Query("delete from Settlement s where s.planId in :planIds")
    int deleteByPlanIds(@Param("planIds") Collection<UUID> planIds);
}
