package ru.it_spectrum.ai.redmine.mcp.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import ru.it_spectrum.ai.redmine.mcp.api.Issue;
import ru.it_spectrum.ai.redmine.mcp.api.IssuePage;
import ru.it_spectrum.ai.redmine.mcp.api.Journal;
import ru.it_spectrum.ai.redmine.mcp.api.MyIssues;
import ru.it_spectrum.ai.redmine.mcp.api.RefList;
import ru.it_spectrum.ai.redmine.mcp.config.RedmineMcpProperties;
import ru.it_spectrum.ai.redmine.mcp.service.IssueJournalNotFoundException;
import ru.it_spectrum.ai.redmine.mcp.service.IssueNotFoundException;
import ru.it_spectrum.ai.redmine.mcp.service.IssueService;
import ru.it_spectrum.ai.redmine.mcp.service.ResourceUnavailableException;
import ru.it_spectrum.ai.redmine.mcp.compression.IssueCompression;
import ru.it_spectrum.ai.redmine.mcp.focus.IssueFocus;
import ru.it_spectrum.ai.redmine.mcp.focus.ResponseFocus;

import java.util.Map;

@Service
@ConditionalOnProperty(prefix = "redmine-mcp.tools", name = "issue", havingValue = "true", matchIfMissing = true)
public class IssueTools {

    private static final Logger log = LoggerFactory.getLogger(IssueTools.class);

    private final IssueService issueService;
    private final RedmineMcpProperties properties;
    private final IssueFocus issueFocus;
    private final IssueCompression issueCompression;

    public IssueTools(IssueService issueService, RedmineMcpProperties properties,
                      IssueFocus issueFocus, IssueCompression issueCompression) {
        this.issueService = issueService;
        this.properties = properties;
        this.issueFocus = issueFocus;
        this.issueCompression = issueCompression;
    }

    @McpTool(
            description = "Browse issue summaries with structured Redmine filters, saved queries, custom-field filters, " +
            "sorting and pagination. Use searchIssues when only free text is known, or getIssue for one known issue's " +
            "complete context.",
            generateOutputSchema = true,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    public IssuePage listIssues(
            @McpToolParam(description = "Project identifier or numeric ID", required = false) String projectId,
            @McpToolParam(description = "Status filter: open (default), closed, * (all), or a numeric status ID from listStatuses", required = false) String statusId,
            @McpToolParam(description = "Tracker ID (issue type); from listTrackers", required = false) Integer trackerId,
            @McpToolParam(description = "", required = false) Integer assignedToUserId,
            @McpToolParam(description = "Priority ID; from listPriorities", required = false) Integer priorityId,
            @McpToolParam(description = "Version/milestone ID; from listVersions", required = false) Integer versionId,
            @McpToolParam(description = "Saved query ID; from listQueries", required = false) Integer queryId,
            @McpToolParam(description = "Custom field filters in query-string form, e.g. 'cf_10=rtk&cf_3=502167'", required = false) String customFieldFilters,
            @McpToolParam(description = "Sort field and direction, e.g. 'updated_on:desc'", required = false) String sort,
            @McpToolParam(description = "", required = false) Integer limit,
            @McpToolParam(description = "", required = false) Integer offset
    ) {
        log.info("Tool call: listIssues (projectId={}, statusId={}, trackerId={}, assignedToUserId={}, priorityId={}, versionId={}, queryId={}, customFieldFilters={}, sort={}, limit={}, offset={})",
                projectId, statusId, trackerId, assignedToUserId, priorityId, versionId, queryId, customFieldFilters, sort, limit, offset);
        long start = System.nanoTime();
        int actualLimit = limit != null ? limit : properties.pagination().defaultLimit();
        int actualOffset = offset != null ? offset : properties.pagination().defaultOffset();
        Map<String, String> parsedCustomFieldFilters;
        try {
            parsedCustomFieldFilters = issueService.parseCustomFieldFilters(customFieldFilters);
        } catch (IllegalArgumentException e) {
            ToolLogger.failed(log, "listIssues", start, e.getMessage());
            throw e;
        }

        var page = issueService.list(projectId, statusId, trackerId, assignedToUserId,
                priorityId, versionId, queryId, parsedCustomFieldFilters, sort, actualOffset, actualLimit);
        ToolLogger.completed(log, "listIssues", start);
        return page;
    }

    public IssuePage listIssues(String projectId, String statusId, Integer trackerId,
                                Integer assignedToId, Integer priorityId, Integer versionId,
                                Integer queryId, String sort, Integer limit, Integer offset) {
        return listIssues(projectId, statusId, trackerId, assignedToId, priorityId, versionId,
                queryId, null, sort, limit, offset);
    }

    @McpTool(
            description = "Find issue summaries by full-text query, optionally within one project. Use listIssues for " +
            "exact field, saved-query or custom-field filtering, then getIssue to inspect a selected result.",
            generateOutputSchema = true,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    public IssuePage searchIssues(
            @McpToolParam(description = "") String searchQuery,
            @McpToolParam(description = "Project identifier or numeric ID", required = false) String projectId,
            @McpToolParam(description = "", required = false) Integer limit,
            @McpToolParam(description = "", required = false) Integer offset
    ) {
        log.info("Tool call: searchIssues (searchQuery={}, projectId={}, limit={}, offset={})", searchQuery, projectId, limit, offset);
        long start = System.nanoTime();
        int actualLimit = limit != null ? limit : properties.pagination().defaultLimit();
        int actualOffset = offset != null ? offset : properties.pagination().defaultOffset();

        var result = issueService.searchIssues(searchQuery, projectId, actualOffset, actualLimit);
        ToolLogger.completed(log, "searchIssues", start);
        return result;
    }

    @McpTool(
            description = "Browse issues assigned to the currently authenticated API-key user without first resolving " +
            "their user ID. Use getUserWorkload for aggregated workload metrics or listIssues for another assignee.",
            generateOutputSchema = true,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    public MyIssues getMyIssues(
            @McpToolParam(description = "Project identifier or numeric ID", required = false) String projectId,
            @McpToolParam(description = "Status filter: open (default), closed, * (all), or a numeric status ID from listStatuses", required = false) String statusId,
            @McpToolParam(description = "Sort field and direction, e.g. 'updated_on:desc'", required = false) String sort,
            @McpToolParam(description = "", required = false) Integer limit,
            @McpToolParam(description = "", required = false) Integer offset
    ) {
        log.info("Tool call: getMyIssues (projectId={}, statusId={}, sort={}, limit={}, offset={})",
                projectId, statusId, sort, limit, offset);
        long start = System.nanoTime();
        int actualLimit = limit != null ? limit : properties.pagination().defaultLimit();
        int actualOffset = offset != null ? offset : properties.pagination().defaultOffset();

        var maybeResult = issueService.getMyIssues(projectId, statusId, sort, actualOffset, actualLimit);
        if (maybeResult.isEmpty()) {
            var e = new ResourceUnavailableException("current user");
            ToolLogger.failed(log, "getMyIssues", start, e.getMessage());
            throw e;
        }
        ToolLogger.completed(log, "getMyIssues", start);
        return maybeResult.get();
    }

    @McpTool(
            description = "Retrieve complete context for one known issue ID: core and custom fields, subtasks, direct " +
            "relations, journals, attachments and linked changesets, with focus modes controlling compression. Use " +
            "getIssueTree for recursive structure, getIssueJournal for a journal omitted or shortened by compression, " +
            "or getAttachment for file content.",
            generateOutputSchema = true,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    public Issue getIssue(
            @McpToolParam(description = "") int issueId,
            @McpToolParam(description = "Response focus: default, implementation (implementation-relevant text and all changeset revisions), timeline (who-did-what-and-when), changesets (issue identity fields and changesets only), or full (no compression).", required = false) String focus
    ) {
        log.info("Tool call: getIssue (issueId={}, focus={})", issueId, focus);
        long start = System.nanoTime();
        var responseFocus = ResponseFocus.from(focus);
        var maybeIssue = issueService.find(issueId, responseFocus.keepsRelated());
        if (maybeIssue.isEmpty()) {
            var e = new IssueNotFoundException(issueId);
            ToolLogger.failed(log, "getIssue", start, e.getMessage());
            throw e;
        }
        var focused = issueFocus.apply(maybeIssue.get(), responseFocus);
        var compressed = issueCompression.compress(focused);
        ToolLogger.completed(log, "getIssue", start);
        return compressed;
    }

    public Issue getIssue(int issueId) {
        return getIssue(issueId, null);
    }

    @McpTool(
            description = "Find who is subscribed to an issue's updates.",
            generateOutputSchema = true,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    public RefList listIssueWatchers(@McpToolParam(description = "") int issueId) {
        log.info("Tool call: listIssueWatchers (issueId={})", issueId);
        long start = System.nanoTime();
        try {
            var result = RefList.of(issueService.listIssueWatchers(issueId));
            ToolLogger.completed(log, "listIssueWatchers", start);
            return result;
        } catch (RuntimeException e) {
            ToolLogger.failed(log, "listIssueWatchers", start, e.getMessage());
            throw e;
        }
    }

    @McpTool(
            description = "Retrieve one known issue journal entry in full, without response compression. " +
            "Use a journal ID from getIssue or getIssueHistory when exact text is needed.",
            generateOutputSchema = true,
            annotations = @McpTool.McpAnnotations(readOnlyHint = true, destructiveHint = false, idempotentHint = true)
    )
    public Journal getIssueJournal(
            @McpToolParam(description = "") int issueId,
            @McpToolParam(description = "Journal entry ID from getIssue or getIssueHistory") int journalId
    ) {
        log.info("Tool call: getIssueJournal (issueId={}, journalId={})", issueId, journalId);
        long start = System.nanoTime();
        try {
            var journal = issueService.getJournal(issueId, journalId);
            ToolLogger.completed(log, "getIssueJournal", start);
            return journal;
        } catch (IssueNotFoundException | IssueJournalNotFoundException e) {
            ToolLogger.failed(log, "getIssueJournal", start, e.getMessage());
            throw e;
        }
    }

}
