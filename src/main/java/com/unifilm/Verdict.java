package com.unifilm;

/**
 * The three discussion sections on a movie page.
 */
public enum Verdict {

    LIKED("Liked it", "💚", "liked"),
    MIXED("Mixed", "🤷", "mixed"),
    DISLIKED("Didn't like it", "👎", "disliked");

    private final String label;
    private final String emoji;
    private final String cssClass;

    Verdict(String label, String emoji, String cssClass) {
        this.label = label;
        this.emoji = emoji;
        this.cssClass = cssClass;
    }

    public String getLabel() {
        return label;
    }

    public String getEmoji() {
        return emoji;
    }

    public String getCssClass() {
        return cssClass;
    }

    /** Suggested section for a 1-10 score: 8-10 liked, 5-7 mixed, 1-4 didn't like. */
    public static Verdict fromScore(Integer score) {
        if (score == null) return null;
        if (score >= 8) return LIKED;
        if (score >= 5) return MIXED;
        return DISLIKED;
    }
}
