package com.triphuddle.api.chat.entity;

/**
 * Where Huddle AI's answer stands: being written, written, failed or timed out, or not available to the group.
 */
public enum AssistantStatus {
    PENDING,
    READY,
    FAILED,
    UNAVAILABLE
}
