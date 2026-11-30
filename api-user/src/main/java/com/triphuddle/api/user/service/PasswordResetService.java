package com.triphuddle.api.user.service;

import com.triphuddle.api.user.config.PasswordResetProperties;
import com.triphuddle.api.user.entity.PasswordResetRequest;
import com.triphuddle.api.user.repository.PasswordResetRequestRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Password reset emails asked for while signed out, limited per address and per IP address.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class PasswordResetService {

    private static final Duration WINDOW = Duration.ofHours(1);

    private final PasswordResetRequestRepository requestRepository;
    private final PasswordResetProperties properties;
    private final UserService userService;

    /**
     * Email a reset link to the address, unless it or the IP address has reached its hourly limit.
     * The caller learns nothing either way: whether the address has an account, or whether a limit was hit.
     *
     * @param email the address typed into the form
     * @param ip the IP address the request came from
     */
    @Transactional
    public void requestReset(String email, String ip) {
        String emailHash = sha256(email.trim().toLowerCase(Locale.ROOT));
        String ipHash = sha256(ip);
        Instant since = Instant.now().minus(WINDOW);

        // Two requests at the same moment can both pass the count; a limit off by one is fine here.
        if (requestRepository.countByEmailHashAndCreatedAtAfter(emailHash, since) >= properties.maxPerEmailPerHour()
                || requestRepository.countByIpHashAndCreatedAtAfter(ipHash, since) >= properties.maxPerIpPerHour()) {
            log.warn("Password reset limit reached [emailHash={}, ipHash={}]", emailHash, ipHash);
            return;
        }

        PasswordResetRequest request = new PasswordResetRequest();
        request.setEmailHash(emailHash);
        request.setIpHash(ipHash);
        requestRepository.save(request);
        userService.resetPassword(email.trim());
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            // Every JVM must provide SHA-256.
            throw new IllegalStateException(e);
        }
    }
}
