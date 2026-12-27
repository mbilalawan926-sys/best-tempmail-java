# best-tempmail for Java

Disposable email inboxes for automated tests. Create a throwaway address, wait for the
email, and get the verification code or the link to click.

Java 11 or newer. No dependencies outside the JDK. Works from Kotlin as it is.

## Install

With [JitPack](https://jitpack.io/#mbilalawan926-sys/best-tempmail-java):

```xml
<repositories>
  <repository>
    <id>jitpack.io</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>

<dependency>
  <groupId>com.github.mbilalawan926-sys</groupId>
  <artifactId>best-tempmail-java</artifactId>
  <version>v1.0.0</version>
  <scope>test</scope>
</dependency>
```

Gradle:

```groovy
repositories { maven { url 'https://jitpack.io' } }
dependencies { testImplementation 'com.github.mbilalawan926-sys:best-tempmail-java:v1.0.0' }
```

## Use

```java
import com.besttempmail.*;

TempMailClient client = TempMailClient.create(System.getenv("BTM_API_KEY"));

try (TestInbox inbox = client.testInbox()) {        // deleted at the end, even if the test throws
    signUp(inbox.getAddress());
    String code = client.waitForCode(inbox.getAddress(),
        WaitOptions.create().filter(ListOptions.create().subject("verify")));
    submitCode(code);
}
```

Get a key at [best-tempmail.com/api](https://best-tempmail.com/api). Without one the free tier
applies: 3 inboxes per day per IP, and code and link extraction answer 402.

## These are real addresses on real domains

Most email-testing services are SMTP sandboxes: you point your own application's outgoing mail
at a fake server and read it back. That cannot test a signup on a site you do not control.
best-tempmail receives genuine internet mail at genuine public addresses, so a test can sign up
to a third-party service and get through its email verification.

## Waiting for mail

```java
WaitOptions opts = WaitOptions.create()
    .timeout(Duration.ofSeconds(90))
    .filter(ListOptions.create().from("github").hasCode(true));   // skips the welcome email

MessageSummary msg = client.waitForMessage(address, opts);
String code        = client.waitForCode(address, opts);
String url         = client.waitForActionUrl(address, opts);
```

Three things these helpers do that a hand-written loop usually gets wrong:

1. **They look at mail that already arrived before waiting.** The long-poll endpoint signals mail
   *arriving* and cannot see a message that landed before the call. In a test the email often
   wins the race against your next line of code. The tests here use a mock that refuses to
   answer the long poll at all, and they fail if this check is removed.
2. **With a filter they poll the listing instead of long-polling**, because the long poll cannot
   filter and a welcome email often arrives a second before the verification email.
3. **The timeout is yours, not the server's.** One long poll is capped at 55 seconds; a
   120-second timeout makes as many requests as it takes and really waits 120 seconds.

`waitForCode` throws `ExtractionException` if the mail arrived but held no code, rather than
returning an empty string your test would type into the form. `waitForOtp` returns the full
result (code, confidence, candidates) as data instead.

## Searching an inbox

Filters run on the server and combine with AND:

```java
MessageList page = client.listMessages(address, ListOptions.create()
    .from("github").subject("verify").query("confirm your email")
    .to("+signup")                         // plus-addressing: you+signup@...
    .body("click below")
    .excludeFrom("newsletter").excludeSubject("welcome")
    .attachmentName("invoice").attachmentType("pdf")
    .hasAttachments(true).hasCode(true).hasLink(true)
    .since(Instant.now().minusSeconds(3600))
    .order(ListOptions.Order.OLDEST).limit(50));

if (page.getMessages().isEmpty() && page.isScanLimitReached()) {
    // the search stopped looking; narrow it rather than concluding "nothing"
}
```

## Everything else

```java
Inbox inbox = client.createInbox(CreateInboxOptions.create().domain("linsal.site").lifetimeMinutes(120));
BulkResult batch = client.createInboxes(20);              // paid plans, one per parallel test
client.inbox(address);                                     // metadata
client.deleteInbox(address);                               // safe to call twice
client.domains();

Message msg = client.message(address, id);                 // text, html, attachments
for (Attachment att : msg.getAttachments()) {
    AttachmentFile f = client.downloadAttachment(address, msg.getId(), att); // checks the plan first
    Files.write(Path.of(f.getFilename()), f.getData());
}

client.otp(address, id);                                   // code, confidence, candidates
client.links(address, id).getActionLinks();
client.usage();                                            // plan, hourly quota
```

Every response object also has `raw()`, the JSON as the server sent it, so a field added to the
API later is reachable before this library knows about it.

## Webhooks

```java
Map<String, Object> reg = client.registerWebhook("https://example.com/hooks/tempmail"); // "secret" is shown once

// in your endpoint, with the RAW body bytes:
WebhookEvent event = Webhook.parse(secret,
    request.getHeader(Webhook.TIMESTAMP_HEADER),
    request.getHeader(Webhook.SIGNATURE_HEADER),
    rawBody);
```

`parse` throws `InvalidSignatureException` for a bad signature or a delivery older than five
minutes. Without this check anyone who learns the URL could post fake codes to your app.

## Errors

All unchecked, under `TempMailException`. `ApiException` carries `getStatus()`,
`getRequestId()`, `getUpgrade()` and `getRetryAfter()`, plus `isNotFound()`,
`isRateLimited()`, `isPaymentRequired()` and `isUnauthorized()`. A wait that times out throws
`NoMessageException`.

## Your key stays out of logs

`TempMailClient.toString()` never shows the key, because test runners print objects when a test
fails and CI logs are not private.

## Development

```bash
mvn test                                                  # mocked tests
mvn test-compile
java -cp target/classes:target/test-classes com.besttempmail.LiveCheck   # real API, needs BTM_API_KEY
```

MIT licensed.
