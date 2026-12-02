package dev.akanksha.bingeboard.tmdb;

/** TMDB has no title with this id (it may have been removed). */
public class TitleNotFoundException extends RuntimeException {

    public TitleNotFoundException(String key) {
        super("Title not found: " + key);
    }
}
