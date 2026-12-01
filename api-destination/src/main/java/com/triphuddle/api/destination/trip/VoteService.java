package com.triphuddle.api.destination.trip;

import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.dto.PendingVotesResponse;
import com.triphuddle.api.destination.dto.VoteSummaryResponse;
import com.triphuddle.api.destination.dto.VotesResponse;
import com.triphuddle.api.destination.entity.AssistantProposal;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryItem;
import com.triphuddle.api.destination.entity.ItineraryStatus;
import com.triphuddle.api.destination.entity.Place;
import com.triphuddle.api.destination.entity.ProposalStatus;
import com.triphuddle.api.destination.entity.TripPlan;
import com.triphuddle.api.destination.entity.Vote;
import com.triphuddle.api.destination.entity.VoteTargetType;
import com.triphuddle.api.destination.repository.AssistantProposalRepository;
import com.triphuddle.api.destination.repository.ItineraryRepository;
import com.triphuddle.api.destination.repository.PlaceRepository;
import com.triphuddle.api.destination.repository.TripPlanRepository;
import com.triphuddle.api.destination.repository.VoteRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Travellers' up and down votes on their trip's items and destinations. Votes are advisory: they change nothing in
 * the trip. A vote on an item follows its place when the item is replaced.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class VoteService {

    static final int MAX_VOTER_IDS = 10;
    private static final int MAX_PENDING_PLANS = 20;

    private final VoteRepository voteRepository;
    private final AssistantProposalRepository proposalRepository;
    private final ItineraryRepository itineraryRepository;
    private final TripPlanRepository planRepository;
    private final PlaceRepository placeRepository;
    private final TripPlanService planService;
    private final TripNotifier notifier;
    private final Clock clock;

    /**
     * Vote on something in a plan, or change the vote; the same vote again changes nothing.
     *
     * @param planId the plan
     * @param targetType what kind of thing
     * @param targetId its ID: an item's, or a place's for PLAN_PLACE
     * @param value 1 or -1
     * @param userId the voter
     * @return the votes on it now
     */
    public VoteSummaryResponse vote(UUID planId, VoteTargetType targetType, UUID targetId, int value, UUID userId) {
        if (value != 1 && value != -1) {
            throw new IllegalStateException("A vote is 1 or -1");
        }
        TripPlan plan = planService.find(planId);
        UUID itineraryId = requireTarget(plan, targetType, targetId);
        Optional<Vote> existing = voteRepository.findByTargetTypeAndTargetIdAndUserIdAndDeletedAtIsNull(targetType,
                targetId, userId);
        if (existing.isPresent() && existing.get().getDirection() == value) {
            return summaryOf(targetType, targetId, userId);
        }
        if (existing.isPresent()) {
            existing.get().setDirection((short) value);
            voteRepository.saveAndFlush(existing.get());
        } else {
            // In one statement: a first vote racing another from the same user ends as one vote.
            voteRepository.upsert(planId, targetType.name(), targetId, userId, (short) value, now());
        }
        published(plan, itineraryId, userId, targetType, targetId);
        return summaryOf(targetType, targetId, userId);
    }

    /**
     * Take back a vote; taking back one that isn't there changes nothing.
     *
     * @param planId the plan
     * @param targetType what kind of thing
     * @param targetId its ID
     * @param userId the voter
     */
    public void unvote(UUID planId, VoteTargetType targetType, UUID targetId, UUID userId) {
        TripPlan plan = planService.find(planId);
        voteRepository.findByTargetTypeAndTargetIdAndUserIdAndDeletedAtIsNull(targetType, targetId, userId)
                .filter(vote -> vote.getPlanId().equals(planId))
                .ifPresent(vote -> {
                    Instant now = now();
                    vote.setDeletedAt(now);
                    voteRepository.saveAndFlush(vote);
                    UUID itineraryId = targetType == VoteTargetType.ITINERARY_ITEM ? itineraryRepository
                            .findItemOfPlan(targetId, planId).map(item -> item.getDay().getItinerary().getId())
                            .orElse(null) : null;
                    published(plan, itineraryId, userId, targetType, targetId);
                });
    }

    /**
     * Get the votes on everything voted on in a plan.
     *
     * @param planId the plan
     * @param viewerId the caller, for their own vote
     * @return the votes by target, the most recently voted first
     */
    @Transactional(readOnly = true)
    public List<VoteSummaryResponse> summary(UUID planId, UUID viewerId) {
        planService.find(planId);
        Map<String, List<Vote>> byTarget = new LinkedHashMap<>();
        for (Vote vote : voteRepository.findLiveForPlan(planId)) {
            byTarget.computeIfAbsent(vote.getTargetType() + ":" + vote.getTargetId(), key -> new ArrayList<>())
                    .add(vote);
        }
        return byTarget.values().stream().map(votes -> new VoteSummaryResponse(votes.get(0).getTargetType(),
                votes.get(0).getTargetId(), votesOf(votes, viewerId))).toList();
    }

    /**
     * Get the votes on items, for embedding in an itinerary.
     *
     * @param itemIds the items
     * @param viewerId the caller, for their own vote, or null
     * @return the votes by item; items without votes are left out
     */
    @Transactional(readOnly = true)
    public Map<UUID, VotesResponse> forItems(Collection<UUID> itemIds, UUID viewerId) {
        return forTargets(VoteTargetType.ITINERARY_ITEM, itemIds, viewerId);
    }

    /**
     * Get the votes on targets of one kind, for embedding.
     *
     * @param targetType what kind of targets
     * @param targetIds the targets
     * @param viewerId the caller, for their own vote, or null
     * @return the votes by target; targets without votes are left out
     */
    @Transactional(readOnly = true)
    public Map<UUID, VotesResponse> forTargets(VoteTargetType targetType, Collection<UUID> targetIds, UUID viewerId) {
        if (targetIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, List<Vote>> byTarget = new LinkedHashMap<>();
        for (Vote vote : voteRepository.findLive(targetType, targetIds)) {
            byTarget.computeIfAbsent(vote.getTargetId(), key -> new ArrayList<>()).add(vote);
        }
        Map<UUID, VotesResponse> votes = new LinkedHashMap<>();
        byTarget.forEach((targetId, targetVotes) -> votes.put(targetId, votesOf(targetVotes, viewerId)));
        return votes;
    }

    /**
     * Find what a traveller hasn't voted on yet: the items of each upcoming plan's latest ready itinerary.
     *
     * @param userId the traveller
     * @param groupId the group whose plans to look at, or null for the traveller's own
     * @return one entry per plan with something left to vote on, the soonest trip first
     */
    @Transactional(readOnly = true)
    public List<PendingVotesResponse> pending(UUID userId, UUID groupId) {
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        List<TripPlan> plans = planRepository.findForOwner(groupId == null ? LicenseTarget.USER : LicenseTarget.GROUP,
                groupId == null ? userId : groupId, PageRequest.of(0, MAX_PENDING_PLANS)).getContent();
        List<PendingVotesResponse> pending = new ArrayList<>();
        for (TripPlan plan : plans) {
            if (plan.getEndDate().isBefore(today)) {
                continue;
            }
            itineraryRepository.findForPlan(plan.getId()).stream()
                    .filter(itinerary -> itinerary.getStatus() == ItineraryStatus.READY).findFirst()
                    .ifPresent(itinerary -> {
                        List<UUID> itemIds = itemIdsOf(itinerary);
                        Set<UUID> voted = itemIds.isEmpty() ? Set.of() : new HashSet<>(voteRepository
                                .findVotedTargetIds(VoteTargetType.ITINERARY_ITEM, itemIds, userId));
                        List<UUID> open = itemIds.stream().filter(id -> !voted.contains(id)).toList();
                        if (!open.isEmpty()) {
                            pending.add(new PendingVotesResponse(plan.getId(), plan.getTitle(), itinerary.getId(),
                                    open));
                        }
                    });
        }
        return pending;
    }

    /**
     * Move the votes of replaced items to the items that took their place, and remove the rest.
     *
     * @param planId the plan
     * @param removedItemIds the items that are gone
     * @param successors the new item for each gone item whose place stayed on the day
     */
    public void onItemsReplaced(UUID planId, Collection<UUID> removedItemIds, Map<UUID, UUID> successors) {
        if (removedItemIds.isEmpty()) {
            return;
        }
        List<Vote> moving = voteRepository.findLive(VoteTargetType.ITINERARY_ITEM, removedItemIds).stream()
                .filter(vote -> successors.containsKey(vote.getTargetId())).toList();
        Instant now = now();
        voteRepository.removeForTargets(VoteTargetType.ITINERARY_ITEM, removedItemIds, now);
        for (Vote vote : moving) {
            voteRepository.upsert(planId, VoteTargetType.ITINERARY_ITEM.name(), successors.get(vote.getTargetId()),
                    vote.getUserId(), vote.getDirection(), now);
        }
        log.info("Votes moved with their places [planId={}, removedItems={}, votesMoved={}]", planId,
                removedItemIds.size(), moving.size());
    }

    /**
     * Delete every vote of a deleted user.
     *
     * @param userId the user
     * @return how many were deleted
     */
    public int deleteForUser(UUID userId) {
        return voteRepository.deleteByUserId(userId);
    }

    private UUID requireTarget(TripPlan plan, VoteTargetType targetType, UUID targetId) {
        return switch (targetType) {
            case ITINERARY_ITEM -> itineraryRepository.findItemOfPlan(targetId, plan.getId())
                    .map(ItineraryItem::getDay).map(day -> day.getItinerary().getId())
                    .orElseThrow(() -> new IllegalStateException("The item is not in this trip"));
            case PLAN_PLACE -> {
                if (!plan.getPlaceIds().contains(targetId)) {
                    throw new IllegalStateException("The place is not one of this trip's destinations");
                }
                yield null;
            }
            case PROPOSAL -> proposalRepository.findByIdAndDeletedAtIsNull(targetId)
                    .filter(proposal -> proposal.getPlanId().equals(plan.getId()))
                    .filter(proposal -> proposal.getStatus() == ProposalStatus.PROPOSED)
                    .map(AssistantProposal::getItineraryId)
                    .orElseThrow(() -> new IllegalStateException("The proposal is not open in this trip"));
        };
    }

    private void published(TripPlan plan, UUID itineraryId, UUID userId, VoteTargetType targetType, UUID targetId) {
        VotesResponse votes = summaryOf(targetType, targetId, userId).votes();
        notifier.activity(plan, itineraryId, userId, TripActivityType.VOTE_CHANGED, targetId,
                TripNotifier.titled(plan, titleOf(plan, targetType, targetId), Map.of(
                        "targetType", targetType.name(), "up", String.valueOf(votes.up()),
                        "down", String.valueOf(votes.down()))));
    }

    // What the feed shows for the thing voted on: an item's title, a destination's name, a proposal's summary.
    private String titleOf(TripPlan plan, VoteTargetType targetType, UUID targetId) {
        return switch (targetType) {
            case ITINERARY_ITEM -> itineraryRepository.findItemOfPlan(targetId, plan.getId())
                    .map(ItineraryItem::getTitle).orElse(null);
            case PLAN_PLACE -> placeRepository.findById(targetId).map(Place::getName).orElse(null);
            case PROPOSAL -> proposalRepository.findById(targetId).map(AssistantProposal::getSummary).orElse(null);
        };
    }

    private VoteSummaryResponse summaryOf(VoteTargetType targetType, UUID targetId, UUID viewerId) {
        return new VoteSummaryResponse(targetType, targetId,
                votesOf(voteRepository.findLive(targetType, List.of(targetId)), viewerId));
    }

    // The votes come newest first, so the voters shown are the most recent.
    private static VotesResponse votesOf(List<Vote> votes, UUID viewerId) {
        int up = (int) votes.stream().filter(vote -> vote.getDirection() > 0).count();
        int mine = votes.stream().filter(vote -> vote.getUserId().equals(viewerId)).findFirst()
                .map(vote -> (int) vote.getDirection()).orElse(0);
        List<UUID> voterIds = votes.stream().map(Vote::getUserId).limit(MAX_VOTER_IDS).toList();
        return new VotesResponse(up, votes.size() - up, mine, voterIds);
    }

    private static List<UUID> itemIdsOf(Itinerary itinerary) {
        return itinerary.getDays().stream().flatMap(day -> day.getItems().stream()).map(ItineraryItem::getId).toList();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
