package dev.akanksha.bingeboard.reco;

import com.fasterxml.jackson.annotation.JsonFormat;

/** One thing the visitor did, as recorded in their browser. Unknown event types read as null. */
public record ProfileEvent(String key, @JsonFormat(with = JsonFormat.Feature.READ_UNKNOWN_ENUM_VALUES_AS_NULL) EventType type,
        long at) {
}
