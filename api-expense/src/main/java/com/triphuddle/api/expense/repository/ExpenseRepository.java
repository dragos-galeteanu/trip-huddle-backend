package com.triphuddle.api.expense.repository;

import com.triphuddle.api.expense.entity.Expense;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link Expense}.
 */
@Repository
public interface ExpenseRepository extends BaseJpaRepository<Expense, UUID> {

    /**
     * Find the expense a create request already made.
     *
     * @param clientRequestId the client's ID of the request
     * @return the expense
     */
    Optional<Expense> findByClientRequestId(UUID clientRequestId);

    /**
     * Find a page of a plan's expenses, the newest first, after a cursor.
     *
     * @param planId the plan
     * @param isFirst whether this is the first page, which ignores the cursor
     * @param at the creation time of the previous page's last expense
     * @param id its ID
     * @param limit how many to take
     * @return the expenses
     */
    @Query("""
            select e from Expense e where e.planId = :planId and e.deletedAt is null
              and (:isFirst = true or e.createdAt < :at or (e.createdAt = :at and e.id < :id))
            order by e.createdAt desc, e.id desc""")
    List<Expense> findPage(@Param("planId") UUID planId, @Param("isFirst") boolean isFirst, @Param("at") Instant at,
                           @Param("id") UUID id, Pageable limit);

    /**
     * Find every live expense of a plan, with its shares.
     *
     * @param planId the plan
     * @return the expenses
     */
    @Query("select distinct e from Expense e left join fetch e.shares where e.planId = :planId and e.deletedAt is null")
    List<Expense> findLiveWithShares(@Param("planId") UUID planId);

    /**
     * Find the plans with a live expense a user paid or has a share of.
     *
     * @param userId the user
     * @return the plans
     */
    @Query("""
            select distinct e.planId from Expense e left join e.shares s
            where e.deletedAt is null and (e.paidBy = :userId or s.userId = :userId)""")
    List<UUID> findPlanIdsInvolving(@Param("userId") UUID userId);

    /**
     * Check if a user paid, or has a share of, a live expense of a plan.
     *
     * @param planId the plan
     * @param userId the user
     * @return true if they did
     */
    @Query("""
            select count(e) > 0 from Expense e left join e.shares s
            where e.planId = :planId and e.deletedAt is null and (e.paidBy = :userId or s.userId = :userId)""")
    boolean isInvolved(@Param("planId") UUID planId, @Param("userId") UUID userId);

    /**
     * Empty the notes a deleted user wrote.
     *
     * @param userId the user
     * @return how many
     */
    @Modifying
    @Query("update Expense e set e.note = null where e.createdBy = :userId and e.note is not null")
    int forgetNotes(@Param("userId") UUID userId);

    /**
     * Find every expense of some plans, deleted ones included.
     *
     * @param planIds the plans
     * @return the expenses
     */
    List<Expense> findByPlanIdIn(Collection<UUID> planIds);
}
