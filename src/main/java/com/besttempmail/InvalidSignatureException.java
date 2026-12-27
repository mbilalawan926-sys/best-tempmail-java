package com.besttempmail;

/** A webhook delivery failed verification. Treat as hostile input. */
public class InvalidSignatureException extends TempMailException {
    private static final long serialVersionUID = 1L;
    public InvalidSignatureException(String message) {
        super("webhook rejected: " + message);
    }
}
