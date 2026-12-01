package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.ItineraryCommentReport;
import com.triphuddle.api.destination.entity.ReviewReportStatus;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Data access for {@link ItineraryCommentReport}.
 */
@Repository
public interface ItineraryCommentReportRepository extends BaseJpaRepository<ItineraryCommentReport, UUID> {

    /**
     * Check if a user already reported a comment.
     *
     * @param commentId the comment
     * @param userId the user
     * @return true if they did
     */
    boolean existsByCommentIdAndUserId(UUID commentId, UUID userId);

    /**
     * Find a comment's reports in a status.
     *
     * @param commentId the comment
     * @param status the status
     * @return the reports
     */
    List<ItineraryCommentReport> findByCommentIdAndStatus(UUID commentId, ReviewReportStatus status);

    /**
     * Find a page of open reports, the oldest first, after a cursor.
     *
     * @param isFirst whether this is the first page, which ignores the cursor
     * @param at the creation time of the previous page's last report
     * @param id its ID
     * @param limit how many to take
     * @return the reports, with their comments
     */
    @Query("""
            select r from ItineraryCommentReport r join fetch r.comment
            where r.status = com.triphuddle.api.destination.entity.ReviewReportStatus.OPEN
              and (:isFirst = true or r.createdAt > :at or (r.createdAt = :at and r.id > :id))
            order by r.createdAt asc, r.id asc""")
    List<ItineraryCommentReport> findOpen(@Param("isFirst") boolean isFirst, @Param("at") Instant at,
                                          @Param("id") UUID id, Pageable limit);

    /**
     * Find a page of settled reports, the most recently settled first, after a cursor.
     *
     * @param isFirst whether this is the first page, which ignores the cursor
     * @param at the settling time of the previous page's last report
     * @param id its ID
     * @param limit how many to take
     * @return the reports, with their comments
     */
    @Query("""
            select r from ItineraryCommentReport r join fetch r.comment
            where r.status <> com.triphuddle.api.destination.entity.ReviewReportStatus.OPEN
              and (:isFirst = true or r.resolvedAt < :at or (r.resolvedAt = :at and r.id < :id))
            order by r.resolvedAt desc, r.id desc""")
    List<ItineraryCommentReport> findSettled(@Param("isFirst") boolean isFirst, @Param("at") Instant at,
                                             @Param("id") UUID id, Pageable limit);
}
