package com.besttempmail;

import java.util.List;
import java.util.Map;

/** A page of messages plus what is needed to interpret it. */
public class MessageList extends Model {
    public MessageList(Map<String, Object> raw) {
        super(raw);
    }

    public String getAddress() {
        return str("address");
    }

    public List<MessageSummary> getMessages() {
        return list("messages", MessageSummary::new);
    }

    public long getLimit() {
        return lng("limit");
    }

    public long getOffset() {
        return lng("offset");
    }

    public long getReturned() {
        return lng("returned");
    }

    public boolean hasMore() {
        return bool("has_more");
    }

    /** Messages examined to build this page. */
    public long getScanned() {
        return lng("scanned");
    }

    /** True when the search stopped at its ceiling with the page unfilled. Empty with this false means nothing matches, definitively. Empty with it true means a match may exist further back: narrow the filter or set since. */
    public boolean isScanLimitReached() {
        return bool("scan_limit_reached");
    }
}
