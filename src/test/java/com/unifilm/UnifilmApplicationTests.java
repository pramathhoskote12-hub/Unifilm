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
        for (String page : new String[]{"/", "/login", "/signup", "/members", "/search?query=x", "/movie/27205"}) {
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
