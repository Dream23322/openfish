package dev.openfish.spot;

import java.util.Map;

public final class SpotException extends Exception {
    private final String messageKey;
    private final Map<String, String> placeholders;

    public SpotException(String messageKey, Map<String, String> placeholders) {
        super(messageKey);
        this.messageKey = messageKey;
        this.placeholders = placeholders;
    }

    public String messageKey() {
        return messageKey;
    }

    public Map<String, String> placeholders() {
        return placeholders;
    }
}
