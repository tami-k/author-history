package com.loblaw.authorhistory.client.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.json.JsonTest;
import org.springframework.core.io.ClassPathResource;
import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Runs against responses captured from the real API, using the application's own JSON configuration. */
@JsonTest
class PageResponseJsonTest {

    private static final TypeReference<PageResponse<Article>> ARTICLES = new TypeReference<>() {
    };
    private static final TypeReference<PageResponse<ArticleUser>> USERS = new TypeReference<>() {
    };

    @Autowired
    JsonMapper json;

    @Test
    void readsPagingFieldsAndBothTitleFields() throws IOException {
        PageResponse<Article> response = read("articles-coloneltcb-page-2.json", ARTICLES);

        assertThat(response.page()).isEqualTo(2);
        assertThat(response.perPage()).isEqualTo(10);
        assertThat(response.total()).isEqualTo(14);
        assertThat(response.totalPages()).isEqualTo(2);
        assertThat(response.data()).hasSize(4);
        assertThat(response.data().getFirst()).isEqualTo(new Article(
                null, "How Uber Used Secret “Greyball” Tool to Deceive Authorities Worldwide"));
        assertThat(response.data().getLast()).isEqualTo(new Article(
                "Hijack of Amazon’s domain service used to reroute web traffic for two hours", null));
    }

    @Test
    void keepsEmptyTitleDistinctFromNull() throws IOException {
        assertThat(read("articles-wisnorcan.json", ARTICLES).data())
                .containsExactlyInAnyOrder(
                        new Article(null, "Switch from Chrome to Firefox"),
                        new Article("", null));
    }

    @Test
    void readsUserWithEmptyAbout() throws IOException {
        assertThat(read("user-empty-about.json", USERS).data())
                .containsExactly(new ArticleUser("guelo", ""));
    }

    @Test
    void readsUnknownUserAsEmptyPage() throws IOException {
        PageResponse<ArticleUser> response = read("user-unknown.json", USERS);

        assertThat(response.totalPages()).isZero();
        assertThat(response.data()).isEmpty();
    }

    /** Defaulting to 0 would make us stop after page 1 and return a partial result as if it were full. */
    @Test
    void rejectsResponseWithoutTotalPages() {
        assertThatThrownBy(() -> json.readValue("""
                {"page": 1, "per_page": 10, "total": 14, "data": []}
                """, ARTICLES)).isInstanceOf(JacksonException.class);
    }

    /** A strict mapper, so this passes because of the DTOs and not because of Spring Boot's lenient default. */
    @Test
    void ignoresUnknownPropertiesWhateverTheMapperSettings() {
        JsonMapper strict = JsonMapper.builder()
                .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                .build();

        PageResponse<Article> articles = strict.readValue("""
                {"page": 1, "per_page": 10, "total": 1, "total_pages": 1, "new_field": {"a": 1},
                 "data": [{"title": "t", "story_title": "s", "new_field": [1]}]}
                """, ARTICLES);
        PageResponse<ArticleUser> users = strict.readValue("""
                {"page": 1, "per_page": 10, "total": 1, "total_pages": 1,
                 "data": [{"username": "u", "about": "a", "new_field": true}]}
                """, USERS);

        assertThat(articles.data()).containsExactly(new Article("t", "s"));
        assertThat(users.data()).containsExactly(new ArticleUser("u", "a"));
    }

    private <T> T read(String fixture, TypeReference<T> type) throws IOException {
        try (var in = new ClassPathResource("hackerrank/" + fixture).getInputStream()) {
            return json.readValue(in, type);
        }
    }
}
