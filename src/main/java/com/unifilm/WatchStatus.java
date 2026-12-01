package com.unifilm;

/**
 * Where a movie sits in someone's list.
 */
public enum WatchStatus {

    WATCHING("Watching", "watching"),
    COMPLETED("Completed", "completed"),
    ON_HOLD("On Hold", "on-hold"),
    DROPPED("Dropped", "dropped"),
    PLAN_TO_WATCH("Plan to Watch", "plan");

    private final String label;
    private final String cssClass;

    WatchStatus(String label, String cssClass) {
        this.label = label;
        this.cssClass = cssClass;
    }

    public String getLabel() {
        return label;
    }

    public String getCssClass() {
        return cssClass;
    }

    /** Verb used in the activity feed, e.g. "Completed Inception". */
    public String getVerb() {
        return switch (this) {
            case WATCHING -> "Started watching";
            case COMPLETED -> "Completed";
            case ON_HOLD -> "Put on hold";
            case DROPPED -> "Dropped";
            case PLAN_TO_WATCH -> "Plans to watch";
        };
    }
}
