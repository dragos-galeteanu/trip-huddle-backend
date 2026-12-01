package com.triphuddle.api.chat.config;

/**
 * Settings under {@code app.chat.assistant}: how much Huddle AI may be asked, and how long to wait for it.
 *
 * @param maxRequestsPerUserPerDay requests one user may make in a UTC day
 * @param contextMessages how many of the chat's latest messages it is given
 * @param pendingTimeoutMinutes how long an answer is waited for before the message is marked FAILED
 * @param timeoutIntervalMs the pause between checks for answers that took too long
 */
public record AssistantProperties(int maxRequestsPerUserPerDay, int contextMessages, int pendingTimeoutMinutes,
                                  long timeoutIntervalMs) {
}
