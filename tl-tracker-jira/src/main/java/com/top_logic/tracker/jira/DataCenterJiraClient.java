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
import java.util.stream.Collectors;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.FileUpload;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.jira.datacenter.client.ApiClient;
import com.top_logic.tracker.jira.datacenter.client.ApiException;
import com.top_logic.tracker.jira.datacenter.client.api.IssueAttachmentsApi;
import com.top_logic.tracker.jira.datacenter.client.api.IssueCommentsApi;
import com.top_logic.tracker.jira.datacenter.client.api.IssueSearchApi;
import com.top_logic.tracker.jira.datacenter.client.api.IssuesApi;
import com.top_logic.tracker.jira.datacenter.client.api.MyselfApi;
import com.top_logic.tracker.jira.datacenter.client.api.ProjectsApi;
import com.top_logic.tracker.jira.datacenter.client.api.ServerInfoApi;
import com.top_logic.tracker.jira.datacenter.client.model.Attachment;
import com.top_logic.tracker.jira.datacenter.client.model.Comment;
import com.top_logic.tracker.jira.datacenter.client.model.IssueBean;
import com.top_logic.tracker.jira.datacenter.client.model.IssueTransition;
import com.top_logic.tracker.jira.datacenter.client.model.IssueTypeDetails;
import com.top_logic.tracker.jira.datacenter.client.model.IssueUpdateDetails;
import com.top_logic.tracker.jira.datacenter.client.model.Project;
import com.top_logic.tracker.jira.datacenter.client.model.SearchRequestBean;
import com.top_logic.tracker.jira.datacenter.client.model.StatusCategory;
import com.top_logic.tracker.jira.datacenter.client.model.StatusDetails;
import com.top_logic.tracker.jira.datacenter.client.model.UserDetails;

/**
 * The API of {@link JiraEdition#DATA_CENTER}: version 2 of the REST API.
 *
 * <p>
 * Descriptions and comments are text, taken and answered as they are. A user is named by the user
 * name.
 * </p>
 *
 * @implNote The client is generated from the description of version 2 of the API of Jira Cloud,
 *           which has the same operations, with {@code corrections-datacenter.json} for what differs.
 */
final class DataCenterJiraClient extends JiraClient {

	/** The deployment type a site of Jira Cloud tells. */
	private static final String DEPLOYMENT_CLOUD = "Cloud";

	private final Duration _timeout;

	private final MyselfApi _myself;

	private final ProjectsApi _projects;

	private final IssueSearchApi _search;

	private final IssuesApi _issues;

	private final IssueCommentsApi _comments;

	private final IssueAttachmentsApi _attachments;

	private final ServerInfoApi _serverInfo;

	/**
	 * Creates a {@link DataCenterJiraClient}; it does not contact the server.
	 */
	DataCenterJiraClient(TrackerConnectionSettings settings, Duration timeout) {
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
		_serverInfo = new ServerInfoApi(client);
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
		return call(() -> _myself.getCurrentUser(null)).getName();
	}

	@Override
	boolean isCloud() throws RequestFailure {
		return DEPLOYMENT_CLOUD.equals(call(() -> _serverInfo.getServerInfo()).getDeploymentType());
	}

	@Override
	List<String> projectKeys() throws RequestFailure {
		List<Project> projects = call(() -> _projects.getAllProjects(null, null, null));
		return projects.stream().map(Project::getKey).collect(Collectors.toCollection(ArrayList::new));
	}

	@Override
	List<IssueType> issueTypes(String projectKey) throws RequestFailure {
		List<IssueTypeDetails> types = call(() -> _projects.getProject(projectKey, null, null)).getIssueTypes();
		return types == null ? List.of() : types.stream().map(DataCenterJiraClient::raw).toList();
	}

	private static IssueType raw(IssueTypeDetails type) {
		return new IssueType(type.getId(), type.getName(), !Boolean.TRUE.equals(type.getSubtask()));
	}

	@Override
	List<RawIssue> search(String jql, List<String> fields, int skip, int limit) throws RequestFailure {
		List<RawIssue> result = new ArrayList<>();
		while (result.size() < limit) {
			SearchRequestBean request = new SearchRequestBean()
				.jql(jql)
				.fields(fields)
				.startAt(Integer.valueOf(skip + result.size()))
				.maxResults(Integer.valueOf(Math.min(SEARCH_PAGE, limit - result.size())));
			List<IssueBean> issues = call(() -> _search.searchForIssuesUsingJqlPost(request)).getIssues();
			// The administrator may have set a smaller size of the pages.
			if (issues == null || issues.isEmpty()) {
				break;
			}
			issues.forEach(issue -> result.add(raw(issue)));
		}
		return result;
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
		return new RawComment(comment.getId(), author == null ? null : author.getName(), markdown(comment.getBody()),
			instant(comment.getCreated()));
	}

	@Override
	List<RawTransition> transitions(String key) throws RequestFailure {
		List<IssueTransition> transitions =
			call(() -> _issues.getTransitions(key, EXPAND_FIELDS, null, null, null, null)).getTransitions();
		return transitions == null ? List.of() : transitions.stream().map(DataCenterJiraClient::raw).toList();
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
		return text(user, JiraIssues.USER_NAME);
	}

	@Override
	String markdown(Object richText) {
		return richText == null ? "" : richText.toString();
	}

	@Override
	String richText(String markdown) {
		return markdown;
	}

}
