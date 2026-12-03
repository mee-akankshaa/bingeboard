package dev.akanksha.bingeboard.catalogue.build;

import java.nio.file.Path;
import java.time.Clock;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import dev.akanksha.bingeboard.tmdb.TmdbClient;

/**
 * Runs the catalogue build: {@code ./mvnw spring-boot:run -Dspring-boot.run.profiles=build-catalogue}
 * with TMDB_TOKEN set and a local Ollama serving nomic-embed-text. Re-run to resume after an interruption.
 */
@Component
@Profile("build-catalogue")
@org.springframework.boot.autoconfigure.condition.ConditionalOnProperty(name = "bingeboard.build.run", havingValue = "true", matchIfMissing = true)
class BuildRunner implements CommandLineRunner {

    private final TmdbClient tmdb;
    private final EmbeddingModel embeddings;
    private final String model;
    private final int dimensions;
    private final int maxNewTitles;
    private final boolean throttle;

    BuildRunner(TmdbClient tmdb, EmbeddingModel embeddings,
            @Value("${spring.ai.ollama.embedding.options.model}") String model,
            @Value("${bingeboard.build.dimensions}") int dimensions,
            @Value("${bingeboard.build.throttle:true}") boolean throttle,
            @Value("${bingeboard.build.max-new-titles:0}") int maxNewTitles) {
        this.maxNewTitles = maxNewTitles;
        this.throttle = throttle;
        this.tmdb = tmdb;
        this.embeddings = embeddings;
        this.model = model;
        this.dimensions = dimensions;
    }

    @Override
    public void run(String... args) {
        new CatalogueBuilder(tmdb, embeddings, CatalogueBuilder.defaultTargets(), model, dimensions,
                throttle ? d -> Thread.sleep(d) : d -> { }, Clock.systemUTC(), maxNewTitles)
                .build(Path.of("catalogue-build/partial.json"), Path.of("src/main/resources/catalogue/catalogue.json"));
    }
}
