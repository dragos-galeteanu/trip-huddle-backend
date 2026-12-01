package com.triphuddle.api.chat.entity;

/**
 * One answer a poll offers.
 *
 * @param id its ID within the poll: "1" to "6", in the order given
 * @param label its text
 */
public record PollOption(String id, String label) {
}
