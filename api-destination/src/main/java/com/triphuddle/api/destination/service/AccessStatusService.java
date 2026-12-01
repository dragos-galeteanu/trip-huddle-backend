package com.triphuddle.api.destination.service;

import com.triphuddle.amqp.license.LicenseTarget;
import com.triphuddle.api.destination.config.DestinationProperties;
import com.triphuddle.api.destination.config.TripProperties;
import com.triphuddle.api.destination.dto.AccessResponse;
import com.triphuddle.api.destination.dto.ItineraryQuotaResponse;
import com.triphuddle.api.destination.dto.MyAccessResponse;
import com.triphuddle.api.destination.repository.GroupMemberRepository;
import com.triphuddle.api.destination.repository.QuotaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Tells a user what their licenses and their groups' give them: access, and the AI itineraries left this month.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AccessStatusService {

    private final AccessService accessService;
    private final GroupMemberRepository groupMemberRepository;
    private final QuotaRepository quotaRepository;
    private final DestinationProperties destinationProperties;
    private final TripProperties tripProperties;
    private final Clock clock;

    /**
     * Get a user's own access and that of each group they are in, never another group's.
     *
     * @param userId the ID of the user
     * @return their access, and their groups' ordered by group ID
     */
    public MyAccessResponse accessOf(UUID userId) {
        Instant now = clock.instant();
        List<AccessResponse> groups = groupMemberRepository.findGroupIdsByUserId(userId).stream()
                .sorted(Comparator.naturalOrder())
                .map(groupId -> accessOf(LicenseTarget.GROUP, groupId, now))
                .toList();
        return new MyAccessResponse(accessOf(LicenseTarget.USER, userId, now), groups);
    }

    private AccessResponse accessOf(LicenseTarget type, UUID id, Instant now) {
        String quotaKey = tripProperties.itineraryQuotaEntitlement();
        int limit = accessService.quotaOf(type, id, quotaKey);
        ItineraryQuotaResponse quota = new ItineraryQuotaResponse(limit == Integer.MAX_VALUE ? null : limit,
                quotaRepository.usedIn(type, id, quotaKey, QuotaPeriod.of(now)), QuotaPeriod.nextStart(now));
        return new AccessResponse(type == LicenseTarget.GROUP ? id : null,
                accessService.hasEntitlement(type, id, destinationProperties.accessEntitlement()),
                accessService.graceUntil(type, id), quota);
    }
}
