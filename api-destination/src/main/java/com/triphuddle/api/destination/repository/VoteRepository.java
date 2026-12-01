package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.Vote;
import com.triphuddle.api.destination.entity.VoteTargetType;
import com.triphuddle.common.repository.BaseJpaRepository;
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
 * Data access for {@link Vote}.
 */
@Repository
public interface VoteRepository extends BaseJpaRepository<Vote, UUID> {

    /**
     * Find a user's live vote on a target.
     *
     * @param targetType what kind of target
     * @param targetId the target
     * @param userId the voter
     * @return the vote, or empty if they haven't voted
     */
    Optional<Vote> findByTargetTypeAndTargetIdAndUserIdAndDeletedAtIsNull(VoteTargetType targetType, UUID targetId,
                                                                         UUID userId);

    /**
     * Vote, or change a vote, in one statement, so two first votes at once end as one.
     *
     * @param planId the plan
     * @param targetType what kind of target, by name
     * @param targetId the target
     * @param userId the voter
     * @param direction 1 or -1
     * @param at when
     * @return 1
     */
    @Modifying
    @Query(value = """
            insert into destination_votes (id, created_at, updated_at, plan_id, target_type, target_id, user_id, value)
            values (gen_random_uuid(), :at, :at, :planId, :targetType, :targetId, :userId, :direction)
            on conflict (target_type, target_id, user_id) where deleted_at is null
            do update set value = excluded.value, updated_at = excluded.updated_at""", nativeQuery = true)
    int upsert(@Param("planId") UUID planId, @Param("targetType") String targetType, @Param("targetId") UUID targetId,
               @Param("userId") UUID userId, @Param("direction") short direction, @Param("at") Instant at);

    /**
     * Find the live votes on some targets, the newest first.
     *
     * @param targetType what kind of targets
     * @param targetIds the targets
     * @return the votes
     */
    @Query("""
            select v from Vote v where v.targetType = :targetType and v.targetId in :targetIds and v.deletedAt is null
            order by v.updatedAt desc, v.id desc""")
    List<Vote> findLive(@Param("targetType") VoteTargetType targetType,
                        @Param("targetIds") Collection<UUID> targetIds);

    /**
     * Find the live votes of a plan, the newest first.
     *
     * @param planId the plan
     * @return the votes
     */
    @Query("select v from Vote v where v.planId = :planId and v.deletedAt is null order by v.updatedAt desc, v.id desc")
    List<Vote> findLiveForPlan(@Param("planId") UUID planId);

    /**
     * Find which of some targets a user has a live vote on.
     *
     * @param targetType what kind of targets
     * @param targetIds the targets
     * @param userId the voter
     * @return the targets voted on
     */
    @Query("""
            select v.targetId from Vote v where v.targetType = :targetType and v.targetId in :targetIds
              and v.userId = :userId and v.deletedAt is null""")
    List<UUID> findVotedTargetIds(@Param("targetType") VoteTargetType targetType,
                                  @Param("targetIds") Collection<UUID> targetIds, @Param("userId") UUID userId);

    /**
     * Remove the live votes on targets that are gone; the rows stay.
     *
     * @param targetType what kind of targets
     * @param targetIds the targets
     * @param at when
     * @return how many were removed
     */
    @Modifying
    @Query("""
            update Vote v set v.deletedAt = :at, v.updatedAt = :at
            where v.targetType = :targetType and v.targetId in :targetIds and v.deletedAt is null""")
    int removeForTargets(@Param("targetType") VoteTargetType targetType,
                         @Param("targetIds") Collection<UUID> targetIds, @Param("at") Instant at);

    /**
     * Delete every vote of a deleted user, rows included.
     *
     * @param userId the user
     * @return how many were deleted
     */
    @Modifying
    @Query("delete from Vote v where v.userId = :userId")
    int deleteByUserId(@Param("userId") UUID userId);
}
