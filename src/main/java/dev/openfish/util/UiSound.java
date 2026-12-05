package dev.openfish.util;

import org.bukkit.Sound;

public enum UiSound {
    CLICK(Sound.UI_BUTTON_CLICK, 1.4f),
    PAGE(Sound.ITEM_BOOK_PAGE_TURN, 1.2f),
    TELEPORT(Sound.ENTITY_ENDERMAN_TELEPORT, 1.2f),
    SUCCESS(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 1.4f),
    ERROR(Sound.ENTITY_VILLAGER_NO, 1.0f),
    CATCH(Sound.ENTITY_FISHING_BOBBER_SPLASH, 1.0f),
    GREAT(Sound.BLOCK_NOTE_BLOCK_PLING, 1.4f),
    OUTSTANDING(Sound.ENTITY_PLAYER_LEVELUP, 1.2f),
    RECORD(Sound.UI_TOAST_CHALLENGE_COMPLETE, 1.0f),
    DELETE(Sound.ENTITY_ITEM_BREAK, 0.8f),
    TOGGLE(Sound.UI_BUTTON_CLICK, 1.8f),
    EAT(Sound.ENTITY_GENERIC_EAT, 1.1f),
    SELL(Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.8f),
    JUNK(Sound.ENTITY_ITEM_PICKUP, 0.6f);

    private final Sound sound;
    private final float pitch;

    UiSound(Sound sound, float pitch) {
        this.sound = sound;
        this.pitch = pitch;
    }

    public Sound sound() {
        return sound;
    }

    public float pitch() {
        return pitch;
    }
}
