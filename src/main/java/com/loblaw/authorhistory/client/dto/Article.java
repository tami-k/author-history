package com.loblaw.authorhistory.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.Optional;
import org.springframework.util.StringUtils;

/** Only the fields we use. Either can be null or empty upstream. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record Article(String title, @JsonProperty("story_title") String storyTitle) {

    /** The title, or the story title if there is no title. Empty if both are null or blank. */
    public Optional<String> displayTitle() {
        return Optional.ofNullable(title)
                .filter(StringUtils::hasText)
                .or(() -> Optional.ofNullable(storyTitle).filter(StringUtils::hasText));
    }
}
