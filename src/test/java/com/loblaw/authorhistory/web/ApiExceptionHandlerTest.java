package com.loblaw.authorhistory.web;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.loblaw.authorhistory.exception.AuthorHistoryExecutionException;
import com.loblaw.authorhistory.exception.HistoryTimeoutException;
import com.loblaw.authorhistory.exception.HistoryUnavailableException;
import com.loblaw.authorhistory.service.AuthorHistoryService;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;

@WebMvcTest(AuthorHistoryController.class)
class ApiExceptionHandlerTest {

    private static final Throwable SECRET = new RuntimeException("secret-cause");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    AuthorHistoryService authorHistoryService;

    static Stream<Arguments> failures() {
        return Stream.of(
                Arguments.of(new AuthorHistoryExecutionException("secret-message", SECRET), 502,
                        "The history could not be fetched. Try again later."),
                Arguments.of(new HistoryUnavailableException("secret-message", SECRET), 503,
                        "The service is temporarily unavailable. Try again later."),
                Arguments.of(new HistoryTimeoutException("secret-message", SECRET), 504,
                        "The history could not be fetched in time. Try again later."),
                Arguments.of(new IllegalStateException("secret-message", SECRET), 500,
                        "An unexpected error occurred."));
    }

    @ParameterizedTest
    @MethodSource("failures")
    void mapsFailureToProblemDetailWithoutLeakingTheCause(RuntimeException failure, int status, String detail)
            throws Exception {
        given(authorHistoryService.getAuthorHistory("epaga")).willThrow(failure);

        mvc.perform(get("/authors/{author}/history", "epaga"))
                .andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.status").value(status))
                .andExpect(jsonPath("$.detail").value(detail))
                .andExpect(content().string(not(containsString("secret"))));
    }

    @Test
    void explainsBlankAuthor() throws Exception {
        mvc.perform(get("/authors/{author}/history", " "))
                .andExpect(status().isBadRequest())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.detail").value("author must not be blank"));
    }

    static Stream<Arguments> requestsSpringRejects() {
        return Stream.of(
                Arguments.of(post("/authors/epaga/history"), 405),
                Arguments.of(get("/authors/epaga/history").accept(MediaType.TEXT_HTML), 406),
                Arguments.of(get("/authors/epaga/history/"), 404),
                Arguments.of(get("/authors//history"), 404),
                Arguments.of(get("/unknown"), 404));
    }

    @ParameterizedTest
    @MethodSource("requestsSpringRejects")
    void reportsSpringsOwnErrorsAsProblemDetail(RequestBuilder request, int status) throws Exception {
        mvc.perform(request)
                .andExpect(status().is(status))
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON));
    }
}
