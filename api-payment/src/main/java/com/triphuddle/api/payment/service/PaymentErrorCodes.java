package com.triphuddle.api.payment.service;

/**
 * The codes this service's refusals carry in the error body's {@code code}, for clients to branch on.
 */
public final class PaymentErrorCodes {

    // payments are still being set up for the license or the account; try again in a minute.
    public static final String RETRY_LATER = "RETRY_LATER";

    // the license is no longer offered.
    public static final String LICENSE_NOT_OFFERED = "LICENSE_NOT_OFFERED";

    private PaymentErrorCodes() {
    }
}
