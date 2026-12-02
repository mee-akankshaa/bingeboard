package dev.akanksha.bingeboard.tmdb;

/** What a feed card needs: fetched live from TMDB, never stored. */
public record TitleCard(long id, String type, String title, Integer year, String posterUrl) {

    public String key() {
        return type + ":" + id;
    }
}
