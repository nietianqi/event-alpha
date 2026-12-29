package com.eventalpha.data.source;

import com.eventalpha.model.RawDisclosure;
import java.util.List;
import java.util.function.Predicate;

public interface ExternalEventCollector {
    /** Short name used in settings, storage and status, e.g. "sec". */
    String name();

    /**
     * Reads the source's newest disclosures.
     *
     * @param known tells whether a disclosure is already stored
     */
    Result collect(Predicate<RawDisclosure> known) throws Exception;

    /**
     * @param warnings disclosures that may be missing or could not be read
     * @param notice   something worth showing that is not a problem, or an empty text
     * @param commit   saves the collector's progress; run only after the items are safely stored, so that a
     *                 failed save is collected again
     */
    record Result(List<RawDisclosure> items, List<String> warnings, String notice, Runnable commit) {
        Result(List<RawDisclosure> items, List<String> warnings) {
            this(items, warnings, "", () -> { });
        }
    }
}
