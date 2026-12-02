package dev.akanksha.bingeboard.catalogue;

import java.io.IOException;
import java.io.InputStream;
import java.time.Clock;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

/** Loads the prebuilt catalogue (IDs + vectors only) once at startup. */
@Configuration
public class CatalogueConfig {

    private static final Logger log = LoggerFactory.getLogger(CatalogueConfig.class);

    @Bean
    Catalogue catalogue(ResourceLoader loader, @Value("${bingeboard.catalogue.location}") String location,
            @Value("${bingeboard.catalogue.optional:false}") boolean optional) throws IOException {
        Resource resource = loader.getResource(location);
        if (!resource.exists()) {
            if (optional) {
                log.info("No catalogue at {} yet; starting with an empty one", location);
                return new Catalogue("none", 0, List.of(), List.of());
            }
            throw new IllegalStateException(
                    "Catalogue not found at " + location + ", run the build-catalogue profile");
        }
        try (InputStream in = resource.getInputStream()) {
            Catalogue c = CatalogueCodec.read(in);
            log.info("Catalogue loaded: {} titles, {} chips, model {}", c.titles().size(), c.chips().size(), c.model());
            return c;
        }
    }

    @Bean
    Clock clock() {
        return Clock.systemUTC();
    }
}
