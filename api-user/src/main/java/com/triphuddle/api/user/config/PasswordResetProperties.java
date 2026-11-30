package com.triphuddle.api.user.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Settings under {@code app.password-reset}: how often the signed-out form may send reset emails.
 *
 * @param maxPerEmailPerHour reset emails one address may receive in an hour
 * @param maxPerIpPerHour reset emails one IP address may ask for in an hour
 */
@ConfigurationProperties(prefix = "app.password-reset")
public record PasswordResetProperties(int maxPerEmailPerHour, int maxPerIpPerHour) {
}
