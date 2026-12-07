package ru.it_spectrum.ai.redmine.mcp.tools;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import ru.it_spectrum.ai.redmine.mcp.TestRedmineMcpProperties;
import ru.it_spectrum.ai.redmine.mcp.client.RedmineClient;
import ru.it_spectrum.ai.redmine.mcp.client.RedmineClient.SearchWithIssueSummaries;
import ru.it_spectrum.ai.redmine.mcp.client.model.IdName;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineIssue;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineIssueSummary;
import ru.it_spectrum.ai.redmine.mcp.client.model.RedmineUser;
import ru.it_spectrum.ai.redmine.mcp.compression.HistoryCompression;
import ru.it_spectrum.ai.redmine.mcp.compression.ResponseCompressor;
import ru.it_spectrum.ai.redmine.mcp.config.JsonConfig;
import ru.it_spectrum.ai.redmine.mcp.service.AttachmentService;
import ru.it_spectrum.ai.redmine.mcp.service.IssueService;
import ru.it_spectrum.ai.redmine.mcp.service.RelatedRefBuilder;
import ru.it_spectrum.ai.redmine.mcp.service.compression.TestCompression;
import ru.it_spectrum.ai.redmine.mcp.focus.IssueFocus;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class IssueToolsTest {

    @Mock
    private RedmineClient client;

    private IssueTools tools;

    @BeforeEach
    void setUp() {
        var properties = TestRedmineMcpProperties.defaults();
        var attachmentService = mock(AttachmentService.class);
        var relatedRefBuilder = new RelatedRefBuilder(client, properties);
        var mapper = new JsonConfig().redmineMcpObjectMapper();
        var issueService = new IssueService(client, attachmentService, relatedRefBuilder,
                new HistoryCompression(new ResponseCompressor(mapper), mapper, properties), properties);
        tools = new IssueTools(issueService, properties,
                new IssueFocus(),
                TestCompression.issueCompression(properties));
    }

    @Test
    void shouldListWatcherIdsAndNames() {
        when(client.getIssueWatchers(123)).thenReturn(List.of(new IdName(5, "Watcher")));

        assertThat(ToolJsonTestSupport.stringify(tools.listIssueWatchers(123)))
                .isEqualTo("{\"items\":[{\"id\":5,\"name\":\"Watcher\"}]}");
        verify(client, never()).getIssue(123);
    }

    @Test
    void shouldReturnEmptyListWhenIssueHasNoWatchers() {
        when(client.getIssueWatchers(123)).thenReturn(List.of());

        assertThat(ToolJsonTestSupport.stringify(tools.listIssueWatchers(123))).isEqualTo("{\"items\":[]}");
    }

    @Test
    void shouldReportUnavailableWatcherList() {
        when(client.getIssueWatchers(123)).thenReturn(null);

        assertThatThrownBy(() -> tools.listIssueWatchers(123)).hasMessageContaining("View watchers list permission");
    }

    // --- getMyIssues ---

    @Test
    void shouldReturnMyIssues() {
        var user = new RedmineUser(42, "jdoe", "John", "Doe",
                null, null, null, null, null, null, null);
        when(client.getCurrentUser()).thenReturn(user);

        var issues = List.of(
                summary(101, "Fix login bug", "In Progress", "my-project"),
                summary(102, "Update docs", "New", "my-project")
        );
        when(client.listIssues(null, null, null, 42, null, null, null, 0, 25))
                .thenReturn(new RedmineIssueSummary.Page(issues, 2, 0, 25));

        var result = ToolJsonTestSupport.stringify(tools.getMyIssues(null, null, null, null, null));

        assertThat(result).contains("\"user\"");
        assertThat(result).contains("\"login\":\"jdoe\"");
        assertThat(result).contains("\"name\":\"John Doe\"");
        assertThat(result).contains("\"totalCount\":2");
        assertThat(result).contains("\"id\":101");
        assertThat(result).contains("Fix login bug");
        assertThat(result).contains("\"id\":102");
        assertThat(result).contains("Update docs");
    }

    @Test
    void shouldReturnMyIssuesFilteredByProject() {
        var user = new RedmineUser(42, "jdoe", "John", "Doe",
                null, null, null, null, null, null, null);
        when(client.getCurrentUser()).thenReturn(user);

        var issues = List.of(summary(201, "Deploy service", "New", "backend"));
        when(client.listIssues("backend", "open", null, 42, null, null, "updated_on:desc", 0, 10))
                .thenReturn(new RedmineIssueSummary.Page(issues, 1, 0, 10));

        var result = ToolJsonTestSupport.stringify(tools.getMyIssues("backend", "open", "updated_on:desc", 10, 0));

        assertThat(result).contains("\"name\":\"John Doe\"");
        assertThat(result).contains("\"totalCount\":1");
        assertThat(result).contains("\"id\":201");
        assertThat(result).contains("Deploy service");
    }

    @Test
    void shouldReturnEmptyMyIssues() {
        var user = new RedmineUser(42, "jdoe", "John", "Doe",
                null, null, null, null, null, null, null);
        when(client.getCurrentUser()).thenReturn(user);
        when(client.listIssues(null, null, null, 42, null, null, null, 0, 25))
                .thenReturn(new RedmineIssueSummary.Page(List.of(), 0, 0, 25));

        var result = ToolJsonTestSupport.stringify(tools.getMyIssues(null, null, null, null, null));

        assertThat(result).contains("\"totalCount\":0");
    }

    @Test
    void shouldHandleCurrentUserNotAvailable() {
        when(client.getCurrentUser()).thenReturn(null);

        assertThatThrownBy(() -> tools.getMyIssues(null, null, null, null, null))
                .hasMessageContaining("current user unavailable");
    }

    // --- listIssues with queryId ---

    @Test
    void shouldListIssuesWithQueryId() {
        var issues = List.of(summary(301, "Filtered issue", "Open", "test-project"));
        when(client.listIssues(null, null, null, null, null, null, null, 7, Map.of(), 0, 25))
                .thenReturn(new RedmineIssueSummary.Page(issues, 1, 0, 25));

        var result = ToolJsonTestSupport.stringify(tools.listIssues(null, null, null, null, null, null, 7, null, null, null));

        assertThat(result).contains("\"id\":301");
        assertThat(result).contains("Filtered issue");
    }

    @Test
    void shouldListIssuesWithCustomFieldFilters() {
        var issues = List.of(summary(302, "RTK issue", "Open", "test-project"));
        when(client.listIssues(null, null, null, null, null, null, null, null,
                Map.of("cf_10", "rtk", "cf_3", "502167"), 0, 25))
                .thenReturn(new RedmineIssueSummary.Page(issues, 1, 0, 25));

        var result = ToolJsonTestSupport.stringify(tools.listIssues(null, null, null, null, null, null,
                null, "cf_10=rtk&cf_3=502167", null, null, null));

        assertThat(result).contains("\"id\":302");
        assertThat(result).contains("RTK issue");
    }

    @Test
    void shouldRejectInvalidCustomFieldFilters() {
        assertThatThrownBy(() -> tools.listIssues(null, null, null, null, null, null,
                null, "applications=rtk", null, null, null))
                .hasMessageContaining("Invalid custom field key");
    }

    // --- getIssue ---

    @Test
    void shouldDisplayChildrenInGetIssue() {
        var children = List.of(
                new RedmineIssue.Child(501, new IdName(1, "Bug"), "Fix null pointer"),
                new RedmineIssue.Child(502, new IdName(2, "Task"), "Write tests")
        );
        var issue = new RedmineIssue(
                100,
                new IdName(1, "my-project"),
                new IdName(1, "Bug"),
                new IdName(1, "Open"),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                "Parent issue", "Some description",
                null, null, 0,
                null, null, false,
                "2025-01-01T00:00:00Z", "2025-01-02T00:00:00Z",
                null, null, null, null, children
        );
        when(client.getIssue(100)).thenReturn(issue);
        when(client.getIssueSummariesByIds(List.of(501, 502))).thenReturn(List.of(
                summary(501, "Fix null pointer", "Open", "my-project"),
                summary(502, "Write tests", "Open", "my-project")));

        var result = ToolJsonTestSupport.stringify(tools.getIssue(100));

        assertThat(result).contains("\"id\":100");
        assertThat(result).contains("Parent issue");
        assertThat(result).contains("\"related\"");
        assertThat(result).contains("\"issueId\":501");
        assertThat(result).contains("Fix null pointer");
        assertThat(result).contains("\"issueId\":502");
        assertThat(result).contains("Write tests");
        assertThat(result).contains("\"role\":\"child\"");
    }

    @Test
    void shouldDisplayChangesetsInGetIssue() {
        var changesets = List.of(
                new RedmineIssue.Changeset(
                        "be561082833c6d4fbeba95228a253298a1cfa874",
                        new IdName(56, "Igor Olvovsky"),
                        "#4183. Текущие версии snapshot",
                        "2026-03-06T13:06:16Z")
        );
        var issue = new RedmineIssue(
                4183,
                new IdName(1, "my-project"),
                new IdName(1, "Bug"),
                new IdName(1, "Open"),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                "Incident with changesets", "Some description",
                null, null, 0,
                null, null, false,
                "2026-03-01T00:00:00Z", "2026-03-02T00:00:00Z",
                null, null, null, null, null, changesets
        );
        when(client.getIssue(4183)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssue(4183));

        assertThat(result).contains("\"changesets\"");
        assertThat(result).contains("be561082833c6d4fbeba95228a253298a1cfa874");
        assertThat(result).contains("Igor Olvovsky");
        assertThat(result).contains("#4183. Текущие версии snapshot");
        assertThat(result).contains("\"committedOn\":\"2026-03-06T13:06:16Z\"");
        assertThat(result).contains("\"source\":\"redmine\"");
    }

    @Test
    void shouldApplyImplementationFocusInGetIssue() throws Exception {
        var changesets = List.of(
                new RedmineIssue.Changeset(
                        "be561082833c6d4fbeba95228a253298a1cfa874",
                        new IdName(56, "Igor Olvovsky"),
                        "#4183. Commit subject\nLong body",
                        "2026-03-06T13:06:16Z")
        );
        var journals = List.of(
                new RedmineIssue.Journal(
                        1001,
                        new IdName(56, "Igor Olvovsky"),
                        "Important review note",
                        "2026-05-15T14:05:42Z",
                        List.of(new RedmineIssue.Detail("attr", "status_id", "1", "2"))),
                new RedmineIssue.Journal(
                        1002,
                        new IdName(56, "Igor Olvovsky"),
                        "",
                        "2026-05-15T15:05:42Z",
                        List.of(new RedmineIssue.Detail("attachment", "10", null, "file.txt")))
        );
        var issue = new RedmineIssue(
                4183,
                new IdName(1, "my-project"),
                new IdName(1, "Bug"),
                new IdName(1, "Open"),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                "Incident with changesets", "Some description",
                null, null, 0,
                null, null, false,
                "2026-03-01T00:00:00Z", "2026-03-02T00:00:00Z",
                null, null, journals, null, null, changesets
        );
        when(client.getIssue(4183)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssue(4183, "implementation"));
        var json = ToolJsonTestSupport.parse(result);

        var changeset = json.get("changesets").get(0);
        assertThat(changeset.get("revision").asText()).isEqualTo("be561082833c6d4fbeba95228a253298a1cfa874");
        assertThat(changeset.has("comments")).isFalse();
        assertThat(changeset.has("user")).isFalse();
        assertThat(changeset.has("committedOn")).isFalse();
        assertThat(changeset.has("source")).isFalse();
        assertThat(json.get("journals")).hasSize(1);
        assertThat(json.get("journals").get(0).get("notes").asText()).isEqualTo("Important review note");
        assertThat(json.get("journals").get(0).has("details")).isFalse();
        assertThat(result).contains("implementation focus kept all 1 changeset revisions");
    }

    @Test
    void shouldExtractCommitReferencesFromJournalNotes() {
        var journals = List.of(
                new RedmineIssue.Journal(
                        1001,
                        new IdName(2, "Аноним"),
                        "Commit referenced this issue: @4a900e11@\n\n"
                                + "http://asvgit.example.com:3000/SPEKTR/sskv-jws/commit/"
                                + "4a900e11f6cacbc4b92b1662f73e3d263d5e5d9b\n\n"
                                + "> #4412. Общие функции. Обнови формат сведений ЕГРЮЛ",
                        "2026-05-15T14:05:42Z",
                        List.of())
        );
        var issue = new RedmineIssue(
                4412,
                new IdName(1, "my-project"),
                new IdName(1, "Bug"),
                new IdName(1, "Open"),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                "Issue with commit comment", "desc",
                null, null, 0,
                null, null, false,
                "2026-05-15T00:00:00Z", "2026-05-15T14:05:42Z",
                null, null, journals, null, null, null
        );
        when(client.getIssue(4412)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssue(4412));

        assertThat(result).contains("\"changesets\"");
        assertThat(result).contains("\"revision\":\"4a900e11f6cacbc4b92b1662f73e3d263d5e5d9b\"");
        assertThat(result).contains("\"source\":\"comment_reference\"");
    }

    @Test
    void shouldDeduplicateCommentReferencesAgainstRedmineChangesets() {
        var changesets = List.of(
                new RedmineIssue.Changeset(
                        "4a900e11f6cacbc4b92b1662f73e3d263d5e5d9b",
                        new IdName(56, "Igor Olvovsky"),
                        "Real commit",
                        "2026-05-15T14:00:00Z")
        );
        var journals = List.of(
                new RedmineIssue.Journal(
                        1001,
                        new IdName(2, "Аноним"),
                        "Commit referenced this issue: @4a900e11@\n\n"
                                + "http://asvgit.example.com:3000/SPEKTR/sskv-jws/commit/"
                                + "4a900e11f6cacbc4b92b1662f73e3d263d5e5d9b",
                        "2026-05-15T14:05:42Z",
                        List.of())
        );
        var issue = new RedmineIssue(
                4412,
                new IdName(1, "p"), new IdName(1, "Bug"), new IdName(1, "Open"),
                new IdName(2, "Normal"), new IdName(42, "John"), new IdName(42, "John"),
                null, null, null,
                "subj", "desc",
                null, null, 0,
                null, null, false,
                "2026-05-15T00:00:00Z", "2026-05-15T14:05:42Z",
                null, null, journals, null, null, changesets
        );
        when(client.getIssue(4412)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssue(4412));

        int redmineSourceCount = countOccurrences(result, "\"source\":\"redmine\"");
        int commentSourceCount = countOccurrences(result, "\"source\":\"comment_reference\"");
        assertThat(redmineSourceCount).isEqualTo(1);
        assertThat(commentSourceCount).isZero();
    }

    private static int countOccurrences(String haystack, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = haystack.indexOf(needle, idx)) != -1) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    @Test
    void shouldFormatCustomFieldsInGetIssue() {
        var issue = new RedmineIssue(
                101,
                new IdName(1, "my-project"),
                new IdName(1, "Bug"),
                new IdName(1, "Open"),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                "Issue with custom fields", "Some description",
                null, null, 0,
                null, null, false,
                "2025-01-01T00:00:00Z", "2025-01-02T00:00:00Z",
                List.of(
                        new RedmineIssue.CustomField(3, "# в системе заказчика", false, "502167"),
                        new RedmineIssue.CustomField(10, "applications", true, List.of("rtk", "sskv")),
                        new RedmineIssue.CustomField(16, "Решена в версии", false, "")
                ),
                null, null, null, null
        );
        when(client.getIssue(101)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssue(101));

        assertThat(result).contains("# в системе заказчика");
        assertThat(result).contains("502167");
        assertThat(result).contains("applications");
        assertThat(result).contains("rtk");
        assertThat(result).contains("sskv");
        assertThat(result).contains("Решена в версии");
    }

    @Test
    void shouldNotDisplaySubtasksSectionWhenNoChildren() {
        var issue = issue(200, "No children issue", "Open", "my-project");
        when(client.getIssue(200)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssue(200));

        assertThat(result).contains("\"id\":200");
        assertThat(result).contains("No children issue");
    }

    @Test
    void shouldResolveRelatedContextWithParentReadAndOneBatchedLookup() {
        var issue = treeIssue(100, "Main", "Open", "my-project", new IdName(10, "Parent"),
                List.of(), List.of(new RedmineIssue.Relation(7, 200, 100, "blocks", null)));
        var parent = treeIssue(10, "Parent", "Open", "my-project", null, List.of(
                new RedmineIssue.Child(100, new IdName(1, "Task"), "Main"),
                new RedmineIssue.Child(101, new IdName(1, "Task"), "Sibling")), List.of());
        when(client.getIssue(100)).thenReturn(issue);
        when(client.getIssueWithChildren(10)).thenReturn(parent);
        // #300 is not visible to the API key: /issues.json simply omits it.
        when(client.getIssueSummariesByIds(List.of(101, 200))).thenReturn(List.of(
                summary(101, "Sibling", "Open", "my-project"),
                summary(200, "Blocker", "Closed", "my-project")));

        var result = ToolJsonTestSupport.stringify(tools.getIssue(100));

        assertThat(result).contains("\"issueId\":10", "\"role\":\"parent\"");
        assertThat(result).contains("\"issueId\":101", "\"role\":\"sibling\"");
        assertThat(result).contains("\"issueId\":200", "\"relationType\":\"blocked_by\"", "Blocker");
        verify(client, never()).getIssue(10);
        verify(client, never()).getIssue(101);
        verify(client, never()).getIssue(200);
    }

    @Test
    void shouldSkipRelatedLookupsWhenFocusDropsRelatedContext() {
        var issue = treeIssue(100, "Main", "Open", "my-project", new IdName(10, "Parent"),
                List.of(new RedmineIssue.Child(501, new IdName(1, "Task"), "Child")),
                List.of(new RedmineIssue.Relation(7, 100, 200, "relates", null)));
        when(client.getIssue(100)).thenReturn(issue);

        var timeline = ToolJsonTestSupport.stringify(tools.getIssue(100, "timeline"));
        var changesets = ToolJsonTestSupport.stringify(tools.getIssue(100, "changesets"));

        assertThat(timeline).doesNotContain("\"related\"");
        assertThat(changesets).doesNotContain("\"related\"");
        verify(client, never()).getIssueWithChildren(10);
        verify(client, never()).getIssueSummariesByIds(anyCollection());
    }

    @Test
    void shouldHandleIssueNotFound() {
        when(client.getIssue(999)).thenReturn(null);

        assertThatThrownBy(() -> tools.getIssue(999))
                .hasMessageContaining("Issue #999 not found");
    }

    // --- getIssueJournal ---

    @Test
    void shouldReturnFullIssueJournal() {
        var issue = new RedmineIssue(
                4183,
                new IdName(1, "my-project"),
                new IdName(1, "Bug"),
                new IdName(1, "Open"),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                "Issue with journals", "desc",
                null, null, 0,
                null, null, false,
                "2026-05-15T00:00:00Z", "2026-05-15T15:05:42Z",
                null, null,
                List.of(
                        new RedmineIssue.Journal(
                                1001,
                                new IdName(56, "Igor Olvovsky"),
                                "Full note text that must not be compressed",
                                "2026-05-15T14:05:42Z",
                                List.of(new RedmineIssue.Detail("attr", "status_id", "1", "2"))),
                        new RedmineIssue.Journal(
                                1002,
                                new IdName(56, "Igor Olvovsky"),
                                "Other note",
                                "2026-05-15T15:05:42Z",
                                List.of())
                ),
                null, null
        );
        when(client.getIssue(4183)).thenReturn(issue);

        var result = ToolJsonTestSupport.stringify(tools.getIssueJournal(4183, 1001));

        assertThat(result).contains("\"id\":1001");
        assertThat(result).contains("\"name\":\"Igor Olvovsky\"");
        assertThat(result).contains("Full note text that must not be compressed");
        assertThat(result).contains("\"details\"");
        assertThat(result).contains("\"oldValue\":\"1\"");
        assertThat(result).contains("\"newValue\":\"2\"");
    }

    @Test
    void shouldHandleIssueJournalNotFound() {
        var issue = issue(4183, "Issue with no matching journal", "Open", "my-project");
        when(client.getIssue(4183)).thenReturn(issue);

        assertThatThrownBy(() -> tools.getIssueJournal(4183, 9999))
                .hasMessageContaining("Journal #9999 not found in issue #4183");
    }

    // --- searchIssues ---

    @Test
    void shouldSearchIssues() {
        var issues = List.of(summary(101, "Login bug", "Open", "backend"));
        when(client.searchIssues("login", null, 0, 25))
                .thenReturn(new SearchWithIssueSummaries(issues, 1, 0, 25));

        var result = ToolJsonTestSupport.stringify(tools.searchIssues("login", null, null, null));

        assertThat(result).contains("\"totalCount\":1");
        assertThat(result).contains("\"id\":101");
        assertThat(result).contains("Login bug");
    }

    @Test
    void shouldSearchIssuesInProject() {
        var issues = List.of(summary(201, "Deploy failure", "New", "infra"));
        when(client.searchIssues("deploy", "infra", 0, 10))
                .thenReturn(new SearchWithIssueSummaries(issues, 1, 0, 10));

        var result = ToolJsonTestSupport.stringify(tools.searchIssues("deploy", "infra", 10, 0));

        assertThat(result).contains("\"id\":201");
        assertThat(result).contains("Deploy failure");
    }

    // --- helpers ---

    private static RedmineIssue issue(int id, String subject, String status, String project) {
        return new RedmineIssue(
                id,
                new IdName(1, project),
                new IdName(1, "Bug"),
                new IdName(1, status),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                null, null, null,
                subject, null,
                null, null, 0,
                null, null, false,
                "2025-01-01T00:00:00Z", "2025-01-02T00:00:00Z",
                null, null, null, null, null
        );
    }

    private static RedmineIssueSummary summary(int id, String subject, String status, String project) {
        return RedmineIssueSummary.fromIssue(issue(id, subject, status, project));
    }

    private static RedmineIssue treeIssue(int id, String subject, String status, String project,
                                           IdName parent, List<RedmineIssue.Child> children,
                                           List<RedmineIssue.Relation> relations) {
        return new RedmineIssue(
                id,
                new IdName(1, project),
                new IdName(1, "Task"),
                new IdName(1, status),
                new IdName(2, "Normal"),
                new IdName(42, "John Doe"),
                new IdName(42, "John Doe"),
                parent, null, null,
                subject, null,
                null, null, 0,
                null, null, false,
                "2025-01-01T00:00:00Z", "2025-01-02T00:00:00Z",
                null, null, null, relations, children
        );
    }

}
