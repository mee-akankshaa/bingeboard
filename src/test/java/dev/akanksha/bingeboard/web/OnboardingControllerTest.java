package dev.akanksha.bingeboard.web;

import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import dev.akanksha.bingeboard.reco.OnboardingService;

@WebMvcTest(OnboardingController.class)
@Import({WebTestConfig.class, ApiExceptionHandler.class})
class OnboardingControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    OnboardingService onboarding;

    @Test
    void onboardingChipsListed() throws Exception {
        mvc.perform(get("/api/onboarding/chips"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.key=='thriller')].label").value("Thriller"))
                .andExpect(jsonPath("$[?(@.key=='kdrama')].kind").value("BUCKET"))
                .andExpect(jsonPath("$[0].vector").doesNotExist());
    }

    @Test
    void titlesSplitChipParameter() throws Exception {
        when(onboarding.titles(List.of("kdrama", "comedy"))).thenReturn(List.of());
        mvc.perform(get("/api/onboarding/titles").param("chips", "kdrama,comedy")).andExpect(status().isOk());
        verify(onboarding).titles(List.of("kdrama", "comedy"));
    }

    @Test
    void titlesWithoutChips() throws Exception {
        when(onboarding.titles(List.of())).thenReturn(List.of());
        mvc.perform(get("/api/onboarding/titles")).andExpect(status().isOk());
        verify(onboarding).titles(List.of());
    }
}
