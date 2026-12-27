package com.besttempmail;

/** Base class for everything this library throws. Unchecked, so tests stay readable. */
public class TempMailException extends RuntimeException {
    private static final long serialVersionUID = 1L;
    public TempMailException(String message) {
        super(message.startsWith("best-tempmail") ? message : "best-tempmail: " + message);
    }

    public TempMailException(String message, Throwable cause) {
        super("best-tempmail: " + message, cause);
    }
}
