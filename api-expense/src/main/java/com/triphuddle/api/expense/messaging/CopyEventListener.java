package com.triphuddle.api.expense.messaging;

import com.triphuddle.amqp.destination.TripPlanChangedContract;
import com.triphuddle.amqp.destination.TripPlanChangedEvent;
import com.triphuddle.amqp.destination.TripPlanDeletedContract;
import com.triphuddle.amqp.destination.TripPlanDeletedEvent;
import com.triphuddle.amqp.group.GroupDeletedContract;
import com.triphuddle.amqp.group.GroupDeletedEvent;
import com.triphuddle.amqp.group.GroupDisabledContract;
import com.triphuddle.amqp.group.GroupDisabledEvent;
import com.triphuddle.amqp.group.GroupMembershipCreatedContract;
import com.triphuddle.amqp.group.GroupMembershipCreatedEvent;
import com.triphuddle.amqp.group.GroupMembershipDeletedContract;
import com.triphuddle.amqp.group.GroupMembershipDeletedEvent;
import com.triphuddle.amqp.group.GroupMembershipDisabledContract;
import com.triphuddle.amqp.group.GroupMembershipDisabledEvent;
import com.triphuddle.amqp.group.GroupMembershipUpdatedContract;
import com.triphuddle.amqp.group.GroupMembershipUpdatedEvent;
import com.triphuddle.amqp.platform.CurrencyCreatedContract;
import com.triphuddle.amqp.platform.CurrencyCreatedEvent;
import com.triphuddle.amqp.platform.CurrencyDeletedContract;
import com.triphuddle.amqp.platform.CurrencyDeletedEvent;
import com.triphuddle.amqp.platform.CurrencyDisabledContract;
import com.triphuddle.amqp.platform.CurrencyDisabledEvent;
import com.triphuddle.amqp.user.UserDeletedContract;
import com.triphuddle.amqp.user.UserDeletedEvent;
import com.triphuddle.api.expense.service.CopyService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/**
 * Follows other services' events on api-expense's queues: trip plans, group memberships, closed groups, currencies
 * and deleted users.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CopyEventListener {

    private static final String FACTORY = "simpleRabbitListenerContainerFactory";

    private final CopyService copyService;

    /**
     * Record a plan created or changed.
     *
     * @param event the plan
     */
    @RabbitListener(queues = TripPlanChangedContract.TRIP_PLAN_CHANGED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onPlanChanged(TripPlanChangedEvent event) {
        log.info("Received trip plan changed [planId={}]", event.planId());
        copyService.onPlanChanged(event);
    }

    /**
     * Record a plan deleted.
     *
     * @param event the plan
     */
    @RabbitListener(queues = TripPlanDeletedContract.TRIP_PLAN_DELETED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onPlanDeleted(TripPlanDeletedEvent event) {
        log.info("Received trip plan deleted [planId={}]", event.planId());
        copyService.onPlanDeleted(event);
    }

    /**
     * Record a new membership.
     *
     * @param event the membership
     */
    @RabbitListener(queues = GroupMembershipCreatedContract.GROUP_MEMBERSHIP_CREATED_EXPENSE_QUEUE_NAME,
            containerFactory = FACTORY)
    public void onMembershipCreated(GroupMembershipCreatedEvent event) {
        copyService.onMembershipChanged(event.groupMembershipId(), event.groupId(), event.userId(), event.role());
    }

    /**
     * Follow a change of role.
     *
     * @param event the membership
     */
    @RabbitListener(queues = GroupMembershipUpdatedContract.GROUP_MEMBERSHIP_UPDATED_EXPENSE_QUEUE_NAME,
            containerFactory = FACTORY)
    public void onMembershipUpdated(GroupMembershipUpdatedEvent event) {
        copyService.onMembershipChanged(event.groupMembershipId(), event.groupId(), event.userId(), event.role());
    }

    /**
     * Forget a disabled membership.
     *
     * @param event the membership
     */
    @RabbitListener(queues = GroupMembershipDisabledContract.GROUP_MEMBERSHIP_DISABLED_EXPENSE_QUEUE_NAME,
            containerFactory = FACTORY)
    public void onMembershipDisabled(GroupMembershipDisabledEvent event) {
        copyService.onMembershipRemoved(event.groupMembershipId());
    }

    /**
     * Forget a deleted membership.
     *
     * @param event the membership
     */
    @RabbitListener(queues = GroupMembershipDeletedContract.GROUP_MEMBERSHIP_DELETED_EXPENSE_QUEUE_NAME,
            containerFactory = FACTORY)
    public void onMembershipDeleted(GroupMembershipDeletedEvent event) {
        copyService.onMembershipRemoved(event.groupMembershipId());
    }

    /**
     * Close a disabled group's plans.
     *
     * @param event the group
     */
    @RabbitListener(queues = GroupDisabledContract.GROUP_DISABLED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onGroupDisabled(GroupDisabledEvent event) {
        copyService.onGroupClosed(event.groupId());
    }

    /**
     * Close a deleted group's plans.
     *
     * @param event the group
     */
    @RabbitListener(queues = GroupDeletedContract.GROUP_DELETED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onGroupDeleted(GroupDeletedEvent event) {
        copyService.onGroupClosed(event.groupId());
    }

    /**
     * Record a currency created.
     *
     * @param event the currency
     */
    @RabbitListener(queues = CurrencyCreatedContract.CURRENCY_CREATED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onCurrencyCreated(CurrencyCreatedEvent event) {
        copyService.onCurrencyCreated(event.currencyId(), event.code());
    }

    /**
     * Stop new expenses in a disabled currency.
     *
     * @param event the currency
     */
    @RabbitListener(queues = CurrencyDisabledContract.CURRENCY_DISABLED_EXPENSE_QUEUE_NAME,
            containerFactory = FACTORY)
    public void onCurrencyDisabled(CurrencyDisabledEvent event) {
        copyService.onCurrencyRemoved(event.currencyId(), event.code(), false);
    }

    /**
     * Stop new expenses in a deleted currency.
     *
     * @param event the currency
     */
    @RabbitListener(queues = CurrencyDeletedContract.CURRENCY_DELETED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onCurrencyDeleted(CurrencyDeletedEvent event) {
        copyService.onCurrencyRemoved(event.currencyId(), event.code(), true);
    }

    /**
     * Forget what a deleted user wrote.
     *
     * @param event the user
     */
    @RabbitListener(queues = UserDeletedContract.USER_DELETED_EXPENSE_QUEUE_NAME, containerFactory = FACTORY)
    public void onUserDeleted(UserDeletedEvent event) {
        log.info("Received user deleted [userId={}]", event.userId());
        copyService.onUserDeleted(event.userId());
    }
}
