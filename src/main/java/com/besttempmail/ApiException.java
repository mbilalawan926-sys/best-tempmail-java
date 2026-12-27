package com.besttempmail;

import java.time.Duration;

/** The server answered outside the 2xx range. */
public class ApiException extends TempMailException {
    private static final long serialVersionUID = 1L;
    private final int status;
    private final String serverMessage;
    private final String requestId;
    private final String upgrade;
    private final Duration retryAfter;

    public ApiException(int status, String serverMessage, String requestId, String upgrade, Duration retryAfter) {
        super(describe(status, serverMessage, requestId, upgrade, retryAfter));
        this.status = status;
        this.serverMessage = serverMessage;
        this.requestId = requestId;
        this.upgrade = upgrade;
        this.retryAfter = retryAfter;
    }

    private static String describe(int status, String msg, String id, String upgrade, Duration retry) {
        StringBuilder b = new StringBuilder("best-tempmail: ").append(status);
        if (msg != null && !msg.isEmpty()) b.append(": ").append(msg);
        if (retry != null) b.append(" (retry after ").append(retry.getSeconds()).append("s)");
        if (upgrade != null) b.append(" (see ").append(upgrade).append(')');
        if (id != null) b.append(" [request ").append(id).append(']');
        return b.toString();
    }

    public int getStatus() { return status; }
    /** The server's explanation, or the start of the raw body when it was not JSON. */
    public String getServerMessage() { return serverMessage; }
    /** Identifies this call in the server's logs. Quote it in a support request. */
    public String getRequestId() { return requestId; }
    /** A link to pricing, when the plan is the reason for the refusal. */
    public String getUpgrade() { return upgrade; }
    /** The server's advice on when to try again, or null. */
    public Duration getRetryAfter() { return retryAfter; }

    /**
     * The inbox or message does not exist, has expired, or belongs to another
     * key. The server answers 404 for that last case on purpose: a 403 would
     * confirm the address exists.
     */
    public boolean isNotFound() { return status == 404; }
    /** Hourly quota, burst limit or concurrent-wait limit. See {@link #getRetryAfter()}. */
    public boolean isRateLimited() { return status == 429; }
    /** The plan does not include this. Retrying will not help. */
    public boolean isPaymentRequired() { return status == 402; }
    /** The API key was rejected as invalid or inactive. */
    public boolean isUnauthorized() { return status == 401; }
}
