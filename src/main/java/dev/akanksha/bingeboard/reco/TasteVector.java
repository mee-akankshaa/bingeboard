package dev.akanksha.bingeboard.reco;

import java.util.Map;
import java.util.Set;

/**
 * The visitor's taste, worked out from their profile for one request.
 *
 * @param positive unit vector of what they like, or null if nothing is known yet
 * @param negative unit vector of what they rejected, or null
 * @param titleWeights net positive weight per title, used to explain recommendations
 * @param strongest strongest event type per title key (SAVE/PICK beat OPEN/DWELL)
 * @param seen titles the visitor has interacted with in any way
 * @param chips the valid chip keys from the profile
 * @param eventsUsed how many events counted after cleaning
 */
public record TasteVector(float[] positive, float[] negative, Map<String, Double> titleWeights,
        Map<String, EventType> strongest, Set<String> seen, java.util.List<String> chips, int eventsUsed) {
}
