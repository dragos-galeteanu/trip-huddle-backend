package com.triphuddle.api.chat.service;

/**
 * The codes this service's refusals carry in the error body's {@code code}, for clients to branch on.
 */
public final class ChatErrorCodes {

    // Huddle AI was asked outside a group chat.
    public static final String ASSISTANT_GROUP_CHATS_ONLY = "ASSISTANT_GROUP_CHATS_ONLY";

    // Huddle AI is still answering an earlier question in the chat.
    public static final String ASSISTANT_BUSY = "ASSISTANT_BUSY";

    // the caller asked Huddle AI as often as a day allows (429).
    public static final String ASSISTANT_DAILY_LIMIT = "ASSISTANT_DAILY_LIMIT";

    // the conversation no longer takes messages.
    public static final String CONVERSATION_READ_ONLY = "CONVERSATION_READ_ONLY";

    // the other user is disabled or deleted.
    public static final String USER_UNAVAILABLE = "USER_UNAVAILABLE";

    private ChatErrorCodes() {
    }
}
