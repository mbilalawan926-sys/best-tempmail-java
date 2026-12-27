# Changelog

## 1.0.0 (2026-12-27)

First release. Java 11 or newer. No dependencies outside the JDK.

- Inboxes: create, bulk create (up to 50), read, delete (idempotent), and `testInbox()`, an
  `AutoCloseable` that deletes the inbox at the end of a try-with-resources block, even if the test threw.
- Messages: list with every server-side filter (`from`, `subject`, `query`, `to`, `body`, `excludeFrom`,
  `excludeSubject`, `attachmentName`, `attachmentType`, `hasAttachments`, `hasCode`, `hasLink`,
  `since`, `until`, `order`), read one, download attachments.
- Waiting: `waitForMessage`, `waitForCode`, `waitForOtp`, `waitForActionUrl`, `waitForLinks`.
  Looks at mail that already arrived before long-polling, polls the listing when a filter is set, and
  honours the full timeout across as many requests as it takes.
- Code and link extraction, usage, webhooks with signature verification.
