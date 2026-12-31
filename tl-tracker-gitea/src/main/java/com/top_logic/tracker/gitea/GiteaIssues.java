/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.gitea;

import java.net.HttpURLConnection;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.AttachmentName;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.RepositoryPlace;
import com.top_logic.tracker.RequestFailure;
import com.top_logic.tracker.gitea.client.api.IssueApi;
import com.top_logic.tracker.gitea.client.model.Attachment;
import com.top_logic.tracker.gitea.client.model.Comment;
import com.top_logic.tracker.gitea.client.model.CreateIssueCommentOption;
import com.top_logic.tracker.gitea.client.model.CreateIssueOption;
import com.top_logic.tracker.gitea.client.model.CreateLabelOption;
import com.top_logic.tracker.gitea.client.model.EditIssueOption;
import com.top_logic.tracker.gitea.client.model.IssueLabelsOption;
import com.top_logic.tracker.gitea.client.model.Label;
import com.top_logic.tracker.gitea.client.model.User;
import com.top_logic.util.error.TopLogicException;

/**
 * The issues of a repository on Gitea as {@link IssueTracker}.
 *
 * <p>
 * Labels are those of the repository. Gitea refers to them by their IDs in a change, but by their
 * names in a list. A pull request has a number of the same sequence, but is no issue.
 * </p>
 */
class GiteaIssues implements IssueTracker {

	/** Value of the type of issues to list: no pull requests. */
	private static final String TYPE_ISSUES = "issues";

	/** Value of the state of issues to list: any state. */
	private static final String STATE_ALL = "all";

	/** Prefix of the color of a label. */
	private static final String COLOR_PREFIX = "#";

	private static final String LABEL_SEPARATOR = ",";

	private static final int HTTP_UNPROCESSABLE = 422;

	private final GiteaClient _client;

	private final RepositoryPlace _repository;

	/**
	 * Creates a {@link GiteaIssues}.
	 */
	GiteaIssues(GiteaClient client, RepositoryPlace repository) {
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
		return new ArrayList<>(labelIds().keySet());
	}

	/**
	 * The IDs of the labels of the repository by their names.
	 */
	private Map<String, Long> labelIds() {
		Map<String, Long> result = new LinkedHashMap<>();
		for (int page = 1;; page++) {
			int current = page;
			List<Label> labels;
			try {
				labels = _client.call(() -> _client.issues().issueListLabels(owner(), repo(), Integer.valueOf(current),
					Integer.valueOf(MAX_PAGE_SIZE)));
			} catch (RequestFailure ex) {
				throw noPlaceOr(ex);
			}
			if (labels == null) {
				return result;
			}
			for (Label label : labels) {
				result.putIfAbsent(label.getName(), label.getId());
			}
			if (labels.size() < MAX_PAGE_SIZE) {
				return result;
			}
		}
	}

	@Override
	public List<String> ensureLabels(List<IssueLabel> labels) {
		Map<String, Long> known = labelIds();
		List<String> created = new ArrayList<>();
		for (IssueLabel label : labels) {
			if (known.containsKey(label.name())) {
				continue;
			}
			CreateLabelOption option = new CreateLabelOption()
				.name(label.name())
				.color(COLOR_PREFIX + label.color())
				.description(label.description());
			try {
				_client.call(() -> _client.issues().issueCreateLabel(owner(), repo(), option));
				created.add(label.name());
			} catch (RequestFailure ex) {
				boolean concurrent = (ex.status() == HttpURLConnection.HTTP_CONFLICT || ex.status() == HTTP_UNPROCESSABLE)
					&& labelIds().containsKey(label.name());
				if (!concurrent) {
					throw noPlaceOr(ex);
				}
			}
		}
		return created;
	}

	@Override
	public List<Issue> list(IssueState state, List<String> labels, int page, int limit) {
		if (!labels.isEmpty()) {
			// Gitea would ignore a name it does not know.
			ids(labels);
		}
		return issues(state, labels.isEmpty() ? null : String.join(LABEL_SEPARATOR, labels), null, page, limit, false);
	}

	/**
	 * Searches with the index of the server, which also contains the comments.
	 */
	@Override
	public List<Issue> search(String text, IssueState state, int page, int limit) {
		return issues(state, null, text.strip(), page, limit, true);
	}

	private List<Issue> issues(IssueState state, String labels, String text, int page, int limit, boolean withBody) {
		String stateName = state == null ? STATE_ALL : state.getExternalName();
		List<com.top_logic.tracker.gitea.client.model.Issue> issues;
		try {
			issues = _client.call(() -> _client.issues().issueListIssues(owner(), repo(), stateName, labels, text,
				TYPE_ISSUES, null, null, null, null, null, null, Integer.valueOf(page),
				Integer.valueOf(Math.min(limit, MAX_PAGE_SIZE))));
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
		return issues == null ? List.of() : issues.stream().map(issue -> toIssue(issue, withBody)).toList();
	}

	@Override
	public Issue get(int number) {
		return toIssue(issue(number), true);
	}

	/**
	 * The issue of the given number as Gitea reports it.
	 *
	 * @throws TopLogicException
	 *         With {@link com.top_logic.tracker.I18NConstants#ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER} if the repository
	 *         has no issue of this number, also if it is the number of a pull request.
	 */
	private com.top_logic.tracker.gitea.client.model.Issue issue(int number) {
		com.top_logic.tracker.gitea.client.model.Issue issue;
		try {
			issue = _client.call(() -> _client.issues().issueGetIssue(owner(), repo(), Long.valueOf(number)));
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
		List<Comment> comments;
		try {
			comments = _client.call(() -> _client.issues().issueGetComments(owner(), repo(), Long.valueOf(number), null, null));
		} catch (RequestFailure ex) {
			throw notFoundOr(ex, number);
		}
		List<IssueComment> result = new ArrayList<>();
		if (comments != null) {
			for (Comment comment : comments) {
				result.add(toComment(comment));
			}
		}
		return result;
	}

	@Override
	public Issue create(String title, String body, List<String> labels) {
		// If the issues are switched off, Gitea would file one that nobody sees.
		_client.checkIssues(_repository);
		CreateIssueOption option = new CreateIssueOption()
			.title(title)
			.body(body)
			.labels(ids(labels));
		try {
			return toIssue(_client.call(() -> _client.issues().issueCreateIssue(owner(), repo(), option)), true);
		} catch (RequestFailure ex) {
			throw noPlaceOr(ex);
		}
	}

	@Override
	public IssueComment comment(int number, String body) {
		issue(number);
		try {
			return toComment(_client.call(() -> _client.issues().issueCreateComment(owner(), repo(), Long.valueOf(number),
				new CreateIssueCommentOption().body(body))));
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
			return !Boolean.FALSE
				.equals(_client.call(() -> _client.settings().getGeneralAttachmentSettings()).getEnabled());
		} catch (RequestFailure ex) {
			throw _client.refusal(ex, name());
		}
	}

	@Override
	public IssueAttachment attach(int number, BinaryData file) {
		issue(number);
		IssueApi upload = _client.issues(file);
		Attachment attachment;
		try {
			attachment = _client.call(() -> upload.issueCreateIssueAttachment(owner(), repo(), Long.valueOf(number),
				AttachmentName.of(file)));
		} catch (RequestFailure ex) {
			if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND) {
				// The issue exists, so it is the operation that is missing.
				throw AttachmentException.notSupported(name());
			}
			throw _client.attachmentRefusal(ex, name(), AttachmentName.of(file));
		}
		return new IssueAttachment(attachment.getName(), attachment.getBrowserDownloadUrl());
	}

	@Override
	public Issue update(int number, IssueChange change) {
		issue(number);
		List<Long> labels = change.labels() == null ? null : ids(change.labels());
		if (change.changesFields()) {
			// Unset lists are sent empty and would clear assignees and projects.
			EditIssueOption edit = new EditIssueOption()
				.assignees(null)
				.projects(null)
				.title(change.title())
				.body(change.body())
				.state(change.state() == null ? null : change.state().getExternalName());
			try {
				_client.call(() -> _client.issues().issueEditIssue(owner(), repo(), Long.valueOf(number), edit));
			} catch (RequestFailure ex) {
				throw notFoundOr(ex, number);
			}
		}
		if (labels != null) {
			IssueLabelsOption replace = new IssueLabelsOption().labels(new ArrayList<>(labels));
			try {
				_client.call(() -> _client.issues().issueReplaceLabels(owner(), repo(), Long.valueOf(number), replace));
			} catch (RequestFailure ex) {
				throw notFoundOr(ex, number);
			}
		}
		return get(number);
	}

	/**
	 * The IDs of the labels of the given names.
	 *
	 * @throws TopLogicException
	 *         With {@link com.top_logic.tracker.I18NConstants#ERROR_UNKNOWN_LABELS__LABELS_KNOWN} if the repository has
	 *         no label of one of the names.
	 */
	private List<Long> ids(List<String> labels) {
		if (labels.isEmpty()) {
			return new ArrayList<>();
		}
		Map<String, Long> known = labelIds();
		List<String> unknown = new ArrayList<>();
		List<Long> result = new ArrayList<>();
		for (String label : labels) {
			Long id = known.get(label);
			if (id == null) {
				unknown.add(label);
			} else {
				result.add(id);
			}
		}
		if (!unknown.isEmpty()) {
			throw new TopLogicException(com.top_logic.tracker.I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN
				.fill(String.join(", ", unknown), String.join(", ", known.keySet())));
		}
		return result;
	}

	private Issue toIssue(com.top_logic.tracker.gitea.client.model.Issue issue, boolean withBody) {
		List<String> labels = new ArrayList<>();
		if (issue.getLabels() != null) {
			for (Label label : issue.getLabels()) {
				labels.add(label.getName());
			}
		}
		boolean closed = issue.getState() != null
			&& IssueState.CLOSED.getExternalName().equals(issue.getState().getValue());
		return new Issue(issue.getNumber().intValue(), issue.getTitle(), withBody ? issue.getBody() : null, labels,
			closed ? IssueState.CLOSED : IssueState.OPEN, login(issue.getUser()), instant(issue.getCreatedAt()),
			instant(issue.getUpdatedAt()), issue.getHtmlUrl());
	}

	private static IssueComment toComment(Comment comment) {
		return new IssueComment(comment.getId().longValue(), login(comment.getUser()), comment.getBody(),
			instant(comment.getCreatedAt()));
	}

	private static String login(User user) {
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
	 * The error of a failed request about an issue: the issue is not found if Gitea answers 404.
	 */
	private TopLogicException notFoundOr(RequestFailure ex, int number) {
		if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND) {
			return notFound(number);
		}
		return _client.refusal(ex, name());
	}

	/**
	 * The error of a failed request about the issues of the repository. Gitea answers 404 if there is
	 * no such repository, the credentials cannot see it, or its issues are switched off.
	 */
	private TopLogicException noPlaceOr(RequestFailure ex) {
		if (ex.status() == HttpURLConnection.HTTP_NOT_FOUND) {
			return _client.noPlace(_repository);
		}
		return _client.refusal(ex, name());
	}

}
