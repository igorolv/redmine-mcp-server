package ru.it_spectrum.ai.redmine.mcp.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Stored relation. Redmine can swap the issues and reverse the relation type.")
@JsonInclude(JsonInclude.Include.NON_NULL)
public record IssueRelationResult(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED)
        int relationId,
        @Schema(description = "Source issue ID of the stored relation.", requiredMode = Schema.RequiredMode.REQUIRED)
        int issueId,
        @Schema(description = "Target issue ID of the stored relation.", requiredMode = Schema.RequiredMode.REQUIRED)
        int issueToId,
        @Schema(description = "Type from the stored source issue to the stored target issue.",
                requiredMode = Schema.RequiredMode.REQUIRED)
        String relationType,
        @Schema(description = "Scheduling delay in working days.",
                requiredMode = Schema.RequiredMode.NOT_REQUIRED, nullable = true)
        Integer delay
) {
}
