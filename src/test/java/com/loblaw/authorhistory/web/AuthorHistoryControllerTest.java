package com.loblaw.authorhistory.web;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.loblaw.authorhistory.service.AuthorHistoryService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(AuthorHistoryController.class)
class AuthorHistoryControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AuthorHistoryService authorHistoryService;

    @Test
    void returnsHistoryAsJsonArrayInServiceOrder() throws Exception {
        given(authorHistoryService.getAuthorHistory("epaga")).willReturn(List.of("about", "second", "first"));

        mvc.perform(get("/authors/{author}/history", "epaga"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        ["about", "second", "first"]
                        """, JsonCompareMode.STRICT));
    }

    @Test
    void returnsEmptyArrayWhenThereIsNoHistory() throws Exception {
        given(authorHistoryService.getAuthorHistory("nobody")).willReturn(List.of());

        mvc.perform(get("/authors/{author}/history", "nobody"))
                .andExpect(status().isOk())
                .andExpect(content().json("[]", JsonCompareMode.STRICT));
    }

    @Test
    void passesDecodedAuthorToService() throws Exception {
        given(authorHistoryService.getAuthorHistory("a&page=2 b")).willReturn(List.of("title"));

        mvc.perform(get("/authors/{author}/history", "a&page=2 b"))
                .andExpect(status().isOk())
                .andExpect(content().json("[\"title\"]", JsonCompareMode.STRICT));
    }

    @Test
    void rejectsBlankAuthorWithoutCallingService() throws Exception {
        mvc.perform(get("/authors/{author}/history", " "))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(authorHistoryService);
    }
}
