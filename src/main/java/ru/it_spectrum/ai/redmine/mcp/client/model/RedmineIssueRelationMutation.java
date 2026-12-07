package ru.it_spectrum.ai.redmine.mcp.client.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

public final class RedmineIssueRelationMutation {

    private RedmineIssueRelationMutation() {
    }

    public record Fields(
            @JsonProperty("issue_to_id") int issueToId,
            @JsonProperty("relation_type") String relationType,
            Integer delay
    ) {
    }

    public record Request(Fields relation) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record CreateResponse(RedmineIssue.Relation relation) {
    }
}
