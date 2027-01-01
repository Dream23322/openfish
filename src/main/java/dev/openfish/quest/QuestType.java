package dev.openfish.quest;

/** The catch condition one quest counts. */
public enum QuestType {
    /** Any fish. */
    CATCH_FISH,
    /** A fish whose species tier is at least the quest tier. */
    CATCH_TIER,
    /** A fish at or above the quest weight. */
    CATCH_WEIGHT,
    /** A catch streak at or above the quest target. */
    CATCH_STREAK,
    /** A fish of one specific species. */
    CATCH_SPECIES,
    /** A fish whose catch rating is at least the quest's minimum rating. */
    CATCH_RATING
}
