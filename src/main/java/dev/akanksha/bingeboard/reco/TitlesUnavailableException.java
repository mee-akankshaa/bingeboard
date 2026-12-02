package dev.akanksha.bingeboard.reco;

/** Titles remain to recommend, but none of their cards could be fetched (TMDB down or rate-limited). */
public class TitlesUnavailableException extends RuntimeException {

    public TitlesUnavailableException() {
        super("No cards could be fetched for the remaining titles");
    }
}
