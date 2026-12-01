package com.triphuddle.api.destination.trip;

import com.triphuddle.amqp.destination.TripActivityType;
import com.triphuddle.api.destination.config.SocialProperties;
import com.triphuddle.api.destination.dto.ItineraryCommentReportResponse;
import com.triphuddle.api.destination.dto.ItineraryCommentResponse;
import com.triphuddle.api.destination.entity.Itinerary;
import com.triphuddle.api.destination.entity.ItineraryComment;
import com.triphuddle.api.destination.entity.ItineraryCommentReport;
import com.triphuddle.api.destination.entity.ItineraryItem;
import com.triphuddle.api.destination.entity.ReviewReportStatus;
import com.triphuddle.api.destination.repository.ItineraryCommentReportRepository;
import com.triphuddle.api.destination.repository.ItineraryCommentRepository;
import com.triphuddle.api.destination.repository.ItineraryRepository;
import com.triphuddle.common.dto.CursorPaginated;
import com.triphuddle.common.dto.PageCursor;
import com.triphuddle.common.exception.ResourceNotFoundException;
import com.triphuddle.common.filter.CursorPaginationFilter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Travellers' comments on itinerary items, one level of replies deep. A comment follows its place when the item is
 * replaced; when the place leaves the day it stays on the day without an item, and comes back if the place does.
 */
@Slf4j
@Service
@Transactional
@RequiredArgsConstructor
public class ItineraryCommentService {

    static final int PREVIEW_LENGTH = 140;

    private final ItineraryCommentRepository commentRepository;
    private final ItineraryCommentReportRepository reportRepository;
    private final ItineraryRepository itineraryRepository;
    private final TripNotifier notifier;
    private final SocialProperties properties;
    private final Clock clock;

    /**
     * Comment on an item, or reply to a comment on it.
     *
     * @param itineraryId the itinerary
     * @param itemId the item
     * @param body the text
     * @param parentId the comment replied to, or null
     * @param userId the author
     * @return the comment
     */
    public ItineraryCommentResponse create(UUID itineraryId, UUID itemId, String body, UUID parentId, UUID userId) {
        ItineraryItem item = itineraryRepository.findItemOfItinerary(itemId, itineraryId)
                .orElseThrow(() -> new ResourceNotFoundException("Item with id=%s not found".formatted(itemId)));
        Itinerary itinerary = item.getDay().getItinerary();
        if (parentId != null) {
            ItineraryComment parent = commentRepository.findByIdAndDeletedAtIsNull(parentId)
                    .filter(found -> itemId.equals(found.getItemId()))
                    .orElseThrow(() -> new IllegalStateException("Reply to a comment on the same item"));
            if (parent.getParentId() != null) {
                throw new IllegalStateException("Replies go one level deep: reply to the comment itself");
            }
        }
        ItineraryComment comment = new ItineraryComment();
        comment.setPlanId(itinerary.getPlan().getId());
        comment.setItineraryId(itineraryId);
        comment.setItemId(itemId);
        comment.setDayNumber(item.getDay().getDayNumber());
        comment.setPlaceId(item.getPlaceId());
        comment.setAuthorId(userId);
        comment.setParentId(parentId);
        comment.setBody(requireBody(body));
        commentRepository.saveAndFlush(comment);
        String preview = comment.getBody().length() <= PREVIEW_LENGTH ? comment.getBody()
                : comment.getBody().substring(0, PREVIEW_LENGTH - 1) + "…";
        notifier.activity(itinerary, userId, TripActivityType.COMMENT_CREATED, comment.getId(),
                TripNotifier.titled(itinerary.getPlan(), item.getTitle(), Map.of("itemId", itemId.toString(),
                        "dayNumber", String.valueOf(comment.getDayNumber()), "preview", preview)));
        log.info("Itinerary comment written [id={}, itineraryId={}, itemId={}]", comment.getId(), itineraryId, itemId);
        return toResponse(comment, false);
    }

    /**
     * Change the text of a comment.
     *
     * @param commentId the comment
     * @param body the new text
     * @param userId the author
     * @return the comment
     */
    public ItineraryCommentResponse edit(UUID commentId, String body, UUID userId) {
        ItineraryComment comment = lockLive(commentId);
        if (comment.isHidden()) {
            throw new IllegalStateException("A hidden comment can't be edited");
        }
        comment.setBody(requireBody(body));
        comment.setEditedAt(now());
        published(comment, userId, TripActivityType.COMMENT_UPDATED);
        return toResponse(comment, false);
    }

    /**
     * Delete a comment; it keeps its place in the thread without its text.
     *
     * @param commentId the comment
     * @param userId who deletes it
     */
    public void delete(UUID commentId, UUID userId) {
        ItineraryComment comment = lockLive(commentId);
        comment.setDeletedAt(now());
        published(comment, userId, TripActivityType.COMMENT_DELETED);
        log.info("Itinerary comment deleted [id={}, userId={}]", commentId, userId);
    }

    /**
     * Get a page of an item's comments, the oldest first.
     *
     * @param itineraryId the itinerary
     * @param itemId the item
     * @param filter the cursor and page size
     * @param isStaff whether the caller is staff, who see hidden text
     * @return a page of comments
     */
    @Transactional(readOnly = true)
    public CursorPaginated<ItineraryCommentResponse> getForItem(UUID itineraryId, UUID itemId,
                                                                CursorPaginationFilter filter, boolean isStaff) {
        itineraryRepository.findItemOfItinerary(itemId, itineraryId)
                .orElseThrow(() -> new ResourceNotFoundException("Item with id=%s not found".formatted(itemId)));
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 2);
        boolean isFirst = cursor == null;
        List<ItineraryComment> found = commentRepository.findForItem(itemId, isFirst,
                isFirst ? PageCursor.FIRST_INSTANT : cursor.instantAt(0),
                isFirst ? PageCursor.FIRST_ID : cursor.uuidAt(1), filter.toLimit());
        return page(found, filter, isStaff);
    }

    /**
     * Get a page of an itinerary's comments, of one day or all, removed stops' included, the oldest first.
     *
     * @param itineraryId the itinerary
     * @param dayNumber the day, or null for every day
     * @param filter the cursor and page size
     * @param isStaff whether the caller is staff, who see hidden text
     * @return a page of comments
     */
    @Transactional(readOnly = true)
    public CursorPaginated<ItineraryCommentResponse> getForItinerary(UUID itineraryId, Integer dayNumber,
                                                                     CursorPaginationFilter filter, boolean isStaff) {
        itineraryRepository.findByIdAndDeletedAtIsNull(itineraryId)
                .orElseThrow(() -> new ResourceNotFoundException("Itinerary with id=%s not found"
                        .formatted(itineraryId)));
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 2);
        boolean isFirst = cursor == null;
        List<ItineraryComment> found = commentRepository.findForItinerary(itineraryId, dayNumber, isFirst,
                isFirst ? PageCursor.FIRST_INSTANT : cursor.instantAt(0),
                isFirst ? PageCursor.FIRST_ID : cursor.uuidAt(1), filter.toLimit());
        return page(found, filter, isStaff);
    }

    /**
     * Report a comment; enough open reports hide it until staff look.
     *
     * @param commentId the comment
     * @param userId who reports it
     * @param reason why
     * @return the report
     */
    public ItineraryCommentReportResponse report(UUID commentId, UUID userId, String reason) {
        ItineraryComment comment = lockLive(commentId);
        if (comment.isHidden()) {
            throw new ResourceNotFoundException("Comment with id=%s not found".formatted(commentId));
        }
        if (userId.equals(comment.getAuthorId())) {
            throw new IllegalStateException("You can't report your own comment");
        }
        if (reportRepository.existsByCommentIdAndUserId(commentId, userId)) {
            throw new IllegalStateException("You already reported this comment");
        }
        ItineraryCommentReport report = new ItineraryCommentReport();
        report.setComment(comment);
        report.setUserId(userId);
        report.setReason(reason.strip());
        report.setStatus(ReviewReportStatus.OPEN);
        reportRepository.saveAndFlush(report);
        comment.setOpenReportCount(comment.getOpenReportCount() + 1);
        if (comment.getOpenReportCount() >= properties.reviewAutoHideReports()) {
            hide(comment, "Hidden after reports, waiting for staff", null);
            log.info("Itinerary comment hidden after reports [id={}, reports={}]", commentId,
                    comment.getOpenReportCount());
        }
        return toResponse(report);
    }

    /**
     * Get reports for staff.
     *
     * @param isOpen whether to get the open ones
     * @param filter the cursor and page size
     * @return a page of reports
     */
    @Transactional(readOnly = true)
    public CursorPaginated<ItineraryCommentReportResponse> getReports(boolean isOpen, CursorPaginationFilter filter) {
        PageCursor cursor = PageCursor.decode(filter.getCursor(), 2);
        boolean isFirst = cursor == null;
        Instant at = isFirst ? PageCursor.FIRST_INSTANT : cursor.instantAt(0);
        UUID id = isFirst ? PageCursor.FIRST_ID : cursor.uuidAt(1);
        List<ItineraryCommentReport> found = isOpen ? reportRepository.findOpen(isFirst, at, id, filter.toLimit())
                : reportRepository.findSettled(isFirst, at, id, filter.toLimit());
        return CursorPaginated.of(found, filter.getLimit(),
                report -> PageCursor.of(isOpen ? report.getCreatedAt() : report.getResolvedAt(), report.getId()),
                reports -> reports.stream().map(this::toResponse).toList());
    }

    /**
     * Settle every open report of a comment by keeping or hiding it.
     *
     * @param reportId one of its reports
     * @param isHiding whether to hide the comment
     * @param staffId the staff member
     * @return the report
     */
    public ItineraryCommentReportResponse resolve(UUID reportId, boolean isHiding, UUID staffId) {
        ItineraryCommentReport report = reportRepository.findByIdAndDeletedAtIsNull(reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Report with id=%s not found".formatted(reportId)));
        ItineraryComment comment = commentRepository.lockById(report.getComment().getId()).orElseThrow();
        Instant now = now();
        for (ItineraryCommentReport open : reportRepository.findByCommentIdAndStatus(comment.getId(),
                ReviewReportStatus.OPEN)) {
            open.setStatus(isHiding ? ReviewReportStatus.HIDDEN : ReviewReportStatus.KEPT);
            open.setResolvedByUserId(staffId);
            open.setResolvedAt(now);
        }
        comment.setOpenReportCount(0);
        if (isHiding) {
            hide(comment, "Hidden by staff after reports", staffId);
        } else {
            comment.setHidden(false);
            comment.setHiddenAt(null);
            comment.setHiddenReason(null);
            comment.setHiddenByUserId(null);
        }
        log.info("Itinerary comment reports settled [commentId={}, isHiding={}, staffId={}]", comment.getId(),
                isHiding, staffId);
        return toResponse(report);
    }

    /**
     * Count the live comments of items, for embedding in an itinerary.
     *
     * @param itemIds the items
     * @return the count by item; items without comments are left out
     */
    @Transactional(readOnly = true)
    public Map<UUID, Long> countsFor(Collection<UUID> itemIds) {
        Map<UUID, Long> counts = new HashMap<>();
        if (!itemIds.isEmpty()) {
            commentRepository.countByItem(itemIds).forEach(row -> counts.put((UUID) row[0], (Long) row[1]));
        }
        return counts;
    }

    /**
     * Move the comments of replaced items to the items that took their place, leave the rest on the day without an
     * item, and bring back comments left on the day whose place is on it again.
     *
     * @param itinerary the itinerary
     * @param dayNumber the day
     * @param removedItemIds the items that are gone
     * @param successors the new item for each gone item whose place stayed on the day
     * @param added the items that are new on the day
     */
    public void onItemsReplaced(Itinerary itinerary, int dayNumber, Collection<UUID> removedItemIds,
                                Map<UUID, UUID> successors, List<ItineraryItem> added) {
        if (!removedItemIds.isEmpty()) {
            for (ItineraryComment comment : commentRepository.findByItemIdIn(removedItemIds)) {
                comment.setItemId(successors.get(comment.getItemId()));
            }
            commentRepository.flush();
        }
        Map<UUID, UUID> itemByPlace = new HashMap<>();
        added.stream().filter(item -> item.getPlaceId() != null)
                .forEach(item -> itemByPlace.putIfAbsent(item.getPlaceId(), item.getId()));
        if (!itemByPlace.isEmpty()) {
            for (ItineraryComment comment : commentRepository.findDetached(itinerary.getId(), dayNumber,
                    itemByPlace.keySet())) {
                comment.setItemId(itemByPlace.get(comment.getPlaceId()));
            }
        }
    }

    /**
     * Empty a deleted user's comments and forget them as author.
     *
     * @param userId the user
     * @return how many were emptied
     */
    public int forgetAuthor(UUID userId) {
        return commentRepository.forgetAuthor(userId, now());
    }

    private ItineraryComment lockLive(UUID commentId) {
        return commentRepository.lockById(commentId).filter(comment -> comment.getDeletedAt() == null)
                .orElseThrow(() -> new ResourceNotFoundException("Comment with id=%s not found".formatted(commentId)));
    }

    private void published(ItineraryComment comment, UUID userId, TripActivityType type) {
        itineraryRepository.findByIdAndDeletedAtIsNull(comment.getItineraryId()).ifPresent(itinerary ->
                notifier.activity(itinerary, userId, type, comment.getId(), TripNotifier.titled(itinerary.getPlan(),
                        itemTitleOf(comment), Map.of("itemId", Objects.toString(comment.getItemId(), ""),
                                "dayNumber", String.valueOf(comment.getDayNumber())))));
    }

    // A comment waiting on its day has no item: then nothing is named.
    private String itemTitleOf(ItineraryComment comment) {
        return comment.getItemId() == null ? null : itineraryRepository
                .findItemOfItinerary(comment.getItemId(), comment.getItineraryId())
                .map(ItineraryItem::getTitle).orElse(null);
    }

    private void hide(ItineraryComment comment, String reason, UUID staffId) {
        comment.setHidden(true);
        comment.setHiddenReason(reason);
        comment.setHiddenAt(now());
        comment.setHiddenByUserId(staffId);
    }

    private CursorPaginated<ItineraryCommentResponse> page(List<ItineraryComment> found,
                                                           CursorPaginationFilter filter, boolean isStaff) {
        return CursorPaginated.of(found, filter.getLimit(),
                comment -> PageCursor.of(comment.getCreatedAt(), comment.getId()),
                comments -> comments.stream().map(comment -> toResponse(comment, isStaff)).toList());
    }

    private static String requireBody(String body) {
        String stripped = body == null ? "" : body.strip();
        if (stripped.isEmpty() || stripped.length() > 2000) {
            throw new IllegalStateException("A comment has 1 to 2,000 characters");
        }
        return stripped;
    }

    private ItineraryCommentReportResponse toResponse(ItineraryCommentReport report) {
        return new ItineraryCommentReportResponse(report.getId(), toResponse(report.getComment(), true),
                report.getUserId(), report.getReason(), report.getStatus(), report.getCreatedAt(),
                report.getResolvedByUserId(), report.getResolvedAt());
    }

    // Travellers see neither a deleted nor a hidden comment's text; staff see a hidden one's, and why.
    private static ItineraryCommentResponse toResponse(ItineraryComment comment, boolean isStaff) {
        boolean isDeleted = comment.getDeletedAt() != null;
        String body = isDeleted || (comment.isHidden() && !isStaff) ? null : comment.getBody();
        return new ItineraryCommentResponse(comment.getId(), comment.getItineraryId(), comment.getItemId(),
                comment.getDayNumber(), comment.getPlaceId(), comment.getAuthorId(), comment.getParentId(), body,
                isDeleted, comment.isHidden(), isStaff ? comment.getHiddenReason() : null, comment.getEditedAt(),
                comment.getCreatedAt());
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.MICROS);
    }
}
