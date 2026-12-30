package com.loblaw.authorhistory.client.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ArticleTest {

    @Test
    void prefersTitleOverStoryTitle() {
        assertThat(new Article("title", "story title").displayTitle()).contains("title");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n "})
    void fallsBackToStoryTitleWhenTitleIsBlank(String blank) {
        assertThat(new Article(blank, "story title").displayTitle()).contains("story title");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "\t\n "})
    void isEmptyWhenBothAreBlank(String blank) {
        assertThat(new Article(blank, blank).displayTitle()).isEmpty();
    }
}
