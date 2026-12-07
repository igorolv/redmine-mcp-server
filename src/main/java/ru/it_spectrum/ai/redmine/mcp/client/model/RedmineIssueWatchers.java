package ru.it_spectrum.ai.redmine.mcp.client.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record RedmineIssueWatchers(List<IdName> watchers) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Single(RedmineIssueWatchers issue) {
    }

    public record Request(@JsonProperty("user_id") int userId) {
    }
}
