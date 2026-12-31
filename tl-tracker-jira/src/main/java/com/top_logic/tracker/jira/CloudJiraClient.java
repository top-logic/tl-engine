/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.FileUpload;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.jira.cloud.client.ApiClient;
import com.top_logic.tracker.jira.cloud.client.ApiException;
import com.top_logic.tracker.jira.cloud.client.api.IssueAttachmentsApi;
import com.top_logic.tracker.jira.cloud.client.api.IssueCommentsApi;
import com.top_logic.tracker.jira.cloud.client.api.IssueSearchApi;
import com.top_logic.tracker.jira.cloud.client.api.IssuesApi;
import com.top_logic.tracker.jira.cloud.client.api.MyselfApi;
import com.top_logic.tracker.jira.cloud.client.api.ProjectsApi;
import com.top_logic.tracker.jira.cloud.client.model.Attachment;
import com.top_logic.tracker.jira.cloud.client.model.Comment;
import com.top_logic.tracker.jira.cloud.client.model.IssueBean;
import com.top_logic.tracker.jira.cloud.client.model.IssueTransition;
import com.top_logic.tracker.jira.cloud.client.model.IssueTypeDetails;
import com.top_logic.tracker.jira.cloud.client.model.IssueUpdateDetails;
import com.top_logic.tracker.jira.cloud.client.model.PageBeanProject;
import com.top_logic.tracker.jira.cloud.client.model.Project;
import com.top_logic.tracker.jira.cloud.client.model.SearchAndReconcileRequestBean;
import com.top_logic.tracker.jira.cloud.client.model.SearchAndReconcileResults;
import com.top_logic.tracker.jira.cloud.client.model.StatusCategory;
import com.top_logic.tracker.jira.cloud.client.model.StatusDetails;
import com.top_logic.tracker.jira.cloud.client.model.UserDetails;

/**
 * The API of {@link JiraEdition#CLOUD}: version 3 of the REST API.
 *
 * <p>
 * Descriptions and comments are in the Atlassian Document Format, see {@link AdfMarkdown}. A user is
 * named by the display name; there are no user names.
 * </p>
 */
final class CloudJiraClient extends JiraClient {

	private final Duration _timeout;

	private final MyselfApi _myself;

	private final ProjectsApi _projects;

	private final IssueSearchApi _search;

	private final IssuesApi _issues;

	private final IssueCommentsApi _comments;

	private final IssueAttachmentsApi _attachments;

	/**
	 * Creates a {@link CloudJiraClient}; it does not contact the server.
	 */
	CloudJiraClient(TrackerConnectionSettings settings, Duration timeout) {
		super(settings);
		_timeout = timeout;
		ApiClient client = client();
		client.setRequestInterceptor(this::prepare);
		_myself = new MyselfApi(client);
		_projects = new ProjectsApi(client);
		_search = new IssueSearchApi(client);
		_issues = new IssuesApi(client);
		_comments = new IssueCommentsApi(client);
		_attachments = new IssueAttachmentsApi(client);
	}

	private ApiClient client() {
		String url = url();
		ApiClient result = new ApiClient(httpClient(_timeout), ApiClient.createDefaultObjectMapper(),
			url.substring(0, url.length() - 1));
		result.setReadTimeout(_timeout);
		return result;
	}

	@Override
	protected RequestFailure failure(Exception ex) {
		if (ex instanceof ApiException api) {
			return failure(api.getCode(), api.getResponseBody(), api.getResponseHeaders(), api.getCause());
		}
		return null;
	}

	@Override
	String myself() throws RequestFailure {
		return call(() -> _myself.getCurrentUser(null)).getDisplayName();
	}

	/**
	 * Only Jira Cloud has version 3 of the REST API.
	 */
	@Override
	boolean isCloud() {
		return true;
	}

	@Override
	List<String> projectKeys() throws RequestFailure {
		List<String> result = new ArrayList<>();
		while (true) {
			Long start = Long.valueOf(result.size());
			PageBeanProject page = call(() -> _projects.searchProjects(start, null, null, null, null, null, null, null,
				null, null, null, null, null, null));
			List<Project> projects = page.getValues();
			if (projects != null) {
				projects.forEach(project -> result.add(project.getKey()));
			}
			if (projects == null || projects.isEmpty() || Boolean.TRUE.equals(page.getIsLast())) {
				return result;
			}
		}
	}

	@Override
	List<IssueType> issueTypes(String projectKey) throws RequestFailure {
		List<IssueTypeDetails> types = call(() -> _projects.getProject(projectKey, null, null)).getIssueTypes();
		return types == null ? List.of() : types.stream().map(CloudJiraClient::raw).toList();
	}

	private static IssueType raw(IssueTypeDetails type) {
		boolean epic = type.getHierarchyLevel() != null && type.getHierarchyLevel().intValue() != 0;
		return new IssueType(type.getId(), type.getName(), !epic && !Boolean.TRUE.equals(type.getSubtask()));
	}

	/**
	 * The search has no offset, only a token for the next page: the pages to skip are read as well,
	 * without fields.
	 */
	@Override
	List<RawIssue> search(String jql, List<String> fields, int skip, int limit) throws RequestFailure {
		List<RawIssue> result = new ArrayList<>();
		int position = 0;
		String token = null;
		while (true) {
			boolean skipping = position < skip;
			SearchAndReconcileRequestBean request = new SearchAndReconcileRequestBean()
				.jql(jql)
				.fields(skipping ? List.of(JiraIssues.MEMBER_KEY) : fields)
				.maxResults(Integer.valueOf(Math.min(SEARCH_PAGE, skipping ? skip - position : limit - result.size())))
				.nextPageToken(token);
			SearchAndReconcileResults page = call(() -> _search.searchAndReconsileIssuesUsingJqlPost(request));
			List<IssueBean> issues = page.getIssues() == null ? List.of() : page.getIssues();
			if (!skipping) {
				issues.forEach(issue -> result.add(raw(issue)));
			}
			position += issues.size();
			token = page.getNextPageToken();
			if (result.size() >= limit || issues.isEmpty() || token == null || Boolean.TRUE.equals(page.getIsLast())) {
				return result;
			}
		}
	}

	@Override
	RawIssue issue(String key, List<String> fields) throws RequestFailure {
		return raw(call(() -> _issues.getIssue(key, fields, null, null, null, null, null)));
	}

	private static RawIssue raw(IssueBean issue) {
		return new RawIssue(issue.getKey(), issue.getFields() == null ? Map.of() : issue.getFields());
	}

	@Override
	String create(Map<String, Object> fields) throws RequestFailure {
		return call(() -> _issues.createIssue(new IssueUpdateDetails().fields(fields), null, null, null)).getKey();
	}

	@Override
	void edit(String key, Map<String, Object> fields) throws RequestFailure {
		call(() -> _issues.editIssue(key, new IssueUpdateDetails().fields(fields), null, null, null, null, null));
	}

	@Override
	List<RawComment> comments(String key, int skip, int limit) throws RequestFailure {
		List<Comment> comments = call(() -> _comments.getComments(key, Long.valueOf(skip), Integer.valueOf(limit),
			ORDER_CREATED, null)).getComments();
		return comments == null ? List.of() : comments.stream().map(this::raw).toList();
	}

	@Override
	RawComment comment(String key, String markdown) throws RequestFailure {
		return raw(call(() -> _comments.addComment(key, new Comment().body(richText(markdown)), null)));
	}

	private RawComment raw(Comment comment) {
		UserDetails author = comment.getAuthor();
		return new RawComment(comment.getId(), author == null ? null : author.getDisplayName(), markdown(comment.getBody()),
			instant(comment.getCreated()));
	}

	@Override
	List<RawTransition> transitions(String key) throws RequestFailure {
		List<IssueTransition> transitions =
			call(() -> _issues.getTransitions(key, EXPAND_FIELDS, null, null, null, null)).getTransitions();
		return transitions == null ? List.of() : transitions.stream().map(CloudJiraClient::raw).toList();
	}

	private static RawTransition raw(IssueTransition transition) {
		Map<String, TransitionField> fields = new LinkedHashMap<>();
		if (transition.getFields() != null) {
			transition.getFields().forEach((name, field) -> fields.put(name,
				TransitionField.create(field.getRequired(), field.getHasDefaultValue(), field.getAllowedValues())));
		}
		StatusDetails target = transition.getTo();
		StatusCategory category = target == null ? null : target.getStatusCategory();
		return new RawTransition(transition.getId(), transition.getName(), target == null ? null : target.getName(),
			category == null ? null : category.getKey(), fields);
	}

	@Override
	void transition(String key, String transition, Map<String, Object> fields) throws RequestFailure {
		IssueUpdateDetails change = new IssueUpdateDetails()
			.transition(new IssueTransition().id(transition))
			.fields(fields);
		call(() -> _issues.doTransition(key, change, null, null));
	}

	@Override
	boolean attachmentsEnabled() throws RequestFailure {
		return !Boolean.FALSE.equals(call(() -> _attachments.getAttachmentMeta()).getEnabled());
	}

	/**
	 * @implNote The operation is described without its file, which the {@link FileUpload} adds.
	 */
	@Override
	RawAttachment attach(String key, BinaryData file) throws RequestFailure {
		FileUpload upload = FileUpload.create(ATTACHMENT_FIELD, file);
		ApiClient client = client();
		client.setRequestInterceptor(request -> {
			prepare(request);
			upload.applyTo(request);
		});
		IssueAttachmentsApi attachments = new IssueAttachmentsApi(client);
		List<Attachment> attached = call(() -> attachments.addAttachment(key, NO_CHECK));
		if (attached == null || attached.isEmpty()) {
			return null;
		}
		return new RawAttachment(attached.get(0).getFilename(), attached.get(0).getContent());
	}

	@Override
	String userName(Object user) {
		return text(user, JiraIssues.USER_DISPLAY_NAME);
	}

	@Override
	String markdown(Object richText) {
		return AdfMarkdown.toMarkdown(richText);
	}

	@Override
	Object richText(String markdown) {
		return AdfMarkdown.toAdf(markdown);
	}

}
