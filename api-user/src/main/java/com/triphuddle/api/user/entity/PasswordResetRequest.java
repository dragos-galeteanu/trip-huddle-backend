package com.triphuddle.api.user.entity;

import com.triphuddle.common.entity.BaseJpaEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * A password reset email sent from the signed-out form, kept briefly to rate-limit the form.
 */
@Entity
@Table(name = "user_password_reset_requests")
@Getter
@Setter
@NoArgsConstructor
public class PasswordResetRequest extends BaseJpaEntity {

    // SHA-256 of the lower-cased address, so the table holds no addresses.
    @Column(name = "email_hash", nullable = false, length = 64)
    private String emailHash;

    @Column(name = "ip_hash", nullable = false, length = 64)
    private String ipHash;
}
