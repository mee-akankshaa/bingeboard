package dev.akanksha.bingeboard.catalogue.build;

import java.util.ArrayList;
import java.util.List;

import dev.akanksha.bingeboard.catalogue.Bucket;
import dev.akanksha.bingeboard.catalogue.ChipKind;

/** Onboarding chips. GENRE and MOOD chips are embedded from these phrases at build time. */
public final class ChipPhrases {

    public record Phrase(String key, String label, ChipKind kind, Bucket bucket, String text) {
    }

    public static final List<Phrase> ALL;

    static {
        List<Phrase> all = new ArrayList<>(List.of(
                genre("thriller", "Thriller", "gripping suspenseful thriller with twists and tension"),
                genre("comedy", "Comedy", "light funny comedy full of jokes and laughs"),
                genre("romance", "Romance", "romantic love story about relationships and falling in love"),
                genre("scifi", "Sci-fi", "science fiction with futuristic technology, space or time travel"),
                genre("horror", "Horror", "scary horror with ghosts, monsters and dread"),
                genre("crime", "Crime", "crime story about detectives, gangsters, police and heists"),
                genre("action", "Action", "high-energy action with fights, chases and explosions"),
                genre("fantasy", "Fantasy", "fantasy world with magic, mythical creatures and quests"),
                genre("drama", "Drama", "serious character-driven drama about family and life"),
                genre("mystery", "Mystery", "whodunit mystery with clues, secrets and investigation"),
                genre("documentary", "Documentary", "true-story documentary about real people and events"),
                genre("family", "Family", "wholesome family entertainment suitable for all ages"),
                mood("feel-good", "Feel-good", "uplifting feel-good story that leaves you happy and warm"),
                mood("dark", "Dark & gritty", "dark gritty morally grey story with violence and corruption"),
                mood("mind-bending", "Mind-bending", "mind-bending puzzle with timelines, twists and big ideas"),
                mood("cozy", "Cozy", "cozy comforting slice-of-life with small-town charm"),
                mood("epic", "Epic", "epic large-scale saga with battles, kingdoms and destiny"),
                mood("romantic", "Romantic", "sweet romantic mood with chemistry and heartfelt moments"),
                mood("funny", "Funny", "laugh-out-loud funny with witty banter and silly situations"),
                mood("emotional", "Emotional", "emotional tearjerker about loss, love and growing up")));
        for (Bucket b : Bucket.values()) {
            all.add(new Phrase(b.name().toLowerCase().replace('_', '-'), b.label(), ChipKind.BUCKET, b, null));
        }
        ALL = List.copyOf(all);
    }

    private ChipPhrases() {
    }

    private static Phrase genre(String key, String label, String text) {
        return new Phrase(key, label, ChipKind.GENRE, null, text);
    }

    private static Phrase mood(String key, String label, String text) {
        return new Phrase(key, label, ChipKind.MOOD, null, text);
    }
}
