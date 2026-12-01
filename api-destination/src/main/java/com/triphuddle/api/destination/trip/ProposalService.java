package com.triphuddle.api.destination.trip;

import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.api.destination.dto.PlaceRef;
import com.triphuddle.api.destination.dto.ProposalResponse;
import com.triphuddle.api.destination.dto.VotesResponse;
import com.triphuddle.api.destination.entity.AssistantProposal;
import com.triphuddle.api.destination.entity.AssistantRequest;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryDay;
import com.triphuddle.api.destination.entity.ItineraryItem;
import com.triphuddle.api.destination.entity.ItineraryStatus;
import com.triphuddle.api.destination.entity.Place;
import com.triphuddle.api.destination.entity.ProposalPayload;
import com.triphuddle.api.destination.entity.ProposalStatus;
import com.triphuddle.api.destination.entity.ProposalType;
import com.triphuddle.api.destination.entity.TimeOfDay;
import com.triphuddle.api.destination.entity.TripPlan;
import com.triphuddle.api.destination.entity.VoteTargetType;
import com.triphuddle.api.destination.mapper.PlaceMapper;
import com.triphuddle.api.destination.repository.AssistantProposalRepository;
import com.triphuddle.api.destination.repository.ItineraryRepository;
import com.triphuddle.api.destination.repository.PlaceRepository;
import com.triphuddle.api.destination.repository.TripPlanRepository;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.dto.PageCursor;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.ConflictException;
import com.triphuddle.common.exception.ResourceNotFoundException;
import com.triphuddle.common.filter.CursorPaginationFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The changes Huddle AI proposes to a trip: checked against the trip when written, previewed, then applied or
 * rejected by any traveller. One whose day changed meanwhile is refused as stale; after 48 hours it expires.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class ProposalService {

    static final Duration OPEN_FOR = Duration.ofHours(48);
    static final int MAX_ITEMS = 12;
    private static final double EARTH_RADIUS_KM = 6371.0;

    private final AssistantProposalRepository proposalRepository;
    private final ItineraryRepository itineraryRepository;
    private final TripPlanRepository planRepository;
    private final PlaceRepository placeRepository;
    private final PlaceMapper placeMapper;
    private final ItineraryService itineraryService;
    private final VoteService voteService;
    private final TripNotifier notifier;
    private final Clock clock;

    /**
     * Keep what the AI proposed, if anything of it holds: it may only touch the itinerary and days it was shown, and
     * only link known, listed places. A proposal with nothing left is dropped.
     *
     * @param request the request answered
     * @param proposed what the AI proposed
     * @param plan the plan it was shown
     * @param itinerary the itinerary it was shown, or null
     * @return the proposal kept, if any
     */
    Optional<AssistantProposal> create(AssistantRequest request, AssistantAnswer.Proposal proposed, TripPlan plan,
                                       Itinerary itinerary) {
        ProposalType type = typeOf(proposed.type());
        if (type == null) {
            return Optional.empty();
        }
        AssistantProposal proposal = new AssistantProposal();
        ItineraryDay day = null;
        ProposalPayload payload;
        if (type == ProposalType.SUGGEST_PLACES) {
            List<UUID> placeIds = List.copyOf(itineraryService.listedPlaceIds(uuids(proposed.placeIds())));
            payload = new ProposalPayload(List.of(), List.of(), placeIds);
            if (placeIds.isEmpty()) {
                return Optional.empty();
            }
        } else {
            if (itinerary == null || !itinerary.getId().toString().equals(Objects.toString(proposed.itineraryId(),
                    "").strip())) {
                return Optional.empty();
            }
            day = itinerary.getDays().stream().filter(found -> found.getDayNumber() == proposed.dayNumber())
                    .findFirst().orElse(null);
            if (day == null) {
                return Optional.empty();
            }
            payload = type == ProposalType.REMOVE_ITEMS ? removals(day, proposed) : additions(proposed);
            if (payload.items().isEmpty() && payload.removeItemIds().isEmpty()) {
                return Optional.empty();
            }
        }
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        proposal.setPlanId(plan.getId());
        proposal.setItineraryId(itinerary == null ? null : itinerary.getId());
        proposal.setDayNumber(day == null ? null : day.getDayNumber());
        proposal.setConversationId(request.getConversationId());
        proposal.setRequestId(request.getRequestId());
        proposal.setRequestedBy(request.getRequestedBy());
        proposal.setType(type);
        proposal.setPayload(payload);
        proposal.setSummary(summaryOf(proposed.summary(), type));
        proposal.setBaseVersion(itinerary == null ? 0 : itinerary.getVersion());
        proposal.setBaseDayFingerprint(day == null ? null : fingerprint(day));
        if (type == ProposalType.REPLACE_DAY) {
            proposal.setWalkingKmBefore(walkingKm(day.getItems().stream().map(ItineraryItem::getPlaceId).toList()));
            proposal.setWalkingKmAfter(walkingKm(payload.items().stream().map(ProposalPayload.Item::placeId)
                    .toList()));
        }
        proposal.setStatus(ProposalStatus.PROPOSED);
        proposal.setExpiresAt(now.plus(OPEN_FOR));
        proposalRepository.saveAndFlush(proposal);
        notifier.activity(plan, proposal.getItineraryId(), request.getRequestedBy(), TripActivityType.PROPOSAL_CREATED,
                proposal.getId(), Map.of("proposalType", type.name(), "dayNumber",
                        Objects.toString(proposal.getDayNumber(), ""), "conversationId",
                        request.getConversationId().toString()));
        log.info("Proposal kept [id={}, type={}, planId={}]", proposal.getId(), type, plan.getId());
        return Optional.of(proposal);
    }

    /**
     * Preview a proposal.
     *
     * @param proposalId the proposal
     * @param viewerId the caller, for their own vote
     * @return the proposal
     */
    @Transactional(readOnly = true)
    public ProposalResponse get(UUID proposalId, UUID viewerId) {
        return toResponse(find(proposalId), viewerId);
    }

    /**
     * List a plan's proposals, newest first, for the chat's open votes or the itinerary.
     *
     * @param planId the plan
     * @param statuses the statuses wanted; every status when empty
     * @param filter the cursor and page size
     * @param viewerId the caller, for their own votes
     * @return a page of proposals
     */
    @Transactional(readOnly = true)
    public CursorPaginated<ProposalResponse> getForPlan(UUID planId, Collection<ProposalStatus> statuses,
                                                       CursorPaginationFilter filter, UUID viewerId) {
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 2);
        boolean isFirst = cursor == null;
        List<AssistantProposal> found = proposalRepository.findPage(planId,
                statuses == null || statuses.isEmpty() ? EnumSet.allOf(ProposalStatus.class) : statuses, isFirst,
                isFirst ? PageCursor.FIRST_INSTANT : cursor.instantAt(0),
                isFirst ? PageCursor.FIRST_ID : cursor.uuidAt(1), filter.toLimit());
        return CursorPaginated.of(found, filter.getLimit(), proposal -> PageCursor.of(proposal.getCreatedAt(),
                proposal.getId()), page -> {
                    Map<UUID, VotesResponse> votes = voteService.forTargets(VoteTargetType.PROPOSAL,
                            page.stream().map(AssistantProposal::getId).toList(), viewerId);
                    return page.stream().map(proposal -> toResponse(proposal,
                            votes.getOrDefault(proposal.getId(), VotesResponse.NONE))).toList();
                });
    }

    /**
     * Apply a proposal to the itinerary, unless its day changed since it was proposed.
     *
     * @param proposalId the proposal
     * @param userId the traveller applying it
     * @return the proposal, APPLIED
     * @throws ConflictException if its day changed (it becomes STALE) or it expired (EXPIRED)
     */
    @Transactional(noRollbackFor = ConflictException.class)
    public ProposalResponse apply(UUID proposalId, UUID userId) {
        AssistantProposal proposal = lockOpen(proposalId);
        if (proposal.getType() == ProposalType.SUGGEST_PLACES) {
            throw new IllegalStateException("Suggested places are added to the plan one by one; nothing to apply");
        }
        Itinerary itinerary = itineraryRepository.findByIdAndDeletedAtIsNull(proposal.getItineraryId())
                .filter(found -> found.getStatus() == ItineraryStatus.READY).orElse(null);
        ItineraryDay day = itinerary == null ? null : itinerary.getDays().stream()
                .filter(found -> found.getDayNumber() == proposal.getDayNumber()).findFirst().orElse(null);
        if (day == null || !fingerprint(day).equals(proposal.getBaseDayFingerprint())) {
            proposal.setStatus(ProposalStatus.STALE);
            proposalRepository.saveAndFlush(proposal);
            // The refusal doesn't roll back, so the status and this event are kept.
            announce(proposal, userId, TripActivityType.PROPOSAL_STALE);
            throw new ConflictException(TripErrorCodes.PROPOSAL_STALE,
                    "The day changed since Huddle AI proposed this; ask it again");
        }
        itineraryService.applyProposal(itinerary.getId(), day.getDayNumber(), proposal.getType(),
                proposal.getPayload(), userId, proposal.getId());
        decide(proposal, ProposalStatus.APPLIED, userId);
        return toResponse(proposal, userId);
    }

    /**
     * Reject a proposal.
     *
     * @param proposalId the proposal
     * @param userId the traveller rejecting it
     * @return the proposal, REJECTED
     */
    @Transactional(noRollbackFor = ConflictException.class)
    public ProposalResponse reject(UUID proposalId, UUID userId) {
        AssistantProposal proposal = lockOpen(proposalId);
        decide(proposal, ProposalStatus.REJECTED, userId);
        announce(proposal, userId, TripActivityType.PROPOSAL_REJECTED);
        return toResponse(proposal, userId);
    }

    /**
     * Expire the open proposals past their time, telling their travellers.
     *
     * @return how many expired
     */
    public int expireDue() {
        List<AssistantProposal> expired = proposalRepository.lockExpired(clock.instant(), PageRequest.of(0, 100));
        expired.forEach(proposal -> {
            proposal.setStatus(ProposalStatus.EXPIRED);
            announce(proposal, null, TripActivityType.PROPOSAL_EXPIRED);
        });
        return expired.size();
    }

    /**
     * Find the plan a proposal belongs to.
     *
     * @param proposalId the proposal
     * @return its plan's ID, or empty if there is no such proposal
     */
    @Transactional(readOnly = true)
    public Optional<UUID> planIdOf(UUID proposalId) {
        return proposalId == null ? Optional.empty()
                : proposalRepository.findByIdAndDeletedAtIsNull(proposalId).map(AssistantProposal::getPlanId);
    }

    private AssistantProposal lockOpen(UUID proposalId) {
        AssistantProposal proposal = proposalRepository.lockById(proposalId)
                .orElseThrow(() -> notFound(proposalId));
        if (proposal.getStatus() != ProposalStatus.PROPOSED) {
            throw new BusinessRuleException(TripErrorCodes.PROPOSAL_CLOSED,
                    "The proposal is already %s".formatted(proposal.getStatus()));
        }
        if (proposal.getExpiresAt().isBefore(clock.instant())) {
            proposal.setStatus(ProposalStatus.EXPIRED);
            proposalRepository.saveAndFlush(proposal);
            announce(proposal, null, TripActivityType.PROPOSAL_EXPIRED);
            throw new ConflictException(TripErrorCodes.PROPOSAL_EXPIRED, "The proposal expired; ask Huddle AI again");
        }
        return proposal;
    }

    // Tells the plan's travellers, and through api-chat the message that carried it, what became of the proposal.
    private void announce(AssistantProposal proposal, UUID actorUserId, TripActivityType type) {
        planRepository.findByIdAndDeletedAtIsNull(proposal.getPlanId()).ifPresent(plan -> notifier.activity(plan,
                proposal.getItineraryId(), actorUserId, type, proposal.getId(),
                Map.of("proposalType", proposal.getType().name())));
    }

    private void decide(AssistantProposal proposal, ProposalStatus status, UUID userId) {
        proposal.setStatus(status);
        proposal.setDecidedBy(userId);
        proposal.setDecidedAt(clock.instant().truncatedTo(ChronoUnit.MICROS));
        proposalRepository.saveAndFlush(proposal);
        log.info("Proposal decided [id={}, status={}, userId={}]", proposal.getId(), status, userId);
    }

    private AssistantProposal find(UUID proposalId) {
        return proposalRepository.findByIdAndDeletedAtIsNull(proposalId).orElseThrow(() -> notFound(proposalId));
    }

    private ProposalPayload additions(AssistantAnswer.Proposal proposed) {
        List<ItineraryAnswer.Item> answered = proposed.items() == null ? List.of() : proposed.items();
        Set<UUID> listed = itineraryService.listedPlaceIds(answered.stream().map(item -> uuidOf(item.placeId()))
                .toList());
        List<ProposalPayload.Item> items = answered.stream()
                .filter(item -> item.title() != null && !item.title().isBlank()).limit(MAX_ITEMS)
                .map(item -> {
                    UUID placeId = uuidOf(item.placeId());
                    return new ProposalPayload.Item(timeOfDay(item.timeOfDay()), truncate(item.title().strip(), 200),
                            blankToNull(item.description()), placeId != null && listed.contains(placeId) ? placeId
                            : null, item.durationMinutes() > 0 ? item.durationMinutes() : null,
                            blankToNull(item.tips()));
                }).toList();
        return new ProposalPayload(items, List.of(), List.of());
    }

    private static ProposalPayload removals(ItineraryDay day, AssistantAnswer.Proposal proposed) {
        Set<UUID> onDay = day.getItems().stream().map(ItineraryItem::getId).collect(Collectors.toSet());
        List<UUID> remove = uuids(proposed.removeItemIds()).stream().filter(onDay::contains).distinct().toList();
        return new ProposalPayload(List.of(), remove, List.of());
    }

    private ProposalResponse toResponse(AssistantProposal proposal, UUID viewerId) {
        return toResponse(proposal, voteService.forTargets(VoteTargetType.PROPOSAL, List.of(proposal.getId()),
                viewerId).getOrDefault(proposal.getId(), VotesResponse.NONE));
    }

    private ProposalResponse toResponse(AssistantProposal proposal, VotesResponse votes) {
        ProposalPayload payload = proposal.getPayload();
        Set<UUID> placeIds = new HashSet<>(payload.placeIds());
        payload.items().stream().map(ProposalPayload.Item::placeId).filter(Objects::nonNull).forEach(placeIds::add);
        Map<UUID, PlaceRef> places = placeIds.isEmpty() ? Map.of() : placeRepository.findAllById(placeIds).stream()
                .collect(Collectors.toMap(Place::getId, placeMapper::toRef));
        List<ProposalResponse.Item> items = new ArrayList<>();
        for (int position = 0; position < payload.items().size(); position++) {
            ProposalPayload.Item item = payload.items().get(position);
            items.add(new ProposalResponse.Item(position, item.timeOfDay(), item.title(), item.description(),
                    item.placeId() == null ? null : places.get(item.placeId()), item.durationMinutes(), item.tips()));
        }
        return new ProposalResponse(proposal.getId(), proposal.getPlanId(), proposal.getItineraryId(),
                proposal.getDayNumber(), proposal.getType(), proposal.getSummary(), proposal.getStatus(), items,
                payload.removeItemIds(), payload.placeIds().stream().map(places::get).filter(Objects::nonNull)
                .toList(), proposal.getWalkingKmBefore(), proposal.getWalkingKmAfter(), votes,
                proposal.getExpiresAt(), proposal.getCreatedAt(), proposal.getDecidedBy(), proposal.getDecidedAt());
    }

    // The straight-line kilometres between consecutive places of a day; null with fewer than two placed stops.
    private Double walkingKm(List<UUID> placeIds) {
        List<UUID> placed = placeIds.stream().filter(Objects::nonNull).toList();
        if (placed.size() < 2) {
            return null;
        }
        Map<UUID, Place> places = placeRepository.findAllById(placed).stream()
                .collect(Collectors.toMap(Place::getId, Function.identity()));
        double km = 0;
        Place previous = null;
        for (UUID id : placed) {
            Place place = places.get(id);
            if (place == null || place.getLatitude() == null || place.getLongitude() == null) {
                continue;
            }
            if (previous != null) {
                km += haversineKm(previous.getLatitude(), previous.getLongitude(), place.getLatitude(),
                        place.getLongitude());
            }
            previous = place;
        }
        return Math.round(km * 10) / 10.0;
    }

    static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2) + Math.cos(Math.toRadians(lat1))
                * Math.cos(Math.toRadians(lat2)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * EARTH_RADIUS_KM * Math.asin(Math.sqrt(a));
    }

    // The day's items and their order: any edit, rewrite or applied proposal changes it.
    static String fingerprint(ItineraryDay day) {
        String items = day.getItems().stream()
                .map(item -> item.getId() + ":" + item.getPosition()).collect(Collectors.joining(";"));
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(items.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // Every JVM must provide SHA-256.
            throw new IllegalStateException(e);
        }
    }

    private static String summaryOf(String summary, ProposalType type) {
        if (summary != null && !summary.isBlank()) {
            return truncate(summary.strip(), 500);
        }
        return switch (type) {
            case REPLACE_DAY -> "A new plan for the day";
            case ADD_ITEMS -> "More to do that day";
            case REMOVE_ITEMS -> "Less to do that day";
            case SUGGEST_PLACES -> "Places to consider";
        };
    }

    private static ProposalType typeOf(String value) {
        try {
            return value == null ? null : ProposalType.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static TimeOfDay timeOfDay(String value) {
        try {
            return value == null ? TimeOfDay.MORNING : TimeOfDay.valueOf(value.strip().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return TimeOfDay.MORNING;
        }
    }

    private static List<UUID> uuids(Collection<String> values) {
        return values == null ? List.of() : values.stream().map(ProposalService::uuidOf).filter(Objects::nonNull)
                .toList();
    }

    private static UUID uuidOf(String value) {
        try {
            return value == null || value.isBlank() ? null : UUID.fromString(value.strip());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private static String truncate(String value, int length) {
        return value.length() <= length ? value : value.substring(0, length);
    }

    private static ResourceNotFoundException notFound(UUID proposalId) {
        return new ResourceNotFoundException("Proposal with id=%s not found".formatted(proposalId));
    }
}
