package dev.akanksha.bingeboard.web;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import dev.akanksha.bingeboard.catalogue.Catalogue;
import dev.akanksha.bingeboard.support.TestCatalogue;

@TestConfiguration
class WebTestConfig {

    @Bean
    Catalogue catalogue() {
        return TestCatalogue.small();
    }
}
