package com.unifilm;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Runs against an in-memory H2 database (see src/test/resources/application.properties),
 * so it needs no Postgres and no TMDB token.
 */
@SpringBootTest
@AutoConfigureMockMvc
class UnifilmApplicationTests {

    @Autowired
    private MockMvc mvc;

    @Test
    void pagesRender() throws Exception {
        mvc.perform(get("/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("ok"));
        for (String page : new String[]{"/", "/login", "/signup", "/members", "/search?query=x", "/search?genre=53", "/movie/27205"}) {
            mvc.perform(get(page)).andExpect(status().isOk());
        }
    }

    @Test
    void unknownProfileIs404() throws Exception {
        mvc.perform(get("/u/nobody-at-all")).andExpect(status().isNotFound());
    }

    @Test
    void guestsCannotChangeLists() throws Exception {
        mvc.perform(post("/api/my-list/add").param("movieId", "1").param("title", "Test"))
                .andExpect(content().string("login"));
        mvc.perform(post("/api/monthly-pick/vote").param("movieId", "1").param("title", "Test"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void commentsGoIntoTheirPileAndOnlyTheAuthorCanDelete() throws Exception {
        MockHttpSession alice = signUp("alice_c");
        MockHttpSession bob = signUp("bob_c");

        mvc.perform(post("/api/movies/27205/comments").param("verdict", "MIXED").param("text", "Great score, long middle."))
                .andExpect(status().isUnauthorized());

        String body = mvc.perform(post("/api/movies/27205/comments").session(alice)
                        .param("verdict", "MIXED").param("text", "Great score, long middle."))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        String id = body.replaceAll("\\D", "");

        mvc.perform(get("/api/movies/27205/reviews").session(alice))
                .andExpect(jsonPath("$.sections.MIXED[0].review").value("Great score, long middle."))
                .andExpect(jsonPath("$.sections.MIXED[0].mine").value(true))
                .andExpect(jsonPath("$.sections.LIKED").isEmpty());

        mvc.perform(post("/api/comments/" + id + "/delete").session(bob)).andExpect(status().isForbidden());
        mvc.perform(post("/api/comments/" + id + "/delete").session(alice)).andExpect(status().isOk());
        mvc.perform(get("/api/movies/27205/reviews")).andExpect(jsonPath("$.sections.MIXED").isEmpty());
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

    @Test
    void signUpThenVoteForMonthlyPick() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/signup")
                        .param("username", "test_member")
                        .param("email", "test_member@example.com")
                        .param("password", "longpassword")
                        .param("confirmPassword", "longpassword"))
                .andExpect(status().is3xxRedirection())
                .andReturn().getRequest().getSession();

        mvc.perform(post("/api/monthly-pick/vote").session(session)
                        .param("movieId", "27205").param("title", "Inception"))
                .andExpect(status().isOk());

        // Voting again moves the vote instead of adding a second one.
        mvc.perform(post("/api/monthly-pick/vote").session(session)
                        .param("movieId", "157336").param("title", "Interstellar"))
                .andExpect(status().isOk());

        mvc.perform(get("/api/monthly-pick").session(session))
                .andExpect(jsonPath("$.totalVotes").value(1))
                .andExpect(jsonPath("$.top[0].title").value("Interstellar"))
                .andExpect(jsonPath("$.myVote.movieId").value(157336));
    }
}
