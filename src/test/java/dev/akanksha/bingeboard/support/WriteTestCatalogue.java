package dev.akanksha.bingeboard.support;

import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import dev.akanksha.bingeboard.catalogue.CatalogueCodec;

/** Regenerates src/test/resources/test-catalogue.json from TestCatalogue.small(). */
public final class WriteTestCatalogue {

    public static void main(String[] args) throws Exception {
        try (OutputStream out = Files.newOutputStream(Path.of("src/test/resources/test-catalogue.json"))) {
            CatalogueCodec.write(TestCatalogue.small(), out);
        }
    }
}
