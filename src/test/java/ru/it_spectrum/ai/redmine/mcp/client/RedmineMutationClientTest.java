package ru.it_spectrum.ai.redmine.mcp.client;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import ru.it_spectrum.ai.redmine.mcp.client.model.IdName;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineCustomFieldValue;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineIssueMutation;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineIssueRelationMutation;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineTimeEntryMutation;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineWikiPageMutation;
import ru.it_spectrum.ai.redmine.mcp.config.JsonConfig;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.ExpectedCount.once;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;
import static org.springframework.http.HttpStatus.CREATED;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.UNPROCESSABLE_CONTENT;
import static org.springframework.test.json.JsonCompareMode.STRICT;

class RedmineMutationClientTest {

    @TempDir
    private Path tempDir;

    private MockRestServiceServer server;
    private RedmineMutationClient client;
    private RedmineClient readClient;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder()
                .baseUrl("http://redmine.test")
                .defaultHeader("Content-Type", "application/json");
        server = MockRestServiceServer.bindTo(builder).build();
        var restClient = builder.build();
        client = new RedmineMutationClient(restClient, new JsonConfig().redmineMcpObjectMapper());
        readClient = new RedmineClient(restClient);
    }

    @Test
    void shouldCreateIssueWithJsonBody() {
        var fields = fields("project", "Subject", "AI_EDIT:\n\nDescription", null, null);
        server.expect(once(), requestTo("http://redmine.test/issues.json"))
                .andExpect(method(POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"issue":{"project_id":"project","subject":"Subject","description":"AI_EDIT:\\n\\nDescription"}}
                        """, STRICT))
                .andRespond(withSuccess(
                        "{\"issue\":{\"id\":123,\"done_ratio\":0,\"is_private\":false}}",
                        MediaType.APPLICATION_JSON));

        var issue = client.createIssue(fields);

        assertThat(issue.id()).isEqualTo(123);
        server.verify();
    }

    @Test
    void shouldUpdateIssueWithNote() {
        var fields = fields(null, null, null, "AI_EDIT:\n\nNote", null);
        server.expect(requestTo("http://redmine.test/issues/123.json"))
                .andExpect(method(PUT))
                .andExpect(content().json("{\"issue\":{\"notes\":\"AI_EDIT:\\n\\nNote\"}}", STRICT))
                .andRespond(withSuccess());

        client.updateIssue(123, fields);

        server.verify();
    }

    @Test
    void shouldCreateIssueRelationWithDelayAndReadStoredDirection() {
        var fields = new RedmineIssueRelationMutation.Fields(124, "follows", 2);
        server.expect(once(), requestTo("http://redmine.test/issues/123/relations.json"))
                .andExpect(method(POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"relation":{"issue_to_id":124,"relation_type":"follows","delay":2}}
                        """, STRICT))
                .andRespond(withStatus(CREATED).contentType(MediaType.APPLICATION_JSON).body("""
                        {"relation":{"id":17,"issue_id":124,"issue_to_id":123,"relation_type":"precedes","delay":2}}
                        """));

        var relation = client.createIssueRelation(123, fields);

        assertThat(relation.id()).isEqualTo(17);
        assertThat(relation.issueId()).isEqualTo(124);
        assertThat(relation.issueToId()).isEqualTo(123);
        assertThat(relation.relationType()).isEqualTo("precedes");
        assertThat(relation.delay()).isEqualTo(2);
        server.verify();
    }

    @Test
    void shouldOmitUnsetDelayAndExposeRelationValidationError() {
        var fields = new RedmineIssueRelationMutation.Fields(124, "relates", null);
        server.expect(once(), requestTo("http://redmine.test/issues/123/relations.json"))
                .andExpect(method(POST))
                .andExpect(content().json("""
                        {"relation":{"issue_to_id":124,"relation_type":"relates"}}
                        """, STRICT))
                .andRespond(withStatus(UNPROCESSABLE_CONTENT).contentType(MediaType.APPLICATION_JSON)
                        .body("{\"errors\":[\"Related issue is not in the same project\"]}"));

        assertThatThrownBy(() -> client.createIssueRelation(123, fields))
                .isInstanceOf(RedmineMutationException.class)
                .hasMessageContaining("HTTP 422")
                .hasMessageContaining("Related issue is not in the same project");
        server.verify();
    }

    @Test
    void shouldSendWatcherIdAndReadTheWatcherList() {
        server.expect(requestTo("http://redmine.test/issues/123/watchers.json"))
                .andExpect(method(POST))
                .andExpect(content().json("{\"user_id\":5}", STRICT))
                .andRespond(withSuccess());
        server.expect(requestTo("http://redmine.test/issues/123.json?include=watchers"))
                .andRespond(withSuccess("""
                        {"issue":{"id":123,"watchers":[{"id":5,"name":"Watcher"}]}}
                        """, MediaType.APPLICATION_JSON));

        client.addIssueWatcher(123, 5);

        assertThat(readClient.getIssueWatchers(123)).containsExactly(new IdName(5, "Watcher"));
        server.verify();
    }

    @Test
    void shouldCreateTimeEntryWithJsonBody() {
        var fields = new RedmineTimeEntryMutation.Fields(
                null, 123, 1.5, 9, "2026-08-19", "AI_EDIT:\n\nImplementation",
                List.of(new RedmineCustomFieldValue(10, "remote")));
        server.expect(once(), requestTo("http://redmine.test/time_entries.json"))
                .andExpect(method(POST))
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(content().json("""
                        {"time_entry":{"issue_id":123,"hours":1.5,"activity_id":9,
                        "spent_on":"2026-08-19","comments":"AI_EDIT:\\n\\nImplementation",
                        "custom_fields":[{"id":10,"value":"remote"}]}}
                        """, STRICT))
                .andRespond(withSuccess("""
                        {"time_entry":{"id":321,"issue":{"id":123},"hours":1.5,
                        "comments":"AI_EDIT:\\n\\nImplementation","spent_on":"2026-08-19"}}
                        """, MediaType.APPLICATION_JSON));

        var timeEntry = client.createTimeEntry(fields);

        assertThat(timeEntry.id()).isEqualTo(321);
        server.verify();
    }

    @Test
    void shouldCreateWikiPageWithJsonBody() {
        var fields = new RedmineWikiPageMutation.Fields(
                "h1. Runbook", "AI_EDIT:\n\nInitial draft", "Operations", null);
        server.expect(requestTo("http://redmine.test/projects/backend/wiki/Runbook.json"))
                .andExpect(method(PUT))
                .andExpect(content().json("""
                        {"wiki_page":{"text":"h1. Runbook","comments":"AI_EDIT:\\n\\nInitial draft",
                        "parent_title":"Operations"}}
                        """, STRICT))
                .andRespond(withStatus(org.springframework.http.HttpStatus.CREATED));

        client.putWikiPage("backend", "Runbook", fields);

        server.verify();
    }

    @Test
    void shouldUpdateWikiPageWithVersion() {
        var fields = new RedmineWikiPageMutation.Fields("Updated", "AI_EDIT:", null, 3);
        server.expect(requestTo("http://redmine.test/projects/backend/wiki/Runbook.json"))
                .andExpect(method(PUT))
                .andExpect(content().json("""
                        {"wiki_page":{"text":"Updated","comments":"AI_EDIT:","version":3}}
                        """, STRICT))
                .andRespond(withSuccess());

        client.putWikiPage("backend", "Runbook", fields);

        server.verify();
    }

    @Test
    void shouldUploadBinaryAndReturnToken() throws Exception {
        byte[] bytes = {1, 2, 3};
        Path file = tempDir.resolve("report.txt");
        Files.write(file, bytes);
        server.expect(requestTo("http://redmine.test/uploads.json?filename=AI_EDIT__report.txt"))
                .andExpect(method(POST))
                .andExpect(header("Content-Type", "application/octet-stream"))
                .andExpect(content().bytes(bytes))
                .andRespond(withSuccess("{\"upload\":{\"token\":\"123.token\"}}", MediaType.APPLICATION_JSON));

        assertThat(client.upload("AI_EDIT__report.txt", file)).isEqualTo("123.token");
        server.verify();
    }

    @Test
    void shouldExposeRedmineErrorStatusAndBody() {
        server.expect(requestTo("http://redmine.test/issues/123.json"))
                .andRespond(withStatus(FORBIDDEN).body("forbidden by role"));

        assertThatThrownBy(() -> client.updateIssue(123, fields(null, "x", null, null, null)))
                .isInstanceOf(RedmineMutationException.class)
                .hasMessageContaining("HTTP 403")
                .hasMessageContaining("forbidden by role");
    }

    private RedmineIssueMutation.Fields fields(String projectId, String subject, String description,
                                                String notes,
                                                List<RedmineIssueMutation.UploadReference> uploads) {
        return new RedmineIssueMutation.Fields(
                projectId, null, null, null, subject, description,
                null, null, null, null, null, null, null, null, null,
                null, notes, uploads);
    }
}
