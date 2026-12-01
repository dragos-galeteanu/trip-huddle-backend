package com.triphuddle.api.destination.trip;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.triphuddle.amqp.RabbitMQMessageProducer;
import com.triphuddle.amqp.ai.AiJobStatus;
import com.triphuddle.amqp.ai.AiTextCompletedContract;
import com.triphuddle.amqp.ai.AiTextCompletedEvent;
import com.triphuddle.amqp.ai.AiTextRequestedContract;
import com.triphuddle.amqp.ai.AiTextRequestedEvent;
import com.triphuddle.amqp.chat.AssistantRequestedEvent;
import com.triphuddle.amqp.destination.AssistantRepliedContract;
import com.triphuddle.amqp.destination.AssistantRepliedEvent;
import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.config.ContentProperties;
import com.triphuddle.api.destination.entity.AssistantProposal;
import com.triphuddle.api.destination.entity.AssistantRequest;
import com.triphuddle.api.destination.entity.AssistantRequestStatus;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryItem;
import com.triphuddle.api.destination.entity.ItineraryStatus;
import com.triphuddle.api.destination.entity.Place;
import com.triphuddle.api.destination.entity.TripPlan;
import com.triphuddle.api.destination.repository.AiUsageRepository;
import com.triphuddle.api.destination.repository.AssistantRequestRepository;
import com.triphuddle.api.destination.repository.GroupMemberRepository;
import com.triphuddle.api.destination.repository.ItineraryRepository;
import com.triphuddle.api.destination.repository.PlaceRepository;
import com.triphuddle.api.destination.repository.TripPlanRepository;
import com.triphuddle.api.destination.service.AccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Huddle AI's answers to questions from group chats. A request is checked (membership, the group's license, the
 * day's AI budget and the asker's share), given the group's trip as context, and sent to the openai worker; its
 * answer goes back to api-chat with any change to the trip it proposes. It doesn't use the itinerary quota.
 */
@Slf4j
@Service
@Transactional
public class AssistantService {

    /** The openai worker's task for Huddle AI's answers. */
    public static final String TASK_NAME = "group-assistant";
    static final int MAX_REPLY = 1200;
    private static final int MAX_PLANS_LOOKED_AT = 20;

    private final AssistantRequestRepository requestRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final AccessService accessService;
    private final AiUsageRepository usageRepository;
    private final ContentProperties contentProperties;
    private final TripPlanRepository planRepository;
    private final ItineraryRepository itineraryRepository;
    private final PlaceRepository placeRepository;
    private final ItineraryService itineraryService;
    private final ProposalService proposalService;
    private final RabbitMQMessageProducer messageProducer;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    public AssistantService(AssistantRequestRepository requestRepository, GroupMemberRepository groupMemberRepository,
                            AccessService accessService, AiUsageRepository usageRepository,
                            ContentProperties contentProperties, TripPlanRepository planRepository,
                            ItineraryRepository itineraryRepository, PlaceRepository placeRepository,
                            ItineraryService itineraryService, ProposalService proposalService,
                            RabbitMQMessageProducer messageProducer, ObjectMapper objectMapper, Clock clock) {
        this.requestRepository = requestRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.accessService = accessService;
        this.usageRepository = usageRepository;
        this.contentProperties = contentProperties;
        this.planRepository = planRepository;
        this.itineraryRepository = itineraryRepository;
        this.placeRepository = placeRepository;
        this.itineraryService = itineraryService;
        this.proposalService = proposalService;
        this.messageProducer = messageProducer;
        // Unknown fields in an answer are dropped rather than failing it; the schema already pins the shape.
        this.objectMapper = objectMapper.copy().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
        this.clock = clock;
    }

    /**
     * Take a question from a group's chat: refuse it, or send it to the worker with the group's trip as context.
     * The same request twice is taken once.
     *
     * @param event the question
     */
    public void onRequested(AssistantRequestedEvent event) {
        if (requestRepository.existsByRequestId(event.requestId())) {
            log.info("Huddle AI request already taken [requestId={}]", event.requestId());
            return;
        }
        AssistantRequest request = new AssistantRequest();
        request.setRequestId(event.requestId());
        request.setConversationId(event.conversationId());
        request.setGroupId(event.groupId());
        request.setRequestedBy(event.requesterId());
        request.setLanguageCode(event.languageCode() == null ? "en" : event.languageCode());
        String refusal = refusalOf(event);
        if (refusal != null) {
            request.setStatus(AssistantRequestStatus.REFUSED);
            requestRepository.save(request);
            reply(event.requestId(), event.conversationId(), "UNAVAILABLE", null, null, null, refusal);
            log.info("Huddle AI request refused [requestId={}, reason={}]", event.requestId(), refusal);
            return;
        }

        TripPlan plan = planOf(event.groupId(), event.planId()).orElse(null);
        Itinerary itinerary = plan == null ? null : itineraryRepository.findForPlan(plan.getId()).stream()
                .filter(found -> found.getStatus() == ItineraryStatus.READY).findFirst().orElse(null);
        request.setPlanId(plan == null ? null : plan.getId());
        request.setItineraryId(itinerary == null ? null : itinerary.getId());
        request.setStatus(AssistantRequestStatus.PENDING);
        requestRepository.save(request);

        List<Place> destinations = plan == null ? List.of() : itineraryService.destinationsOf(plan);
        Collection<Place> candidates = plan == null ? List.of() : itineraryService.candidatesFor(destinations, plan);
        String prompt = AssistantPrompts.request(plan, destinations, candidates, itinerary, placeNames(itinerary),
                event);
        messageProducer.publishAfterCommit(new AiTextRequestedEvent(event.requestId(),
                        AiTextCompletedContract.AI_TEXT_COMPLETED_DESTINATION_QUEUE_NAME, TASK_NAME, null,
                        AssistantPrompts.system(request.getLanguageCode()), prompt, "assistant_answer",
                        AssistantSchemas.ANSWER, false, 4_000), "",
                AiTextRequestedContract.AI_TEXT_REQUESTED_QUEUE_NAME);
        log.info("Huddle AI request sent [requestId={}, planId={}, itineraryId={}]", event.requestId(),
                request.getPlanId(), request.getItineraryId());
    }

    /**
     * Take the worker's answer: keep any proposal that holds, and reply to the chat. An answer to a request no
     * longer waited for only counts its tokens.
     *
     * @param reply the answer
     */
    public void onAnswer(AiTextCompletedEvent reply) {
        usageRepository.addTokens(LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC), reply.inputTokens(),
                reply.outputTokens());
        Optional<AssistantRequest> waiting = requestRepository.lockByRequestId(reply.jobId())
                .filter(request -> request.getStatus() == AssistantRequestStatus.PENDING);
        if (waiting.isEmpty()) {
            log.info("Huddle AI answer no longer waited for [requestId={}]", reply.jobId());
            return;
        }
        AssistantRequest request = waiting.get();
        request.setStatus(AssistantRequestStatus.ANSWERED);
        AssistantAnswer answer = reply.status() == AiJobStatus.COMPLETED ? parse(reply.output()) : null;
        if (answer == null) {
            reply(request.getRequestId(), request.getConversationId(), "FAILED", null, null, null, null);
            return;
        }
        Optional<AssistantProposal> proposal = Optional.empty();
        if (answer.proposal() != null && request.getPlanId() != null) {
            TripPlan plan = planRepository.findByIdAndDeletedAtIsNull(request.getPlanId()).orElse(null);
            Itinerary itinerary = request.getItineraryId() == null ? null : itineraryRepository
                    .findByIdAndDeletedAtIsNull(request.getItineraryId()).orElse(null);
            if (plan != null) {
                proposal = proposalService.create(request, answer.proposal(), plan, itinerary);
            }
        }
        String text = answer.reply() == null ? "" : answer.reply().strip();
        if (text.isEmpty() && proposal.isEmpty()) {
            reply(request.getRequestId(), request.getConversationId(), "FAILED", null, null, null, null);
            return;
        }
        if (text.isEmpty()) {
            text = proposal.get().getSummary();
        }
        reply(request.getRequestId(), request.getConversationId(), "READY",
                text.length() <= MAX_REPLY ? text : text.substring(0, MAX_REPLY),
                proposal.map(AssistantProposal::getId).orElse(null),
                proposal.map(AssistantProposal::getSummary).orElse(null), null);
    }

    // Who may ask: a member of the group, with its license, within the day's budget and their own share.
    private String refusalOf(AssistantRequestedEvent event) {
        if (event.groupId() == null || !groupMemberRepository.existsByGroupIdAndUserId(event.groupId(),
                event.requesterId())) {
            return "NOT_A_MEMBER";
        }
        if (!accessService.hasAccess(event.requesterId(), event.groupId())) {
            return "NO_LICENSE";
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        if (usageRepository.tokensOn(today) >= contentProperties.dailyTokenHardLimit()
                || usageRepository.countGeneration(event.requesterId(), today)
                > contentProperties.maxGenerationsPerUserPerDay()) {
            return "BUDGET";
        }
        return null;
    }

    // The plan asked about if it is the group's, else the group's next trip not yet over.
    private Optional<TripPlan> planOf(UUID groupId, UUID planId) {
        Optional<TripPlan> named = planId == null ? Optional.empty() : planRepository.findByIdAndDeletedAtIsNull(planId)
                .filter(plan -> plan.getOwnerType() == LicenseTarget.GROUP && plan.getOwnerId().equals(groupId));
        if (named.isPresent()) {
            return named;
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneOffset.UTC);
        return planRepository.findForOwner(LicenseTarget.GROUP, groupId, PageRequest.of(0, MAX_PLANS_LOOKED_AT))
                .getContent().stream().filter(plan -> !plan.getEndDate().isBefore(today)).findFirst();
    }

    private Map<UUID, String> placeNames(Itinerary itinerary) {
        if (itinerary == null) {
            return Map.of();
        }
        Set<UUID> ids = itinerary.getDays().stream().flatMap(day -> day.getItems().stream())
                .map(ItineraryItem::getPlaceId).filter(Objects::nonNull).collect(Collectors.toSet());
        return ids.isEmpty() ? Map.of() : placeRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(Place::getId, Place::getName, (a, b) -> a));
    }

    private AssistantAnswer parse(String json) {
        try {
            return json == null ? null : objectMapper.readValue(json, AssistantAnswer.class);
        } catch (JsonProcessingException e) {
            log.warn("Huddle AI answer not understood: {}", e.getOriginalMessage());
            return null;
        }
    }

    private void reply(UUID requestId, UUID conversationId, String status, String text, UUID proposalId,
                       String proposalSummary, String reason) {
        messageProducer.publishAfterCommit(new AssistantRepliedEvent(requestId, conversationId, status, text,
                proposalId, proposalSummary, reason), "", AssistantRepliedContract.ASSISTANT_REPLIED_QUEUE_NAME);
    }
}
