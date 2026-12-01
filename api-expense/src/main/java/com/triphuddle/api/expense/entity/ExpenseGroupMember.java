package com.triphuddle.api.expense.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

/**
 * An active member of a group as api-group last announced it; a member who leaves is removed.
 */
@Entity
@Table(name = "expense_group_members", uniqueConstraints = @UniqueConstraint(name = "uk_expense_group_member",
        columnNames = "membership_id"))
@Getter
@Setter
@NoArgsConstructor
public class ExpenseGroupMember extends BaseJpaEntity {

    @Column(name = "membership_id", nullable = false)
    private UUID membershipId;

    @Column(name = "group_id", nullable = false)
    private UUID groupId;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    // ADMIN or MEMBER.
    @Column(name = "role", nullable = false, length = 16)
    private String role;
}
