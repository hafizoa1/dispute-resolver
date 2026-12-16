package com.hafiz.disputeresolver.dto;

// Retrieval reference number: 12 letters or digits, always handled as text. A JSON number
// can't carry leading zeros, so it can never satisfy this pattern (e.g. 123456 instead of
// "000000123456") and is rejected rather than silently matched against the wrong payment.
public final class Rrn {

    public static final String PATTERN = "[0-9A-Za-z]{12}";
    public static final String MESSAGE = "must be 12 letters or digits, sent as text (e.g. \"000000123456\")";

    private Rrn() {
    }
}
