package com.besttempmail;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.Callable;

/**
 * Checks this SDK against the real API. Not a unit test (surefire skips it):
 * run it on purpose. One line per check; keeps going after a failure so one
 * break cannot hide the rest. Exits 1 if anything failed.
 *
 * <pre>
 * mvn -B test-compile
 * java -cp target/classes:target/test-classes com.besttempmail.LiveCheck
 * </pre>
 *
 * What it cannot cover: nothing here sends an email to the inbox, so code and
 * link extraction on real mail are covered by the mocked tests only.
 */
public final class LiveCheck {
    private static int failures;

    private static void check(String name, Callable<String> body) {
        try {
            String d = body.call();
            System.out.println("PASS  " + name + (d == null || d.isEmpty() ? "" : "  (" + d + ")"));
        } catch (Throwable e) {
            failures++;
            System.out.println("FAIL  " + name + ": " + e);
        }
    }

    private static void must(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    public static void main(String[] args) {
        String key = System.getenv("BTM_API_KEY");
        if (key == null || key.isEmpty()) {
            System.err.println("BTM_API_KEY is not set; refusing to run a live check that would test nothing.");
            System.exit(1);
        }
        TempMailClient client = TempMailClient.create(key);

        check("health", () -> { must(client.health().get("status") != null, "no status"); return null; });
        check("usage with a key", () -> "plan " + client.usage().getPlan());
        check("the key is not in toString", () -> { must(!client.toString().contains(key), "key leaked"); return null; });

        Inbox inbox;
        try {
            inbox = client.createInbox();
        } catch (RuntimeException e) {
            System.out.println("FAIL  create inbox: " + e);
            System.exit(1);
            return;
        }
        String a = inbox.getAddress();
        check("create inbox", () -> {
            must(inbox.getExpiresAt() == null || inbox.getExpiresAt().isAfter(Instant.now()),
                    "expiry is in the past: UTC parsing is wrong");
            return a;
        });
        check("domains", () -> { must(!client.domains().isEmpty(), "empty"); return null; });
        check("inbox info", () -> { must(a.equals(client.inbox(a).getAddress()), "mismatch"); return null; });
        check("empty listing", () -> { must(client.listMessages(a).getMessages().isEmpty(), "not empty"); return null; });
        check("every search filter is accepted", () -> {
            client.listMessages(a, ListOptions.create().from("a").subject("b").query("c").to("+x").body("d")
                    .excludeFrom("e").excludeSubject("f").attachmentName("g").attachmentType("pdf")
                    .hasAttachments(false).hasCode(true).hasLink(false).since(Instant.now().minusSeconds(3600))
                    .order(ListOptions.Order.OLDEST).limit(5));
            return null;
        });
        check("filtered wait times out cleanly", () -> {
            try {
                client.waitForMessage(a, WaitOptions.create().timeout(Duration.ofSeconds(3))
                        .filter(ListOptions.create().subject("never")));
                throw new AssertionError("returned a message");
            } catch (NoMessageException expected) {
                return null;
            }
        });
        check("unfiltered wait honours a timeout above 55s", () -> {
            long started = System.nanoTime();
            try {
                client.waitForMessage(a, WaitOptions.create().timeout(Duration.ofSeconds(70)));
                throw new AssertionError("returned a message");
            } catch (NoMessageException expected) {
                double w = (System.nanoTime() - started) / 1e9;
                must(w >= 69, String.format("gave up after %.1fs", w));
                return String.format("waited %.1fs across multiple long polls, then reported nothing", w);
            }
        });
        check("unknown message is a 404", () -> {
            try {
                client.message(a, "nope");
                throw new AssertionError("no error");
            } catch (ApiException e) {
                must(e.isNotFound(), "got " + e.getStatus());
                return null;
            }
        });
        check("delete inbox", () -> { client.deleteInbox(a); return null; });
        check("delete again is not an error", () -> { client.deleteInbox(a); return null; });

        System.out.println(failures == 0 ? "\nALL PASSED" : "\n" + failures + " FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }
}
