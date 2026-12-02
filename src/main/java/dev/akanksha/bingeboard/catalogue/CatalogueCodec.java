package dev.akanksha.bingeboard.catalogue;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Reads and writes catalogue.json. Vectors are stored as base64 of little-endian
 * float16 values to keep the file small. The file holds no TMDB text.
 */
public final class CatalogueCodec {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private CatalogueCodec() {
    }

    public static Catalogue read(InputStream in) {
        JsonNode root = MAPPER.readTree(in);
        List<CatalogueTitle> titles = new ArrayList<>();
        for (JsonNode t : root.get("titles")) {
            titles.add(new CatalogueTitle(
                    t.get("id").asLong(),
                    t.get("type").asString(),
                    Bucket.valueOf(t.get("bucket").asString()),
                    t.get("rank").asInt(),
                    decode(t.get("v").asString())));
        }
        List<Chip> chips = new ArrayList<>();
        for (JsonNode c : root.get("chips")) {
            chips.add(new Chip(
                    c.get("key").asString(),
                    c.get("label").asString(),
                    ChipKind.valueOf(c.get("kind").asString()),
                    c.hasNonNull("bucket") ? Bucket.valueOf(c.get("bucket").asString()) : null,
                    c.hasNonNull("v") ? decode(c.get("v").asString()) : null));
        }
        return new Catalogue(root.get("model").asString(), root.get("dimensions").asInt(), titles, chips);
    }

    public static void write(Catalogue catalogue, OutputStream out) {
        ObjectNode root = MAPPER.createObjectNode();
        root.put("model", catalogue.model());
        root.put("dimensions", catalogue.dimensions());
        root.put("builtAt", Instant.now().toString());
        ArrayNode titles = root.putArray("titles");
        for (CatalogueTitle t : catalogue.titles()) {
            ObjectNode n = titles.addObject();
            n.put("id", t.id());
            n.put("type", t.type());
            n.put("bucket", t.bucket().name());
            n.put("rank", t.rank());
            n.put("v", encode(t.vector()));
        }
        ArrayNode chips = root.putArray("chips");
        for (Chip c : catalogue.chips()) {
            ObjectNode n = chips.addObject();
            n.put("key", c.key());
            n.put("label", c.label());
            n.put("kind", c.kind().name());
            if (c.bucket() != null) {
                n.put("bucket", c.bucket().name());
            }
            if (c.vector() != null) {
                n.put("v", encode(c.vector()));
            }
        }
        MAPPER.writeValue(out, root);
    }

    public static String encode(float[] v) {
        ByteBuffer buf = ByteBuffer.allocate(v.length * 2).order(ByteOrder.LITTLE_ENDIAN);
        for (float f : v) {
            buf.putShort(Float.floatToFloat16(f));
        }
        return Base64.getEncoder().encodeToString(buf.array());
    }

    public static float[] decode(String s) {
        ByteBuffer buf = ByteBuffer.wrap(Base64.getDecoder().decode(s)).order(ByteOrder.LITTLE_ENDIAN);
        float[] v = new float[buf.remaining() / 2];
        for (int i = 0; i < v.length; i++) {
            v[i] = Float.float16ToFloat(buf.getShort());
        }
        return v;
    }
}
