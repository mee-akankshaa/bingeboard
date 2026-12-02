package dev.akanksha.bingeboard.catalogue;

/** The regions and formats the catalogue is built from, with their target sizes. */
public enum Bucket {

    GLOBAL_MOVIES("Global movies", 800),
    INDIAN_MOVIES("Bollywood & Indian films", 500),
    INDIAN_SERIES("Hindi & Indian series", 300),
    SITCOMS("Sitcoms", 250),
    KDRAMA("K-drama", 300),
    ANIME("Anime", 350),
    ASIAN_DRAMA("J, C & Thai dramas", 200),
    GLOBAL_SERIES("Global series", 300);

    private final String label;
    private final int target;

    Bucket(String label, int target) {
        this.label = label;
        this.target = target;
    }

    public String label() {
        return label;
    }

    public int target() {
        return target;
    }
}
