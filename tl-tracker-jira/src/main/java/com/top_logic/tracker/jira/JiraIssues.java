/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.jira.JiraClient.IssueType;
import com.top_logic.tracker.jira.JiraClient.RawAttachment;
import com.top_logic.tracker.jira.JiraClient.RawComment;
import com.top_logic.tracker.jira.JiraClient.RawIssue;
import com.top_logic.tracker.jira.JiraClient.RawTransition;
import com.top_logic.tracker.jira.JiraClient.TransitionField;
import com.top_logic.util.error.TopLogicException;

/**
 * The issues of a project of a Jira as {@link IssueTracker}.
 *
 * <ul>
 * <li>The number of an issue is the one in its key, e.g. 123 of {@code ABC-123}. An issue moved to
 * another project is not found.</li>
 * <li>Labels are free text without white space. The labels of the project are those its issues
 * have.</li>
 * <li>{@link IssueState#CLOSED} is every status of the category Done. Closing and opening an issue
 * applies the first transition of its workflow to a status of the category Done or To Do. A
 * resolution the transition asks for is set; a transition asking for another value is refused.</li>
 * </ul>
 */
class JiraIssues implements IssueTracker {

	/** Field of an issue: its title. */
	private static final String FIELD_SUMMARY = "summary";

	/** Field of an issue: its description. */
	private static final String FIELD_DESCRIPTION = "description";

	/** Field of an issue: its labels. */
	private static final String FIELD_LABELS = "labels";

	/** Field of an issue: its status. */
	private static final String FIELD_STATUS = "status";

	/** Field of an issue: who filed it. */
	private static final String FIELD_REPORTER = "reporter";

	/** Field of an issue: when it was filed. */
	private static final String FIELD_CREATED = "created";

	/** Field of an issue: when it was changed last. */
	private static final String FIELD_UPDATED = "updated";

	/** Field of an issue: its project. */
	private static final String FIELD_PROJECT = "project";

	/** Field of an issue: its type. */
	private static final String FIELD_ISSUE_TYPE = "issuetype";

	/** Field of a transition: the resolution. */
	private static final String FIELD_RESOLUTION = "resolution";

	/** Member of a status: its category. */
	private static final String STATUS_CATEGORY = "statusCategory";

	/** Member of an issue, a project and a category: its key. */
	static final String MEMBER_KEY = "key";

	/** Member of a status and a value: its name. */
	private static final String MEMBER_NAME = "name";

	/** Member of a value and an issue type: its ID. */
	private static final String MEMBER_ID = "id";

	/** Member of a user in {@link JiraEdition#DATA_CENTER}: the user name. */
	static final String USER_NAME = "name";

	/** Member of a user: the display name. */
	static final String USER_DISPLAY_NAME = "displayName";

	/** Key of the category of the statuses of finished issues. */
	private static final String CATEGORY_DONE = "done";

	/** Key of the category of the statuses of issues to do. */
	private static final String CATEGORY_NEW = "new";

	/** ID of {@link #CATEGORY_DONE} in a query, the same in every Jira. Its name is translated. */
	private static final int CATEGORY_DONE_ID = 3;

	/** Names of the resolution set when closing an issue, if the transition asks for one. */
	private static final List<String> RESOLUTIONS = List.of("Done", "Fixed");

	/** Path of the page of an issue. */
	private static final String BROWSE_PATH = "browse/";

	private static final char KEY_SEPARATOR = '-';

	/** Number of comments read at once. */
	private static final int COMMENT_PAGE = 100;

	/**
	 * The characters with a meaning in the text searches of Jira, which are part of no word in its
	 * index either.
	 */
	private static final Pattern SEARCH_SYNTAX = Pattern.compile("[\\s\\p{Cntrl}+\\-&|!(){}\\[\\]^~*?\\\\:\"/]+");

	/** A letter or digit, which every word in the index has. */
	private static final Pattern WORD_CHARACTER = Pattern.compile("[\\p{L}\\p{N}]");

	private static final List<String> LIST_FIELDS =
		List.of(FIELD_SUMMARY, FIELD_LABELS, FIELD_STATUS, FIELD_REPORTER, FIELD_CREATED, FIELD_UPDATED);

	private static final List<String> ISSUE_FIELDS =
		Stream.concat(LIST_FIELDS.stream(), Stream.of(FIELD_DESCRIPTION)).toList();

	private final JiraClient _client;

	private final String _project;

	private final String _issueType;

	/**
	 * Creates a {@link JiraIssues}.
	 *
	 * @param project
	 *        The key of the project.
	 * @param issueType
	 *        See {@link JiraProviderType.Config#getIssueType()}.
	 */
	JiraIssues(JiraClient client, String project, String issueType) {
		_client = client;
		_project = project;
		_issueType = issueType;
	}

	@Override
	public String name() {
		return _project;
	}

	/**
	 * The page of the project.
	 */
	@Override
	public String id() {
		return _client.url() + BROWSE_PATH + _project;
	}

	@Override
	public List<String> labels() {
		TreeSet<String> result = new TreeSet<>();
		for (RawIssue issue : search(query(null, List.of(), null), List.of(FIELD_LABELS), 0, Integer.MAX_VALUE)) {
			result.addAll(labels(issue));
		}
		return new ArrayList<>(result);
	}

	@Override
	public List<String> unknownLabels(List<String> names) {
		return names.stream().filter(name -> !isLabel(name)).distinct().toList();
	}

	private static boolean isLabel(String name) {
		return name != null && !name.isEmpty() && name.codePoints().noneMatch(Character::isWhitespace);
	}

	private void checkLabels(List<String> names) {
		List<String> unknown = unknownLabels(names);
		if (!unknown.isEmpty()) {
			throw new TopLogicException(com.top_logic.tracker.I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN
				.fill(String.join(", ", unknown), String.join(", ", labels())));
		}
	}

	@Override
	public List<String> ensureLabels(List<IssueLabel> labels) {
		return List.of();
	}

	@Override
	public List<Issue> list(IssueState state, List<String> labels, int page, int limit) {
		checkLabels(labels);
		return issues(query(state, labels, null), LIST_FIELDS, page, limit);
	}

	/**
	 * Finds the issues with all words of the text in the title, or all in the description.
	 */
	@Override
	public List<Issue> search(String text, IssueState state, int page, int limit) {
		// Operators of the text search are in upper case.
		String words = SEARCH_SYNTAX.splitAsStream(text.toLowerCase(Locale.ROOT))
			.filter(word -> WORD_CHARACTER.matcher(word).find())
			.collect(Collectors.joining(" "));
		if (words.isEmpty()) {
			return List.of();
		}
		return issues(query(state, List.of(), words), ISSUE_FIELDS, page, limit);
	}

	private List<Issue> issues(String jql, List<String> fields, int page, int limit) {
		return search(jql, fields, (page - 1) * limit, limit).stream().map(this::toIssue).toList();
	}

	private List<RawIssue> search(String jql, List<String> fields, int skip, int limit) {
		try {
			return _client.search(jql, fields, skip, limit);
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
	}

	/**
	 * The JQL query of the issues of the project, newest first.
	 */
	private String query(IssueState state, List<String> labels, String words) {
		StringBuilder jql = new StringBuilder();
		jql.append(FIELD_PROJECT).append(" = ").append(quote(_project));
		if (state != null) {
			jql.append(" AND ").append(STATUS_CATEGORY).append(state == IssueState.CLOSED ? " = " : " != ")
				.append(CATEGORY_DONE_ID);
		}
		for (String label : labels) {
			jql.append(" AND ").append(FIELD_LABELS).append(" = ").append(quote(label));
		}
		if (words != null) {
			jql.append(" AND (").append(FIELD_SUMMARY).append(" ~ ").append(quote(words)).append(" OR ")
				.append(FIELD_DESCRIPTION).append(" ~ ").append(quote(words)).append(")");
		}
		return jql.append(" ORDER BY ").append(MEMBER_KEY).append(" DESC").toString();
	}

	private static String quote(String value) {
		return '"' + value.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
	}

	@Override
	public Issue get(int number) {
		return toIssue(issue(number, ISSUE_FIELDS));
	}

	/**
	 * The issue of the given number with the given fields.
	 *
	 * @throws TopLogicException
	 *         With {@link com.top_logic.tracker.I18NConstants#ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER} if the
	 *         project has no such issue.
	 */
	private RawIssue issue(int number, List<String> fields) {
		String key = _project + KEY_SEPARATOR + number;
		RawIssue issue;
		try {
			issue = _client.issue(key, fields);
		} catch (RequestFailure ex) {
			throw notFoundOr(ex, number);
		}
		if (!key.equals(issue.key())) {
			// Moved to another project.
			throw notFound(number);
		}
		return issue;
	}

	@Override
	public List<IssueComment> comments(int number) {
		String key = issue(number, List.of(FIELD_PROJECT)).key();
		List<IssueComment> result = new ArrayList<>();
		while (true) {
			List<RawComment> page;
			try {
				page = _client.comments(key, result.size(), COMMENT_PAGE);
			} catch (RequestFailure ex) {
				throw notFoundOr(ex, number);
			}
			page.forEach(comment -> result.add(toComment(comment)));
			if (page.size() < COMMENT_PAGE) {
				return result;
			}
		}
	}

	private static IssueComment toComment(RawComment comment) {
		return new IssueComment(Long.parseLong(comment.id()), comment.author(), comment.markdown(), comment.created());
	}

	@Override
	public Issue create(String title, String body, List<String> labels) {
		checkLabels(labels);
		Map<String, Object> fields = new LinkedHashMap<>();
		fields.put(FIELD_PROJECT, Map.of(MEMBER_KEY, _project));
		fields.put(FIELD_ISSUE_TYPE, Map.of(MEMBER_ID, issueType()));
		fields.put(FIELD_SUMMARY, title);
		if (body != null && !body.isEmpty()) {
			fields.put(FIELD_DESCRIPTION, _client.richText(body));
		}
		if (!labels.isEmpty()) {
			// The field may be missing on the screen of the project.
			fields.put(FIELD_LABELS, labels);
		}
		String key;
		try {
			key = _client.create(fields);
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
		return get(number(key));
	}

	/**
	 * The ID of the type of a new issue.
	 */
	private String issueType() {
		List<IssueType> types;
		try {
			types = _client.issueTypes(_project);
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
		return types.stream().filter(type -> _issueType.equalsIgnoreCase(type.name())).findFirst()
			.or(() -> types.stream().filter(IssueType::standard).findFirst())
			.orElseThrow(() -> new TopLogicException(I18NConstants.ERROR_NO_ISSUE_TYPE__PROJECT.fill(_project)))
			.id();
	}

	@Override
	public IssueComment comment(int number, String body) {
		String key = issue(number, List.of(FIELD_PROJECT)).key();
		try {
			return toComment(_client.comment(key, body));
		} catch (RequestFailure ex) {
			throw notFoundOr(ex, number);
		}
	}

	/**
	 * Attachments can be switched off for the server.
	 */
	@Override
	public boolean acceptsAttachments() {
		try {
			return _client.attachmentsEnabled();
		} catch (RequestFailure ex) {
			throw _client.refusal(ex, _project);
		}
	}

	@Override
	public IssueAttachment attach(int number, BinaryData file) {
		String key = issue(number, List.of(FIELD_PROJECT)).key();
		RawAttachment attachment;
		try {
			attachment = _client.attach(key, file);
		} catch (RequestFailure ex) {
			if (isAttachmentsOff(ex)) {
				throw AttachmentException.notSupported(_project);
			}
			throw _client.attachmentRefusal(ex, _project, file.getName());
		}
		if (attachment == null) {
			throw AttachmentException.notConfirmed(_project, file.getName(),
				I18NConstants.NO_ATTACHMENT_IN_ANSWER);
		}
		return new IssueAttachment(attachment.name(), attachment.url());
	}

	/**
	 * Whether the refusal of a file is due to attachments that are switched off. Jira answers like for
	 * a missing permission or a missing issue then.
	 */
	private boolean isAttachmentsOff(RequestFailure failure) {
		if (failure.status() != HttpURLConnection.HTTP_FORBIDDEN && failure.status() != HttpURLConnection.HTTP_NOT_FOUND) {
			return false;
		}
		try {
			return !_client.attachmentsEnabled();
		} catch (RequestFailure ex) {
			// The refusal of the file is reported.
			return false;
		}
	}

	@Override
	public Issue update(int number, IssueChange change) {
		if (change.labels() != null) {
			checkLabels(change.labels());
		}
		RawIssue issue = issue(number, List.of(FIELD_STATUS));
		Map<String, Object> fields = new LinkedHashMap<>();
		if (change.title() != null) {
			fields.put(FIELD_SUMMARY, change.title());
		}
		if (change.body() != null) {
			fields.put(FIELD_DESCRIPTION, change.body().isEmpty() ? null : _client.richText(change.body()));
		}
		if (change.labels() != null) {
			fields.put(FIELD_LABELS, change.labels());
		}
		try {
			// A transition that is not possible is refused before anything is changed.
			RawTransition transition =
				change.state() == null || change.state() == state(issue) ? null : transition(issue, change.state());
			Map<String, Object> screen = transition == null ? null : screenFields(issue, transition);
			if (!fields.isEmpty()) {
				_client.edit(issue.key(), fields);
			}
			if (transition != null) {
				_client.transition(issue.key(), transition.id(), screen);
			}
		} catch (RequestFailure ex) {
			throw notFoundOr(ex, number);
		}
		return get(number);
	}

	/**
	 * The transition of the given issue to the given state.
	 */
	private RawTransition transition(RawIssue issue, IssueState state) throws RequestFailure {
		boolean closing = state == IssueState.CLOSED;
		String category = closing ? CATEGORY_DONE : CATEGORY_NEW;
		List<RawTransition> transitions = _client.transitions(issue.key());
		for (RawTransition transition : transitions) {
			if (category.equals(transition.category())) {
				return transition;
			}
		}
		String status = JiraClient.text(issue.fields().get(FIELD_STATUS), MEMBER_NAME);
		String offered = transitions.isEmpty() ? "-"
			: transitions.stream()
				.map(transition -> transition.name() + " -> " + transition.target())
				.collect(Collectors.joining(", "));
		ResKey refusal = closing
			? I18NConstants.ERROR_NO_DONE_TRANSITION__ISSUE_STATUS_TRANSITIONS.fill(issue.key(), status, offered)
			: I18NConstants.ERROR_NO_REOPEN_TRANSITION__ISSUE_STATUS_TRANSITIONS.fill(issue.key(), status, offered);
		throw new TopLogicException(refusal);
	}

	/**
	 * The values of the fields the given transition needs.
	 */
	private static Map<String, Object> screenFields(RawIssue issue, RawTransition transition) {
		Map<String, Object> result = new LinkedHashMap<>();
		List<String> missing = new ArrayList<>();
		transition.fields().forEach((name, field) -> {
			if (!field.needed()) {
				return;
			}
			if (FIELD_RESOLUTION.equals(name) && !field.allowedValues().isEmpty()) {
				result.put(name, Map.of(MEMBER_ID, JiraClient.text(resolution(field), MEMBER_ID)));
			} else {
				missing.add(name);
			}
		});
		if (!missing.isEmpty()) {
			throw new TopLogicException(I18NConstants.ERROR_TRANSITION_NEEDS_FIELDS__ISSUE_TRANSITION_FIELDS
				.fill(issue.key(), transition.name(), String.join(", ", missing)));
		}
		return result;
	}

	private static Object resolution(TransitionField field) {
		for (String name : RESOLUTIONS) {
			for (Object value : field.allowedValues()) {
				if (name.equalsIgnoreCase(JiraClient.text(value, MEMBER_NAME))) {
					return value;
				}
			}
		}
		return field.allowedValues().get(0);
	}

	/**
	 * The number in the given key.
	 */
	private static int number(String key) {
		return Integer.parseInt(key.substring(key.lastIndexOf(KEY_SEPARATOR) + 1));
	}

	private Issue toIssue(RawIssue issue) {
		Map<String, Object> fields = issue.fields();
		return new Issue(number(issue.key()), JiraClient.text(fields, FIELD_SUMMARY),
			_client.markdown(fields.get(FIELD_DESCRIPTION)), labels(issue), state(issue),
			_client.userName(fields.get(FIELD_REPORTER)), JiraClient.instant(fields.get(FIELD_CREATED)),
			JiraClient.instant(fields.get(FIELD_UPDATED)), _client.url() + BROWSE_PATH + issue.key());
	}

	private static IssueState state(RawIssue issue) {
		Object category = JiraClient.member(issue.fields().get(FIELD_STATUS), STATUS_CATEGORY);
		return CATEGORY_DONE.equals(JiraClient.text(category, MEMBER_KEY)) ? IssueState.CLOSED : IssueState.OPEN;
	}

	private static List<String> labels(RawIssue issue) {
		return issue.fields().get(FIELD_LABELS) instanceof List<?> labels
			? labels.stream().map(String::valueOf).toList()
			: List.of();
	}

	private TopLogicException notFound(int number) {
		return new TopLogicException(
			com.top_logic.tracker.I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(_project, number));
	}

	/**
	 * The error of a failed request about an issue: Jira answers 404 for a missing issue and for a
	 * missing project.
	 */
	private TopLogicException notFoundOr(RequestFailure failure, int number) {
		if (failure.status() == HttpURLConnection.HTTP_NOT_FOUND) {
			return isProjectMissing() ? noPlace() : notFound(number);
		}
		return noPlaceOr(failure);
	}

	/**
	 * The error of a failed request about the issues of the project: Jira answers 400 for a missing
	 * project in a query or in a new issue, as for any other invalid value.
	 */
	private TopLogicException noPlaceOr(RequestFailure failure) {
		boolean invalid = failure.status() == HttpURLConnection.HTTP_BAD_REQUEST;
		if (failure.status() == HttpURLConnection.HTTP_NOT_FOUND || invalid && isProjectMissing()) {
			return noPlace();
		}
		return _client.refusal(failure, _project);
	}

	private TopLogicException noPlace() {
		return new TopLogicException(
			com.top_logic.tracker.I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_client.url(), _project));
	}

	private boolean isProjectMissing() {
		try {
			_client.issueTypes(_project);
			return false;
		} catch (RequestFailure ex) {
			return ex.status() == HttpURLConnection.HTTP_NOT_FOUND;
		}
	}

}
