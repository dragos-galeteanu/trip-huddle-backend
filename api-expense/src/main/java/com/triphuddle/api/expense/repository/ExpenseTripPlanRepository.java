package com.triphuddle.api.expense.repository;

import com.triphuddle.api.expense.entity.ExpenseTripPlan;
import com.triphuddle.common.repository.BaseJpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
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
 * Data access for {@link ExpenseTripPlan}.
 */
@Repository
public interface ExpenseTripPlanRepository extends BaseJpaRepository<ExpenseTripPlan, UUID> {

    /**
     * Find the copy of a plan, deleted or not.
     *
     * @param planId the plan
     * @return the copy, or empty if this service never heard of it
     */
    Optional<ExpenseTripPlan> findByPlanId(UUID planId);

    /**
     * Lock the copy of a plan, so settlements against its balances happen one at a time.
     *
     * @param planId the plan
     * @return the copy
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from ExpenseTripPlan p where p.planId = :planId")
    Optional<ExpenseTripPlan> lockByPlanId(@Param("planId") UUID planId);

    /**
     * Find the copies of some plans.
     *
     * @param planIds the plans
     * @return the copies
     */
    List<ExpenseTripPlan> findByPlanIdIn(Collection<UUID> planIds);

    /**
     * Mark a closed group's plans, whose expenses become read-only.
     *
     * @param groupId the group
     * @param at when it closed
     * @return how many plans
     */
    @Modifying
    @Query("""
            update ExpenseTripPlan p set p.groupClosedAt = :at, p.updatedAt = :at
            where p.groupId = :groupId and p.groupClosedAt is null""")
    int closeGroup(@Param("groupId") UUID groupId, @Param("at") Instant at);

    /**
     * Find the plans whose group closed before a moment.
     *
     * @param before the cutoff
     * @return the plans
     */
    List<ExpenseTripPlan> findByGroupClosedAtBefore(Instant before);
}
