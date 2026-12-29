package com.eventalpha.rules;

import com.eventalpha.model.EventSignal;
import java.time.Instant;
import java.util.List;

/**
 * A reviewed change of a deal, for alerts.
 *
 * @param event      the filing that reported it
 * @param key        changes when a reviewer corrects the published content, so that readers hear of it again
 * @param at         when the content was first approved
 * @param labels     what happened, e.g. a raise or an extension
 * @param details    one line per change, with the values before and after and the quote
 * @param correction something else was published for this filing before
 */
public record DealChange(EventSignal event, String key, Instant at, List<String> labels, List<String> details, boolean correction) {
}
