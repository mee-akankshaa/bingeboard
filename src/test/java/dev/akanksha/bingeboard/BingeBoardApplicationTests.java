package dev.akanksha.bingeboard;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import dev.akanksha.bingeboard.catalogue.Catalogue;

@SpringBootTest(properties = {
        "bingeboard.catalogue.location=classpath:test-catalogue.json",
        "bingeboard.tmdb.token=",
        "bingeboard.warmup.enabled=false" })
class BingeBoardApplicationTests {

    @Autowired
    Catalogue catalogue;

    @Test
    void contextLoadsWithoutGeminiOrTmdbKeys() {
        assertThat(catalogue.titles()).hasSize(24);
    }
}
