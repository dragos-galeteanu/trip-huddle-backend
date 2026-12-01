package com.triphuddle.api.destination.entity;

/**
 * A Huddle AI request: waiting for the worker's answer, answered, or refused before asking (no license, budget).
 */
public enum AssistantRequestStatus {
    PENDING,
    ANSWERED,
    REFUSED
}
