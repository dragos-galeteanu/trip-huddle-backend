package com.triphuddle.api.chat.entity;

/**
 * A {@code USER} message is written by a participant, a {@code SYSTEM} one records a change to the
 * conversation, an {@code INTERNAL_NOTE} is only seen by the staff of a support chat, and an {@code ASSISTANT} one is
 * Huddle AI's answer in a group's chat.
 */
public enum MessageKind {
    USER,
    SYSTEM,
    INTERNAL_NOTE,
    ASSISTANT
}
