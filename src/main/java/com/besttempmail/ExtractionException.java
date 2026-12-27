package com.besttempmail;

/**
 * The mail arrived but held no verification code, or no clear link to click.
 * Thrown only by {@link TempMailClient#waitForCode} and
 * {@link TempMailClient#waitForActionUrl}, which have nowhere else to put that
 * answer. The structured helpers return it as data.
 */
public class ExtractionException extends TempMailException {
    private static final long serialVersionUID = 1L;
    private final String messageId;
    private final String confidence;

    public ExtractionException(String message, String messageId, String confidence) {
        super(message);
        this.messageId = messageId;
        this.confidence = confidence;
    }

    public String getMessageId() { return messageId; }
    public String getConfidence() { return confidence; }
}
