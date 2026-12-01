package com.triphuddle.api.expense.repository;

import com.triphuddle.api.expense.entity.ExpenseGroupMember;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link ExpenseGroupMember}.
 */
@Repository
public interface ExpenseGroupMemberRepository extends BaseJpaRepository<ExpenseGroupMember, UUID> {

    /**
     * Find the copy of a membership.
     *
     * @param membershipId the membership
     * @return the copy
     */
    Optional<ExpenseGroupMember> findByMembershipId(UUID membershipId);

    /**
     * Find a group's active members.
     *
     * @param groupId the group
     * @return their user IDs
     */
    @Query("select distinct m.userId from ExpenseGroupMember m where m.groupId = :groupId")
    List<UUID> findUserIdsByGroupId(@Param("groupId") UUID groupId);

    /**
     * Check if a user is an active member of a group.
     *
     * @param groupId the group
     * @param userId the user
     * @return true if they are
     */
    boolean existsByGroupIdAndUserId(UUID groupId, UUID userId);

    /**
     * Check if a user is an active member of a group with a role.
     *
     * @param groupId the group
     * @param userId the user
     * @param role ADMIN or MEMBER
     * @return true if they are
     */
    boolean existsByGroupIdAndUserIdAndRole(UUID groupId, UUID userId, String role);

    /**
     * Forget a membership that ended.
     *
     * @param membershipId the membership
     * @return how many rows
     */
    @Modifying
    @Query("delete from ExpenseGroupMember m where m.membershipId = :membershipId")
    int deleteByMembershipId(@Param("membershipId") UUID membershipId);
}
