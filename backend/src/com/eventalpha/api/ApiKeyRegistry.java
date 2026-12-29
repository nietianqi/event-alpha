package com.eventalpha.api;

import com.eventalpha.billing.PlanTier;
import com.eventalpha.config.AppConfig;
import com.eventalpha.data.store.Hashes;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Data API keys issued by the operator, from EVENT_ALPHA_PRO_KEYS ("key:tier,key:tier"). There is no
 * built-in key. Keys are looked up by hash so that comparison time reveals nothing.
 */
public class ApiKeyRegistry {
    private static final int MIN_KEY_LENGTH = 24;

    private final Map<String, PlanTier> tierByKeyHash = new LinkedHashMap<>();

    public ApiKeyRegistry(AppConfig config) {
        for (String entry : config.get("EVENT_ALPHA_PRO_KEYS", "").split(",")) {
            if (entry.isBlank()) {
                continue;
            }
            String[] parts = entry.trim().split(":", 2);
            String key = parts[0].trim();
            if (key.length() < MIN_KEY_LENGTH) {
                throw new IllegalStateException("EVENT_ALPHA_PRO_KEYS: each key needs at least " + MIN_KEY_LENGTH + " characters");
            }
            tierByKeyHash.put(Hashes.sha256(key), PlanTier.fromCode(parts.length > 1 ? parts[1] : "pro"));
        }
    }

    /** Returns null when the key is missing or unknown. */
    public PlanTier resolveTier(String apiKey) {
        return apiKey == null || apiKey.isBlank() ? null : tierByKeyHash.get(Hashes.sha256(apiKey.trim()));
    }
}
