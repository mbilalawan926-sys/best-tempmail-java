package com.besttempmail;

/**
 * A wait expired with nothing matching. An exception rather than null on
 * purpose: in a test, no email arriving is a failure, and a null invites the
 * caller to carry on and dereference it far from the cause.
 */
public class NoMessageException extends TempMailException {
    private static final long serialVersionUID = 1L;
    public NoMessageException(String message) {
        super(message);
    }
}
