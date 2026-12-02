package dev.akanksha.bingeboard.web;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import dev.akanksha.bingeboard.reco.FeedCard;
import dev.akanksha.bingeboard.reco.FeedPage;
import dev.akanksha.bingeboard.reco.FeedService;
import dev.akanksha.bingeboard.reco.Slot;
import dev.akanksha.bingeboard.reco.TasteSummary;
import dev.akanksha.bingeboard.tmdb.TitleCard;

@WebMvcTest(FeedController.class)
@Import({WebTestConfig.class, ApiExceptionHandler.class})
class FeedControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    FeedService feed;

    @Test
    void feedReturnsCardsAndTaste() throws Exception {
        TitleCard card = new TitleCard(7001, "tv", "Village Diaries", 2020, "https://img/p.jpg");
        when(feed.feed(any(), anyList(), eq(30))).thenReturn(new FeedPage(
                List.of(new FeedCard(card, "tv:7001", Slot.FOR_YOU, "Because you saved Dark")), true,
                new TasteSummary(List.of("Comedy"), List.of("Indian series"))));

        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON).content("""
                {"profile":{"chips":["comedy"],"events":[{"key":"tv:1","type":"SAVE","at":1},
                 {"key":"tv:2","type":"SOMETHING_NEW","at":2}],"country":"IN"},"exclude":[]}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.cards[0].key").value("tv:7001"))
                .andExpect(jsonPath("$.cards[0].title.title").value("Village Diaries"))
                .andExpect(jsonPath("$.cards[0].slot").value("FOR_YOU"))
                .andExpect(jsonPath("$.cards[0].reason").value("Because you saved Dark"))
                .andExpect(jsonPath("$.hasMore").value(true))
                .andExpect(jsonPath("$.taste.likes[0]").value("Comedy"));
    }

    @Test
    void feedWithEmptyBodyUsesEmptyProfile() throws Exception {
        when(feed.feed(any(), anyList(), anyInt())).thenReturn(new FeedPage(List.of(), false, TasteSummary.empty()));
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        verify(feed).feed(any(), eq(List.of()), eq(30));
    }

    @Test
    void feedRejectsSizeOver60() throws Exception {
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON).content("{\"size\":61}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").exists());
        verifyNoInteractions(feed);
    }

    @Test
    void feedRejectsMalformedJson() throws Exception {
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void feedRejectsOversizedBody() throws Exception {
        String big = "{\"exclude\":[" + "\"movie:1\",".repeat(40_000) + "\"movie:2\"]}";
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON).content(big))
                .andExpect(status().isPayloadTooLarge());
        verifyNoInteractions(feed);
    }

    @Test
    void feedRejectsTooManyEvents() throws Exception {
        String events = "{\"key\":\"movie:1\",\"type\":\"OPEN\",\"at\":1},".repeat(1_001);
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON)
                .content("{\"profile\":{\"events\":[" + events.substring(0, events.length() - 1) + "]}}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(feed);
    }

    @Test
    void outageIs503WithRetryMessage() throws Exception {
        when(feed.feed(any(), anyList(), anyInt())).thenThrow(new dev.akanksha.bingeboard.reco.TitlesUnavailableException());
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Titles unavailable, try again"));
    }

    @Test
    void eventWithMissingTimestampDoesNotFailTheRequest() throws Exception {
        when(feed.feed(any(), anyList(), anyInt())).thenReturn(new FeedPage(List.of(), false, TasteSummary.empty()));
        mvc.perform(post("/api/feed").contentType(MediaType.APPLICATION_JSON)
                .content("{\"profile\":{\"events\":[{\"key\":\"movie:100\",\"type\":\"OPEN\"},{\"key\":\"movie:102\",\"type\":\"OPEN\",\"at\":null}]}}"))
                .andExpect(status().isOk());
    }
}
