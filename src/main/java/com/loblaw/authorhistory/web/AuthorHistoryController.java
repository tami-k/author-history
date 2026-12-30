package com.loblaw.authorhistory.web;

import com.loblaw.authorhistory.service.AuthorHistoryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
class AuthorHistoryController {

    private final AuthorHistoryService authorHistoryService;

    AuthorHistoryController(AuthorHistoryService authorHistoryService) {
        this.authorHistoryService = authorHistoryService;
    }

    @Operation(summary = "Get an author's history", description = """
            Returns the author's about text, if there is one, followed by the titles of all their articles. \
            The result is always complete: if any part cannot be fetched, an error is returned instead.

            **Security:** the strings are returned exactly as they are stored. They can contain HTML, \
            including scripts. Escape or sanitize them before displaying them in a web page.""")
    @ApiResponse(responseCode = "200", description = "The history. Empty if the author is unknown.")
    @ApiResponse(responseCode = "400", description = "The author is blank.", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "500", description = "Unexpected error.", content = @Content(
            mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
            schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "502", description = "The history could not be fetched.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "503", description = "This service is temporarily unavailable.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @ApiResponse(responseCode = "504", description = "The history could not be fetched in time.",
            content = @Content(
                    mediaType = MediaType.APPLICATION_PROBLEM_JSON_VALUE,
                    schema = @Schema(implementation = ProblemDetail.class)))
    @GetMapping(path = "/authors/{author}/history", produces = MediaType.APPLICATION_JSON_VALUE)
    List<String> getAuthorHistory(
            @Parameter(description = "The author's username, not case-sensitive", example = "epaga")
            @PathVariable @NotBlank String author) {
        return authorHistoryService.getAuthorHistory(author);
    }
}
