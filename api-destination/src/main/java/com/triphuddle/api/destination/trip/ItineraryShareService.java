package com.triphuddle.api.destination.trip;

import com.triphuddle.api.destination.config.TripProperties;
import com.triphuddle.api.destination.dto.PlaceRef;
import com.triphuddle.api.destination.dto.ShareLinkResponse;
import com.triphuddle.api.destination.dto.SharedItineraryResponse;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryItem;
import com.triphuddle.api.destination.entity.ItineraryShare;
import com.triphuddle.api.destination.entity.ItineraryStatus;
import com.triphuddle.api.destination.entity.Place;
import com.triphuddle.api.destination.entity.TripPlan;
import com.triphuddle.api.destination.mapper.PlaceMapper;
import com.triphuddle.api.destination.repository.ItineraryRepository;
import com.triphuddle.api.destination.repository.ItineraryShareRepository;
import com.triphuddle.api.destination.repository.PlaceRepository;
import com.triphuddle.common.exception.BusinessRuleException;
import com.triphuddle.common.exception.ResourceNotFoundException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Public, read-only links to itineraries: a traveller makes one, anyone with it reads the itinerary as it is now,
 * and any traveller revokes it.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class ItineraryShareService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final ItineraryShareRepository shareRepository;
    private final ItineraryRepository itineraryRepository;
    private final PlaceRepository placeRepository;
    private final PlaceMapper placeMapper;
    private final TripProperties properties;

    /**
     * Get an itinerary's link, making it if there is none; asking again returns the same link.
     *
     * @param itineraryId the itinerary, READY
     * @param userId the traveller sharing it
     * @return the link
     */
    public ShareLinkResponse share(UUID itineraryId, UUID userId) {
        Itinerary itinerary = itineraryRepository.findByIdAndDeletedAtIsNull(itineraryId)
                .orElseThrow(() -> notFound(itineraryId));
        if (itinerary.getStatus() != ItineraryStatus.READY) {
            throw new BusinessRuleException(TripErrorCodes.ITINERARY_NOT_READY,
                    "Only a written itinerary can be shared");
        }
        ItineraryShare share = shareRepository.findByItineraryIdAndDeletedAtIsNull(itineraryId).orElseGet(() -> {
            ItineraryShare created = new ItineraryShare();
            created.setItineraryId(itineraryId);
            created.setPlanId(itinerary.getPlan().getId());
            created.setToken(newToken());
            created.setCreatedBy(userId);
            log.info("Itinerary shared [itineraryId={}, userId={}]", itineraryId, userId);
            return shareRepository.saveAndFlush(created);
        });
        return toResponse(share);
    }

    /**
     * Get an itinerary's live link.
     *
     * @param itineraryId the itinerary
     * @return the link
     * @throws ResourceNotFoundException if it has none
     */
    @Transactional(readOnly = true)
    public ShareLinkResponse current(UUID itineraryId) {
        return shareRepository.findByItineraryIdAndDeletedAtIsNull(itineraryId).map(this::toResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Itinerary with id=%s is not shared".formatted(itineraryId)));
    }

    /**
     * Revoke an itinerary's link, so it opens nothing any more; revoking none changes nothing.
     *
     * @param itineraryId the itinerary
     * @param userId the traveller revoking it
     */
    public void revoke(UUID itineraryId, UUID userId) {
        shareRepository.findByItineraryIdAndDeletedAtIsNull(itineraryId).ifPresent(share -> {
            share.setDeletedAt(Instant.now());
            shareRepository.saveAndFlush(share);
            log.info("Itinerary share revoked [itineraryId={}, userId={}]", itineraryId, userId);
        });
    }

    /**
     * Read the itinerary behind a link, as it is now.
     *
     * @param token the link's token
     * @return the itinerary, without the travellers, notes, votes or comments
     * @throws ResourceNotFoundException if the link is unknown or revoked, or its itinerary or plan was deleted
     */
    @Transactional(readOnly = true)
    public SharedItineraryResponse view(String token) {
        Itinerary itinerary = shareRepository.findByTokenAndDeletedAtIsNull(token)
                .flatMap(share -> itineraryRepository.findByIdAndDeletedAtIsNull(share.getItineraryId()))
                .filter(found -> found.getPlan().getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("No shared itinerary at this link"));
        TripPlan plan = itinerary.getPlan();
        Set<UUID> placeIds = new HashSet<>(plan.getPlaceIds());
        itinerary.getDays().forEach(day -> day.getItems().stream().map(ItineraryItem::getPlaceId)
                .filter(Objects::nonNull).forEach(placeIds::add));
        Map<UUID, PlaceRef> places = placeRepository.findAllById(placeIds).stream()
                .filter(place -> place.getDeletedAt() == null && place.isListed())
                .collect(Collectors.toMap(Place::getId, placeMapper::toRef));
        List<SharedItineraryResponse.Day> days = itinerary.getDays().stream()
                .map(day -> new SharedItineraryResponse.Day(day.getDayNumber(), day.getDate(), day.getTitle(),
                        day.getSummary(), day.getItems().stream()
                        .map(item -> new SharedItineraryResponse.Item(item.getTimeOfDay(), item.getTitle(),
                                item.getDescription(), item.getPlaceId() == null ? null
                                : places.get(item.getPlaceId()), item.getDurationMinutes(), item.getTips()))
                        .toList()))
                .toList();
        return new SharedItineraryResponse(plan.getTitle(), plan.getStartDate(), plan.getEndDate(),
                plan.getPlaceIds().stream().map(places::get).filter(Objects::nonNull).toList(),
                itinerary.getSummary(), days, itinerary.getVersion(), itinerary.getUpdatedAt());
    }

    private ShareLinkResponse toResponse(ItineraryShare share) {
        return new ShareLinkResponse(share.getToken(), properties.shareUrl().replace("{token}", share.getToken()),
                share.getCreatedBy(), share.getCreatedAt());
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ResourceNotFoundException notFound(UUID itineraryId) {
        return new ResourceNotFoundException("Itinerary with id=%s not found".formatted(itineraryId));
    }
}
