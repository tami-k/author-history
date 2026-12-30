package com.loblaw.authorhistory.client.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Only the fields we use. {@code about} can be empty upstream, and may contain raw HTML. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ArticleUser(String username, String about) {
}
