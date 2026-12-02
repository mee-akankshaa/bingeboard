package dev.akanksha.bingeboard.catalogue;

/**
 * An onboarding chip. GENRE and MOOD chips carry an embedded phrase vector;
 * BUCKET chips point at a bucket instead.
 */
public record Chip(String key, String label, ChipKind kind, Bucket bucket, float[] vector) {
}
