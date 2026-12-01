package com.triphuddle.api.destination.entity;

/**
 * Where a Huddle AI proposal stands: open, applied, rejected, refused because its day changed, or past its time.
 */
public enum ProposalStatus {
    PROPOSED,
    APPLIED,
    REJECTED,
    STALE,
    EXPIRED
}
