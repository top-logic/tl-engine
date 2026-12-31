/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.github;

import java.net.HttpURLConnection;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.RepositoryPlace;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.github.client.model.IssueLabelsInner;
import com.top_logic.tracker.github.client.model.IssueLabelsInnerOneOf;
import com.top_logic.tracker.github.client.model.IssueSearchResultItem;
import com.top_logic.tracker.github.client.model.IssueSearchResultItemLabelsInner;
import com.top_logic.tracker.github.client.model.IssuesCreateCommentRequest;
import com.top_logic.tracker.github.client.model.IssuesCreateLabelRequest;
import com.top_logic.tracker.github.client.model.IssuesCreateRequest;
import com.top_logic.tracker.github.client.model.IssuesUpdateRequest;
import com.top_logic.tracker.github.client.model.Label;
import com.top_logic.tracker.github.client.model.NullableSimpleUser;
import com.top_logic.util.error.TopLogicException;

/**
 * The issues of a repository on <i>GitHub</i> as {@link IssueTracker}.
 *
 * <p>
 * Labels are those of the repository. GitHub would create a label it is told but does not have, so
 * they are checked before. Its lists contain the pull requests, which are no issues: a page may be
 * shorter than asked for without being the last one.
 * </p>
 */
class GitHubIssues implements IssueTracker {

	/** Value of the state of issues to list: any state. */
	private static final String STATE_ALL = "all";

	/** Order of a list: by the time the issues were filed. */
	private static final String SORT_CREATED = "created";

	/** Direction of a list: newest first. */
	private static final String DIRECTION_DESC = "desc";

	private static final String LABEL_SEPARATOR = ",";

	private static final int HTTP_UNPROCESSABLE = 422;

	/** The number of hits of a search GitHub answers at most. */
	private static final int MAX_HITS = 1000;

	/** The number of characters GitHub searches for at most. */
	private static final int MAX_SEARCH_TEXT = 256;

	/** The characters that cannot be part of a quoted phrase of a search. */
	private static final Pattern NO_PHRASE = Pattern.compile("[\"\\\\]");

	private final GitHubClient _client;

	private final RepositoryPlace _repository;

	/**
	 * Creates a {@link GitHubIssues}.
	 */
	GitHubIssues(GitHubClient client, RepositoryPlace repository) {
		_client = client;
		_repository = repository;
	}

	@Override
	public String name() {
		return _repository.name();
	}

	/**
	 * The page of the repository.
	 */
	@Override
	public String id() {
		return _client.url() + name();
	}

	@Override
	public List<String> labels() {
		return new ArrayList<>(labelNames());
	}

	private Set<String> labelNames() {
		Set<String> result = new LinkedHashSet<>();
		for (long page = 1;; page++) {
			Long current = Long.valueOf(page);
			List<Label> labels;
			try {
				labels = _client.call(() -> _client.issues().issuesListLabelsForRepo(owner(), repo(), Long.valueOf(GitHubClient.PAGE_SIZE), current));
			} catch (RequestFailure ex) {
				throw noPlaceOr(ex);
			}
			if (labels == null) {
				return result;
			}
			for (Label label : labels) {
				result.add(label.getName());
			}
			if (labels.size() < GitHubClient.PAGE_SIZE) {
				return result;
			}
		}
	}

	@Override
	public List<String> ensureLabels(List<IssueLabel> labels) {
		Set<String> known = labelNames();
		List<String> created = new ArrayList<>();
		for (IssueLabel label : labels) {
			if (known.contains(label.name())) {
				continue;
			}
			IssuesCreateLabelRequest request = new IssuesCreateLabelRequest()
				.name(label.name())
				.color(label.color())
				.description(label.description());
			try {
				_client.call(() -> _client.issues().issuesCreateLabel(owner(), repo(), request));
				created.add(label.name());
			} catch (RequestFailure ex) {
				boolean concurrent = ex.status() == HTTP_UNPROCESSABLE && labelNames().contains(label.name());
				if (!concurrent) {
					throw noPlaceOr(ex);
				}
			}
		}
		return created;
	}

	@Override
	public List<Issue> list(IssueState state, List<String> labels, int page, int limit) {
		checkLabels(labels);
		String stateName = state == null ? STATE_ALL : state.getExternalName();
		String labelNames = labels.isEmpty() ? null : String.join(LABEL_SEPARATOR, labels);
		List<com.top_logic.tracker.github.client.model.Issue> issues;
		try {
			issues = _client.call(() -> _client.issues().issuesListForRepo(owner(), repo(), null, stateName, null, null, null, null,
				null, labelNames, SORT_CREATED, DIRECTION_DESC, null, Long.valueOf(Math.min(limit, MAX_PAGE_SIZE)),
				Long.valueOf(page)));
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
		List<Issue> result = new ArrayList<>();
		if (issues != null) {
			for (com.top_logic.tracker.github.client.model.Issue issue : issues) {
				if (issue.getPullRequest() == null) {
					result.add(toIssue(issue, false));
				}
			}
		}
		return result;
	}

	/**
	 * Searches with the index of GitHub, newest first. The index follows the issues with a delay of
	 * seconds, and answers the first {@link #MAX_HITS} hits only.
	 */
	@Override
	public List<Issue> search(String text, IssueState state, int page, int limit) {
		String phrases = phrases(text);
		if (phrases.isEmpty() || (page - 1L) * limit >= MAX_HITS) {
			return List.of();
		}
		StringBuilder query = new StringBuilder(phrases);
		query.append(" repo:").append(name()).append(" is:issue in:title,body");
		if (state != null) {
			query.append(" state:").append(state.getExternalName());
		}
		List<IssueSearchResultItem> hits;
		try {
			hits = _client.call(() -> _client.search().searchIssuesAndPullRequests(query.toString(), SORT_CREATED,
				DIRECTION_DESC, Long.valueOf(Math.min(limit, MAX_PAGE_SIZE)), Long.valueOf(page), null, null)).getItems();
		} catch (RequestFailure ex) {
			if (ex.status() == HTTP_UNPROCESSABLE) {
				// Also the answer for a repository that does not exist.
				_client.checkIssues(_repository);
			}
			throw noPlaceOr(ex);
		}
		if (hits.isEmpty()) {
			// Also the answer for a repository whose issues are switched off.
			_client.checkIssues(_repository);
		}
		return hits.stream().map(GitHubIssues::toIssue).toList();
	}

	/**
	 * The parts of the text between quotes and backslashes, which cannot be searched for, as phrases,
	 * in which no other character has a meaning.
	 */
	private static String phrases(String text) {
		String searched = text.strip();
		if (searched.length() > MAX_SEARCH_TEXT) {
			int end = searched.lastIndexOf(' ', MAX_SEARCH_TEXT);
			searched = searched.substring(0, end > 0 ? end : MAX_SEARCH_TEXT);
		}
		return NO_PHRASE.splitAsStream(searched)
			.map(String::strip)
			.filter(part -> part.codePoints().anyMatch(Character::isLetterOrDigit))
			.map(part -> '"' + part + '"')
			.collect(Collectors.joining(" "));
	}

	/**
	 * The API of GitHub has no operation that attaches a file to an issue.
	 */
	@Override
	public boolean acceptsAttachments() {
		return false;
	}

	@Override
	public IssueAttachment attach(int number, BinaryData file) {
		throw AttachmentException.notSupported(name());
	}

	@Override
	public Issue get(int number) {
		return toIssue(issue(number), true);
	}

	/**
	 * The issue of the given number as GitHub reports it.
	 *
	 * @throws TopLogicException
	 *         With {@link com.top_logic.tracker.I18NConstants#ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER} if the repository
	 *         has no issue of this number, also if it is the number of a pull request.
	 */
	private com.top_logic.tracker.github.client.model.Issue issue(int number) {
		com.top_logic.tracker.github.client.model.Issue issue;
		try {
			issue = _client.call(() -> _client.issues().issuesGet(owner(), repo(), Long.valueOf(number)));
		} catch (RequestFailure ex) {
			throw notFoundOr(ex, number);
		}
		if (issue.getPullRequest() != null) {
			throw notFound(number);
		}
		return issue;
	}

	@Override
	public List<IssueComment> comments(int number) {
		issue(number);
		List<IssueComment> result = new ArrayList<>();
		for (long page = 1;; page++) {
			Long current = Long.valueOf(page);
			List<com.top_logic.tracker.github.client.model.IssueComment> comments;
			try {
				comments = _client.call(() -> _client.issues().issuesListComments(owner(), repo(), Long.valueOf(number), null,
					Long.valueOf(GitHubClient.PAGE_SIZE), current));
			} catch (RequestFailure ex) {
				throw notFoundOr(ex, number);
			}
			if (comments == null) {
				return result;
			}
			for (com.top_logic.tracker.github.client.model.IssueComment comment : comments) {
				result.add(toComment(comment));
			}
			if (comments.size() < GitHubClient.PAGE_SIZE) {
				return result;
			}
		}
	}

	@Override
	public Issue create(String title, String body, List<String> labels) {
		checkLabels(labels);
		IssuesCreateRequest request = new IssuesCreateRequest()
			.title(title)
			.body(body)
			.labels(new ArrayList<>(labels));
		try {
			return toIssue(_client.call(() -> _client.issues().issuesCreate(owner(), repo(), request)), true);
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
	}

	@Override
	public IssueComment comment(int number, String body) {
		issue(number);
		try {
			return toComment(_client.call(() -> _client.issues().issuesCreateComment(owner(), repo(), Long.valueOf(number),
				new IssuesCreateCommentRequest().body(body))));
		} catch (RequestFailure ex) {
			throw notFoundOr(ex, number);
		}
	}

	@Override
	public Issue update(int number, IssueChange change) {
		issue(number);
		if (change.labels() != null) {
			checkLabels(change.labels());
		}
		IssuesUpdateRequest request = new IssuesUpdateRequest()
			// An unset list is sent empty and would clear the labels.
			.labels(change.labels() == null ? null : new ArrayList<>(change.labels()))
			.title(change.title())
			.body(change.body())
			.state(change.state() == null ? null : IssuesUpdateRequest.StateEnum.fromValue(change.state().getExternalName()));
		if (change.changesFields() || change.labels() != null) {
			try {
				_client.call(() -> _client.issues().issuesUpdate(owner(), repo(), Long.valueOf(number), request));
			} catch (RequestFailure ex) {
				throw notFoundOr(ex, number);
			}
		}
		return get(number);
	}

	/**
	 * Refuses names the repository has no label of.
	 *
	 * @throws TopLogicException
	 *         With {@link com.top_logic.tracker.I18NConstants#ERROR_UNKNOWN_LABELS__LABELS_KNOWN} if the repository has
	 *         no label of one of the names.
	 */
	private void checkLabels(List<String> labels) {
		if (labels.isEmpty()) {
			return;
		}
		Set<String> known = labelNames();
		List<String> unknown = new ArrayList<>();
		for (String label : labels) {
			if (!known.contains(label)) {
				unknown.add(label);
			}
		}
		if (!unknown.isEmpty()) {
			throw new TopLogicException(com.top_logic.tracker.I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN
				.fill(String.join(", ", unknown), String.join(", ", known)));
		}
	}

	private Issue toIssue(com.top_logic.tracker.github.client.model.Issue issue, boolean withBody) {
		List<String> labels = new ArrayList<>();
		if (issue.getLabels() != null) {
			for (IssueLabelsInner label : issue.getLabels()) {
				Object value = label.getActualInstance();
				if (value instanceof String name) {
					labels.add(name);
				} else if (value instanceof IssueLabelsInnerOneOf object && object.getName() != null) {
					labels.add(object.getName());
				}
			}
		}
		return new Issue(issue.getNumber().intValue(), issue.getTitle(), withBody ? issue.getBody() : null, labels,
			state(issue.getState()), login(issue.getUser()), instant(issue.getCreatedAt()),
			instant(issue.getUpdatedAt()), issue.getHtmlUrl() == null ? null : issue.getHtmlUrl().toString());
	}

	/**
	 * A hit of the search, which names the labels in another way.
	 */
	private static Issue toIssue(IssueSearchResultItem issue) {
		List<String> labels = new ArrayList<>();
		for (IssueSearchResultItemLabelsInner label : issue.getLabels()) {
			labels.add(label.getName());
		}
		return new Issue(issue.getNumber().intValue(), issue.getTitle(), issue.getBody(), labels,
			state(issue.getState()), login(issue.getUser()), instant(issue.getCreatedAt()),
			instant(issue.getUpdatedAt()), issue.getHtmlUrl().toString());
	}

	private static IssueState state(String name) {
		return IssueState.CLOSED.getExternalName().equals(name) ? IssueState.CLOSED : IssueState.OPEN;
	}

	private static IssueComment toComment(com.top_logic.tracker.github.client.model.IssueComment comment) {
		return new IssueComment(comment.getId().longValue(), login(comment.getUser()), comment.getBody(),
			instant(comment.getCreatedAt()));
	}

	private static String login(NullableSimpleUser user) {
		return user == null ? null : user.getLogin();
	}

	private static Instant instant(OffsetDateTime time) {
		return time == null ? null : time.toInstant();
	}

	private String owner() {
		return _repository.owner();
	}

	private String repo() {
		return _repository.repository();
	}

	private TopLogicException notFound(int number) {
		return new TopLogicException(
			com.top_logic.tracker.I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(name(), number));
	}

	/**
	 * The error of a failed request about an issue: the issue is not found if GitHub answers 404, or
	 * 410 for a deleted one.
	 */
	private TopLogicException notFoundOr(RequestFailure ex, int number) {
		if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND || ex.status() == HttpURLConnection.HTTP_GONE) {
			return notFound(number);
		}
		return _client.refusal(ex, name());
	}

	/**
	 * The error of a failed request about the issues of the repository. GitHub answers 404 if there is
	 * no such repository or the token cannot see it, and 410 if its issues are switched off.
	 */
	private TopLogicException noPlaceOr(RequestFailure ex) {
		if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND || ex.status() == HttpURLConnection.HTTP_GONE) {
			return _client.noPlace(_repository);
		}
		return _client.refusal(ex, name());
	}

}
