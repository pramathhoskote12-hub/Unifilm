package com.unifilm;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Friend requests, picks from friends, and the anime list. No MAL client ID is set
 * in tests, so anime rows are put in through the repository.
 */
@SpringBootTest
@AutoConfigureMockMvc
class FriendsAndAnimeTests {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private UserRepository users;

    @Autowired
    private AnimeEntryRepository animeLists;

    @Test
    void friendRequestFlow() throws Exception {
        MockHttpSession ann = signUp("ann_f");
        MockHttpSession ben = signUp("ben_f");

        mvc.perform(post("/api/friends/request").param("username", "ben_f"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/friends/request").session(ann).param("username", "ann_f"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/friends/request").session(ann).param("username", "no_such_person"))
                .andExpect(status().isNotFound());

        mvc.perform(post("/api/friends/request").session(ann).param("username", "ben_f"))
                .andExpect(jsonPath("$.state").value("outgoing"));

        // Ben sees the request on his Friends page and the badge in the menu.
        mvc.perform(get("/friends").session(ben))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Wants to be your friend")))
                .andExpect(content().string(containsString("drawer-badge")));

        mvc.perform(post("/api/friends/accept").session(ben).param("username", "ann_f"))
                .andExpect(jsonPath("$.state").value("friends"));
        mvc.perform(post("/api/friends/request").session(ann).param("username", "ben_f"))
                .andExpect(jsonPath("$.state").value("friends"));

        mvc.perform(get("/u/ben_f").session(ann))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("data-state=\"friends\"")));

        mvc.perform(post("/api/friends/remove").session(ann).param("username", "ben_f"))
                .andExpect(jsonPath("$.state").value("none"));
        mvc.perform(get("/u/ann_f").session(ben))
                .andExpect(content().string(containsString("data-state=\"none\"")));
    }

    @Test
    void requestingSomeoneWhoAlreadyAskedMakesYouFriends() throws Exception {
        MockHttpSession cat = signUp("cat_f");
        MockHttpSession dan = signUp("dan_f");
        mvc.perform(post("/api/friends/request").session(cat).param("username", "dan_f"));
        mvc.perform(post("/api/friends/request").session(dan).param("username", "cat_f"))
                .andExpect(jsonPath("$.state").value("friends"));
    }

    @Test
    void friendsPicksShowWhatFriendsRatedHighly() throws Exception {
        MockHttpSession eve = signUp("eve_f");
        MockHttpSession fay = signUp("fay_f");

        // Fay loved one movie, disliked another, and loves an anime series.
        addMovie(fay, 550, "Fight Club", 9);
        addMovie(fay, 999001, "Sleepy Sequel", 3);
        User fayUser = users.findByUsernameIgnoreCase("fay_f").orElseThrow();
        AnimeEntry a = new AnimeEntry(fayUser, 52991L);
        a.setTitle("Sousou no Frieren");
        a.setStatus(WatchStatus.COMPLETED);
        a.setScore(10);
        a.setMediaType("tv");
        a.setEpisodes(28);
        animeLists.save(a);

        // Not friends yet: no picks.
        mvc.perform(get("/friends").session(eve))
                .andExpect(content().string(not(containsString("Fight Club"))));

        mvc.perform(post("/api/friends/request").session(eve).param("username", "fay_f"));
        mvc.perform(post("/api/friends/accept").session(fay).param("username", "eve_f"));

        mvc.perform(get("/friends").session(eve))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Fight Club")))
                .andExpect(content().string(containsString("fay_f 9/10")))
                .andExpect(content().string(not(containsString("Sleepy Sequel"))))
                .andExpect(content().string(containsString("Sousou no Frieren")))
                .andExpect(content().string(containsString("TV · 28 eps")));

        // Once Eve lists it herself, it's no longer suggested.
        addMovie(eve, 550, "Fight Club", 8);
        mvc.perform(get("/friends").session(eve))
                .andExpect(content().string(not(containsString("fay_f 9/10"))));

        // Fay's profile shows her anime.
        mvc.perform(get("/u/fay_f").session(eve))
                .andExpect(content().string(containsString("Sousou no Frieren")));
    }

    @Test
    void signalIgnoresLowScoresAndDrops() {
        assertEquals(0, RecommendationService.signal(4, WatchStatus.COMPLETED, false, null));
        assertEquals(0, RecommendationService.signal(9, WatchStatus.DROPPED, false, null));
        assertEquals(0, RecommendationService.signal(null, WatchStatus.COMPLETED, false, Verdict.DISLIKED));
        assertTrue(RecommendationService.signal(10, WatchStatus.COMPLETED, false, null)
                > RecommendationService.signal(7, WatchStatus.COMPLETED, false, null));
        assertTrue(RecommendationService.signal(8, WatchStatus.COMPLETED, true, null)
                > RecommendationService.signal(8, WatchStatus.COMPLETED, false, null));
    }

    @Test
    void animePageWorksWithoutMalClientId() throws Exception {
        MockHttpSession gus = signUp("gus_f");
        mvc.perform(get("/anime")).andExpect(status().isOk())
                .andExpect(content().string(containsString("isn't switched on yet")));
        mvc.perform(get("/anime").session(gus)).andExpect(status().isOk());
        mvc.perform(get("/api/anime/search").param("q", "frieren"))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error").exists());
        mvc.perform(post("/api/anime/save").param("malId", "52991"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/friends")).andExpect(status().is3xxRedirection());
    }

    private void addMovie(MockHttpSession s, long id, String title, int score) throws Exception {
        mvc.perform(post("/api/my-list/add").session(s)
                        .param("movieId", String.valueOf(id)).param("title", title)
                        .param("status", "COMPLETED").param("score", String.valueOf(score)))
                .andExpect(status().isOk());
    }

    private MockHttpSession signUp(String name) throws Exception {
        return (MockHttpSession) mvc.perform(post("/signup")
                        .param("username", name)
                        .param("email", name + "@example.com")
                        .param("password", "longpassword")
                        .param("confirmPassword", "longpassword"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getRequest().getSession();
    }
}
