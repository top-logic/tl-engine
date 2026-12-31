/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import java.net.HttpURLConnection;
import java.net.http.HttpHeaders;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.TrackerClient;
import com.top_logic.tracker.TrackerConnectionSettings;

/**
 * The operations of the REST API of Jira the {@link JiraIssues} need, independent of the
 * {@link JiraEdition}.
 *
 * <p>
 * The fields of an issue are JSON values as Jira answers and takes them.
 * </p>
 */
abstract class JiraClient extends TrackerClient {

	/** The largest page of a search. */
	static final int SEARCH_PAGE = 100;

	/** Form field of an attachment. */
	static final String ATTACHMENT_FIELD = "file";

	/** Value of the header {@code X-Atlassian-Token}: the request does not come from a page. */
	static final String NO_CHECK = "no-check";

	/** The order of comments: oldest first. */
	static final String ORDER_CREATED = "created";

	/** The expansion of transitions with the fields of their screens. */
	static final String EXPAND_FIELDS = "transitions.fields";

	/** Member of an error answer: the messages of the error. */
	private static final String ERROR_MESSAGES = "errorMessages";

	/** Member of an error answer: the messages of the fields, by field. */
	private static final String ERRORS = "errors";

	/** Header telling why Jira Data Center did not log the user in. */
	private static final String LOGIN_REASON_HEADER = "X-Seraph-LoginReason";

	/**
	 * Values of the {@link #LOGIN_REASON_HEADER} for rejected credentials, also with the status 403,
	 * e.g. if the user has to solve a CAPTCHA after failed logins.
	 */
	private static final List<String> REJECTED_LOGINS = List.of("AUTHENTICATION_DENIED", "AUTHENTICATED_FAILED");

	/** Format of the times in the fields of an issue, e.g. {@code 2026-11-24T10:15:30.000+0000}. */
	private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSSZ");

	private static final ObjectMapper JSON = new ObjectMapper();

	/**
	 * Creates a {@link JiraClient}; it does not contact the server.
	 */
	JiraClient(TrackerConnectionSettings settings) {
		super(settings);
	}

	/**
	 * The name of the user of the credentials.
	 */
	abstract String myself() throws RequestFailure;

	/**
	 * Whether the server is a site of Jira Cloud. The credentials are not needed.
	 */
	abstract boolean isCloud() throws RequestFailure;

	/**
	 * The keys of the projects the credentials see.
	 */
	abstract List<String> projectKeys() throws RequestFailure;

	/**
	 * The types of the issues of the given project.
	 */
	abstract List<IssueType> issueTypes(String projectKey) throws RequestFailure;

	/**
	 * The issues matching a JQL query with the given fields.
	 *
	 * @param skip
	 *        The number of matching issues before the first one answered.
	 * @param limit
	 *        The number of issues to answer at most, {@link Integer#MAX_VALUE} for all.
	 * @return The issues, fewer than the limit if no more match.
	 */
	abstract List<RawIssue> search(String jql, List<String> fields, int skip, int limit) throws RequestFailure;

	/**
	 * The issue of the given key with the given fields. An issue moved to another project has another
	 * key.
	 */
	abstract RawIssue issue(String key, List<String> fields) throws RequestFailure;

	/**
	 * Creates an issue with the given fields.
	 *
	 * @return The key of the issue.
	 */
	abstract String create(Map<String, Object> fields) throws RequestFailure;

	/**
	 * Sets the given fields of the issue of the given key.
	 */
	abstract void edit(String key, Map<String, Object> fields) throws RequestFailure;

	/**
	 * A page of the comments of the issue of the given key, oldest first.
	 *
	 * @return The comments, fewer than the limit on the last page.
	 */
	abstract List<RawComment> comments(String key, int skip, int limit) throws RequestFailure;

	/**
	 * Comments on the issue of the given key.
	 */
	abstract RawComment comment(String key, String markdown) throws RequestFailure;

	/**
	 * The transitions of the workflow available to the issue of the given key.
	 */
	abstract List<RawTransition> transitions(String key) throws RequestFailure;

	/**
	 * Applies a transition to the issue of the given key.
	 *
	 * @param fields
	 *        The values of the fields of its screen.
	 */
	abstract void transition(String key, String transition, Map<String, Object> fields) throws RequestFailure;

	/**
	 * Whether attachments are switched on.
	 */
	abstract boolean attachmentsEnabled() throws RequestFailure;

	/**
	 * Attaches a file to the issue of the given key.
	 */
	abstract RawAttachment attach(String key, BinaryData file) throws RequestFailure;

	/**
	 * The name of a user in a field of an issue.
	 *
	 * @return {@code null} for no user.
	 */
	abstract String userName(Object user);

	/**
	 * The Markdown of a description Jira answered.
	 *
	 * @return Empty for no description.
	 */
	abstract String markdown(Object richText);

	/**
	 * The description of the given Markdown as Jira takes it.
	 */
	abstract Object richText(String markdown);

	/**
	 * A type of issues.
	 *
	 * @param standard
	 *        Whether its issues stand alone, unlike sub-tasks and epics.
	 */
	record IssueType(String id, String name, boolean standard) {
		// Pure data.
	}

	/**
	 * An issue with the fields asked for.
	 */
	record RawIssue(String key, Map<String, Object> fields) {
		// Pure data.
	}

	/**
	 * A comment.
	 */
	record RawComment(String id, String author, String markdown, Instant created) {
		// Pure data.
	}

	/**
	 * A file attached to an issue.
	 */
	record RawAttachment(String name, String url) {
		// Pure data.
	}

	/**
	 * A transition available to an issue.
	 *
	 * @param target
	 *        The name of the status it leads to.
	 * @param category
	 *        The key of the category of this status.
	 * @param fields
	 *        The fields of its screen.
	 */
	record RawTransition(String id, String name, String target, String category,
			Map<String, TransitionField> fields) {
		// Pure data.
	}

	/**
	 * A field of the screen of a transition.
	 *
	 * @param needed
	 *        Whether the transition fails without a value.
	 * @param allowedValues
	 *        The values to choose from as JSON objects, empty if there is no such list.
	 */
	record TransitionField(boolean needed, List<Object> allowedValues) {

		/**
		 * Creates a {@link TransitionField}.
		 */
		static TransitionField create(Boolean required, Boolean hasDefault, List<Object> allowedValues) {
			return new TransitionField(Boolean.TRUE.equals(required) && !Boolean.TRUE.equals(hasDefault),
				allowedValues == null ? List.of() : allowedValues);
		}

	}

	/**
	 * The failure a generated client reports.
	 */
	static RequestFailure failure(int status, String body, HttpHeaders headers, Throwable cause) {
		return new RequestFailure(status, body, headers == null ? null : headers.map(), cause);
	}

	@Override
	protected boolean isAuthentication(RequestFailure failure) {
		if (super.isAuthentication(failure)) {
			return true;
		}
		String reason = failure.header(LOGIN_REASON_HEADER);
		return failure.status() == HttpURLConnection.HTTP_FORBIDDEN && reason != null
			&& REJECTED_LOGINS.stream().anyMatch(reason::contains);
	}

	@Override
	protected boolean isPermissionDenied(RequestFailure failure) {
		return super.isPermissionDenied(failure) && !isAuthentication(failure);
	}

	/**
	 * The messages of the error answer of Jira.
	 */
	@Override
	public String message(RequestFailure failure) {
		if (failure.body() != null) {
			List<String> messages = new ArrayList<>();
			try {
				JsonNode answer = JSON.readTree(failure.body());
				answer.path(ERROR_MESSAGES).forEach(message -> messages.add(message.asText()));
				answer.path(ERRORS).properties()
					.forEach(error -> messages.add(error.getKey() + ": " + error.getValue().asText()));
			} catch (JsonProcessingException ex) {
				// Not from Jira, e.g. the page of a proxy.
				return super.message(failure);
			}
			if (!messages.isEmpty()) {
				return String.join(" ", messages);
			}
		}
		return super.message(failure);
	}

	/**
	 * The time in a field of an issue.
	 *
	 * @return {@code null} if the value is not a time.
	 */
	static Instant instant(Object value) {
		if (!(value instanceof String text)) {
			return null;
		}
		try {
			return OffsetDateTime.parse(text, TIME).toInstant();
		} catch (DateTimeParseException ex) {
			return null;
		}
	}

	/**
	 * See {@link #instant(Object)}.
	 */
	static Instant instant(OffsetDateTime value) {
		return value == null ? null : value.toInstant();
	}

	/**
	 * The member of the given name of a JSON object.
	 *
	 * @return {@code null} if the value is no object or has no such member.
	 */
	static Object member(Object object, String name) {
		return object instanceof Map<?, ?> map ? map.get(name) : null;
	}

	/**
	 * The text of a {@link #member(Object, String) member}.
	 */
	static String text(Object object, String name) {
		Object value = member(object, name);
		return value == null ? null : value.toString();
	}

}
