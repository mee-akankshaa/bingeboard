package dev.akanksha.bingeboard.catalogue;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.akanksha.bingeboard.support.TestCatalogue;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

class CatalogueCodecTest {

    private static Catalogue roundTrip(Catalogue c) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CatalogueCodec.write(c, out);
        return CatalogueCodec.read(new ByteArrayInputStream(out.toByteArray()));
    }

    @Test
    void roundTripKeepsIdsBucketsRanksAndChips() throws Exception {
        Catalogue original = TestCatalogue.small();
        Catalogue copy = roundTrip(original);

        assertThat(copy.model()).isEqualTo(original.model());
        assertThat(copy.dimensions()).isEqualTo(original.dimensions());
        assertThat(copy.titles()).hasSameSizeAs(original.titles());
        for (int i = 0; i < original.titles().size(); i++) {
            CatalogueTitle a = original.titles().get(i);
            CatalogueTitle b = copy.titles().get(i);
            assertThat(b.key()).isEqualTo(a.key());
            assertThat(b.bucket()).isEqualTo(a.bucket());
            assertThat(b.rank()).isEqualTo(a.rank());
        }
        assertThat(copy.chips()).extracting(Chip::key).containsExactlyElementsOf(
                original.chips().stream().map(Chip::key).toList());
        assertThat(copy.chip("kdrama")).get().extracting(Chip::bucket).isEqualTo(Bucket.KDRAMA);
        assertThat(copy.chip("kdrama").get().vector()).isNull();
    }

    @Test
    void roundTripVectorsWithinFloat16Error() throws Exception {
        Catalogue original = TestCatalogue.small();
        Catalogue copy = roundTrip(original);
        for (int i = 0; i < original.titles().size(); i++) {
            float[] a = VectorMath.normalise(original.titles().get(i).vector());
            float[] b = VectorMath.normalise(copy.titles().get(i).vector());
            for (int d = 0; d < a.length; d++) {
                assertThat(b[d]).isCloseTo(a[d], within(1e-3f));
            }
        }
    }

    @Test
    void writtenJsonHasNoTextFieldsBesidesChipLabels() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        CatalogueCodec.write(TestCatalogue.small(), out);
        JsonNode root = new ObjectMapper().readTree(out.toByteArray());

        assertThat(names(root)).containsExactlyInAnyOrder("model", "dimensions", "builtAt", "titles", "chips");
        for (JsonNode t : root.get("titles")) {
            assertThat(names(t)).containsExactlyInAnyOrder("id", "type", "bucket", "rank", "v");
        }
        for (JsonNode c : root.get("chips")) {
            assertThat(Set.of("key", "label", "kind", "bucket", "v")).containsAll(names(c));
        }
    }

    private static Set<String> names(JsonNode node) {
        Set<String> names = new HashSet<>();
        Iterator<String> it = node.propertyNames().iterator();
        it.forEachRemaining(names::add);
        return names;
    }
}
