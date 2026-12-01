package com.triphuddle.api.destination.repository;

import com.triphuddle.api.destination.entity.ItineraryComment;
import com.triphuddle.common.repository.BaseJpaRepository;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Data access for {@link ItineraryComment}.
 */
@Repository
public interface ItineraryCommentRepository extends BaseJpaRepository<ItineraryComment, UUID> {

    /**
     * Lock a comment, deleted or not.
     *
     * @param id the ID of the comment
     * @return the comment
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ItineraryComment c where c.id = :id")
    Optional<ItineraryComment> lockById(@Param("id") UUID id);

    /**
     * Find a page of an item's comments, the oldest first, after a cursor; deleted ones stay so threads hold.
     *
     * @param itemId the item
     * @param isFirst whether this is the first page, which ignores the cursor
     * @param at the creation time of the previous page's last comment
     * @param id its ID
     * @param limit how many to take
     * @return the comments
     */
    @Query("""
            select c from ItineraryComment c where c.itemId = :itemId
              and (:isFirst = true or c.createdAt > :at or (c.createdAt = :at and c.id > :id))
            order by c.createdAt asc, c.id asc""")
    List<ItineraryComment> findForItem(@Param("itemId") UUID itemId, @Param("isFirst") boolean isFirst,
                                       @Param("at") Instant at, @Param("id") UUID id, Pageable limit);

    /**
     * Find a page of an itinerary's comments, of one day or all, the oldest first, after a cursor.
     *
     * @param itineraryId the itinerary
     * @param dayNumber the day, or null for every day
     * @param isFirst whether this is the first page, which ignores the cursor
     * @param at the creation time of the previous page's last comment
     * @param id its ID
     * @param limit how many to take
     * @return the comments
     */
    @Query("""
            select c from ItineraryComment c where c.itineraryId = :itineraryId
              and (:dayNumber is null or c.dayNumber = :dayNumber)
              and (:isFirst = true or c.createdAt > :at or (c.createdAt = :at and c.id > :id))
            order by c.createdAt asc, c.id asc""")
    List<ItineraryComment> findForItinerary(@Param("itineraryId") UUID itineraryId,
                                            @Param("dayNumber") Integer dayNumber, @Param("isFirst") boolean isFirst,
                                            @Param("at") Instant at, @Param("id") UUID id, Pageable limit);

    /**
     * Count the live comments of some items.
     *
     * @param itemIds the items
     * @return pairs of item ID and count
     */
    @Query("""
            select c.itemId, count(c) from ItineraryComment c where c.itemId in :itemIds and c.deletedAt is null
            group by c.itemId""")
    List<Object[]> countByItem(@Param("itemIds") Collection<UUID> itemIds);

    /**
     * Find an itinerary day's comments whose item is gone and whose place is one of these.
     *
     * @param itineraryId the itinerary
     * @param dayNumber the day
     * @param placeIds the places
     * @return the comments
     */
    @Query("""
            select c from ItineraryComment c where c.itineraryId = :itineraryId and c.dayNumber = :dayNumber
              and c.itemId is null and c.placeId in :placeIds""")
    List<ItineraryComment> findDetached(@Param("itineraryId") UUID itineraryId, @Param("dayNumber") int dayNumber,
                                        @Param("placeIds") Collection<UUID> placeIds);

    /**
     * Find the comments of some items.
     *
     * @param itemIds the items
     * @return the comments
     */
    List<ItineraryComment> findByItemIdIn(Collection<UUID> itemIds);

    /**
     * Empty a deleted user's comments and forget them as author; the rows stay so threads hold together.
     *
     * @param userId the user
     * @param at when
     * @return how many were emptied
     */
    @Modifying
    @Query("""
            update ItineraryComment c set c.body = '', c.authorId = null, c.updatedAt = :at,
              c.deletedAt = coalesce(c.deletedAt, :at)
            where c.authorId = :userId""")
    int forgetAuthor(@Param("userId") UUID userId, @Param("at") Instant at);
}
