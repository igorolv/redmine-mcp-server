package ru.it_spectrum.ai.redmine.mcp.api;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Confirmed watcher subscription to an issue.")
public record IssueWatcherResult(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        int issueId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        int userId
) {
}
