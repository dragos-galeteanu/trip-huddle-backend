package com.triphuddle.api.chat.entity;

/**
 * A {@code USER} message is written by a participant, a {@code SYSTEM} one records a change to the
 * conversation, an {@code INTERNAL_NOTE} is only seen by the staff of a support chat, an {@code ASSISTANT} one is
 * Huddle AI's answer in a group's chat, and a {@code POLL} is a participant's question for their group to vote on.
 */
public enum MessageKind {
    USER,
    SYSTEM,
    INTERNAL_NOTE,
    ASSISTANT,
    POLL
}
