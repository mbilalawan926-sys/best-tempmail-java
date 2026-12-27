package com.besttempmail;

/**
 * An inbox that deletes itself when closed, for try-with-resources:
 *
 * <pre>{@code
 * try (TestInbox inbox = client.testInbox()) {
 *     signUp(inbox.getAddress());
 *     String code = client.waitForCode(inbox.getAddress());
 * }
 * }</pre>
 *
 * A failure to tidy up is ignored, so it can never hide the test's own result.
 */
public final class TestInbox implements AutoCloseable {
    private final TempMailClient client;
    private final Inbox inbox;
    private boolean keep;

    TestInbox(TempMailClient client, Inbox inbox) {
        this.client = client;
        this.inbox = inbox;
    }

    public String getAddress() { return inbox.getAddress(); }
    public Inbox getInbox() { return inbox; }

    /** Keeps the inbox after close, to inspect what arrived. */
    public TestInbox keep() { keep = true; return this; }

    @Override
    public void close() {
        if (keep) return;
        try {
            client.deleteInbox(inbox.getAddress());
        } catch (RuntimeException ignored) {
            // cleanup must never turn a passing test red
        }
    }

    @Override
    public String toString() { return "TestInbox(" + inbox.getAddress() + ")"; }
}
