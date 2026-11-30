package com.triphuddle.api.user.repository;

import com.triphuddle.api.user.entity.PasswordResetRequest;
import com.triphuddle.common.repository.BaseJpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.UUID;

/**
 * Data access for {@link PasswordResetRequest}.
 */
@Repository
public interface PasswordResetRequestRepository extends BaseJpaRepository<PasswordResetRequest, UUID> {

    /**
     * Count the reset emails sent to an address since a moment.
     *
     * @param emailHash the hash of the address
     * @param since the start of the window
     * @return how many were sent
     */
    long countByEmailHashAndCreatedAtAfter(String emailHash, Instant since);

    /**
     * Count the reset emails asked for from an IP address since a moment.
     *
     * @param ipHash the hash of the IP address
     * @param since the start of the window
     * @return how many were asked for
     */
    long countByIpHashAndCreatedAtAfter(String ipHash, Instant since);

    /**
     * Delete the requests made before a moment.
     *
     * @param before the cutoff
     * @return how many were deleted
     */
    @Modifying
    @Query("delete from PasswordResetRequest r where r.createdAt < :before")
    int deleteCreatedBefore(@Param("before") Instant before);
}
