/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link IssueTracker} for tests without a server: it keeps the labels, issues, comments and
 * attachments of one place in memory.
 *
 * <p>
 * Issues are numbered from 1 in the order they are filed; the author of everything is
 * {@link #AUTHOR}. A test sets how the tracker treats attachments, and a
 * {@link #setFailure(TopLogicException) failure} every following operation reports.
 * </p>
 */
public class InMemoryTracker implements IssueTracker {

	/**
	 * The login of the user of the simulated credentials.
	 */
	public static final String AUTHOR = "reporter";

	private final String _url;

	private final String _place;

	private final List<String> _labels = new ArrayList<>();

	private final Map<Integer, Issue> _issues = new LinkedHashMap<>();

	private final Map<Integer, List<IssueComment>> _comments = new LinkedHashMap<>();

	private final Map<Integer, Map<String, BinaryData>> _attachments = new LinkedHashMap<>();

	private TopLogicException _failure;

	private boolean _external = true;

	private boolean _acceptsAttachments = true;

	private boolean _mayAttach = true;

	private long _maxAttachmentSize = Long.MAX_VALUE;

	private long _time = Instant.parse("2026-01-01T10:00:00Z").getEpochSecond();

	private long _commentId;

	/**
	 * Creates an {@link InMemoryTracker} without labels and issues.
	 *
	 * @param url
	 *        The URL of the simulated server, ending with a slash.
	 * @param place
	 *        See {@link #name()}.
	 */
	public InMemoryTracker(String url, String place) {
		_url = url;
		_place = place;
	}

	/**
	 * Sets the failure every following operation throws, {@code null} for none.
	 */
	public synchronized void setFailure(TopLogicException failure) {
		_failure = failure;
	}

	/**
	 * Sets {@link #isExternal()}.
	 */
	public synchronized void setExternal(boolean value) {
		_external = value;
	}

	@Override
	public synchronized boolean isExternal() {
		return _external;
	}

	/**
	 * Sets {@link #acceptsAttachments()}.
	 */
	public synchronized void setAcceptsAttachments(boolean value) {
		_acceptsAttachments = value;
	}

	/**
	 * Sets whether the simulated credentials may attach files.
	 */
	public synchronized void setMayAttach(boolean value) {
		_mayAttach = value;
	}

	/**
	 * Sets the size in bytes of the largest file the tracker accepts.
	 */
	public synchronized void setMaxAttachmentSize(long value) {
		_maxAttachmentSize = value;
	}

	/**
	 * The files attached to the issue of the given number, by their names in the tracker.
	 */
	public synchronized Map<String, BinaryData> attachments(int number) {
		return Map.copyOf(_attachments.getOrDefault(Integer.valueOf(number), Map.of()));
	}

	@Override
	public String name() {
		return _place;
	}

	@Override
	public String id() {
		return _url + _place;
	}

	@Override
	public synchronized List<String> labels() {
		checkFailure();
		return List.copyOf(_labels);
	}

	@Override
	public synchronized List<String> ensureLabels(List<IssueLabel> labels) {
		checkFailure();
		List<String> created = new ArrayList<>();
		for (IssueLabel label : labels) {
			if (!_labels.contains(label.name())) {
				_labels.add(label.name());
				created.add(label.name());
			}
		}
		return created;
	}

	@Override
	public synchronized List<Issue> list(IssueState state, List<String> labels, int page, int limit) {
		checkLabels(labels);
		return page(state, issue -> issue.labels().containsAll(labels), page, limit).stream()
			.map(issue -> new Issue(issue.number(), issue.title(), null, issue.labels(), issue.state(),
				issue.author(), issue.createdAt(), issue.updatedAt(), issue.webUrl()))
			.toList();
	}

	@Override
	public synchronized List<Issue> search(String text, IssueState state, int page, int limit) {
		checkFailure();
		String pattern = text.strip().toLowerCase(Locale.ROOT);
		return page(state, issue -> contains(issue.title(), pattern) || contains(issue.body(), pattern), page, limit);
	}

	private static boolean contains(String value, String pattern) {
		return value.toLowerCase(Locale.ROOT).contains(pattern);
	}

	private List<Issue> page(IssueState state, Predicate<Issue> filter, int page, int limit) {
		return _issues.values().stream()
			.filter(issue -> state == null || issue.state() == state)
			.filter(filter)
			.sorted(Comparator.comparingInt(Issue::number).reversed())
			.skip((page - 1L) * limit)
			.limit(limit)
			.toList();
	}

	@Override
	public synchronized Issue get(int number) {
		checkFailure();
		Issue issue = _issues.get(Integer.valueOf(number));
		if (issue == null) {
			throw new TopLogicException(
				I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(_place, Integer.valueOf(number)));
		}
		return issue;
	}

	@Override
	public synchronized List<IssueComment> comments(int number) {
		get(number);
		return List.copyOf(_comments.getOrDefault(Integer.valueOf(number), List.of()));
	}

	@Override
	public synchronized Issue create(String title, String body, List<String> labels) {
		checkLabels(labels);
		int number = _issues.size() + 1;
		Instant now = tick();
		Issue issue = new Issue(number, title, body, labels, IssueState.OPEN, AUTHOR, now, now,
			id() + "/issues/" + number);
		_issues.put(Integer.valueOf(number), issue);
		return issue;
	}

	@Override
	public synchronized IssueComment comment(int number, String body) {
		get(number);
		IssueComment comment = new IssueComment(++_commentId, AUTHOR, body, tick());
		_comments.computeIfAbsent(Integer.valueOf(number), n -> new ArrayList<>()).add(comment);
		return comment;
	}

	@Override
	public synchronized boolean acceptsAttachments() {
		checkFailure();
		return _acceptsAttachments;
	}

	@Override
	public synchronized IssueAttachment attach(int number, BinaryData file) {
		if (!acceptsAttachments()) {
			throw AttachmentException.notSupported(_place);
		}
		get(number);
		if (!_mayAttach) {
			throw AttachmentException.permissionDenied(_place, file.getName());
		}
		if (file.getSize() > _maxAttachmentSize) {
			throw AttachmentException.tooLarge(_place, file.getName());
		}
		Map<String, BinaryData> files = _attachments.computeIfAbsent(Integer.valueOf(number), n -> new LinkedHashMap<>());
		String name = file.getName();
		for (int n = 2; files.containsKey(name); n++) {
			name = n + "-" + file.getName();
		}
		files.put(name, file);
		return new IssueAttachment(name, id() + "/issues/" + number + "/" + name);
	}

	@Override
	public synchronized Issue update(int number, IssueChange change) {
		Issue issue = get(number);
		if (change.labels() != null) {
			checkLabels(change.labels());
		}
		Issue changed = new Issue(number,
			change.title() != null ? change.title() : issue.title(),
			change.body() != null ? change.body() : issue.body(),
			change.labels() != null ? change.labels() : issue.labels(),
			change.state() != null ? change.state() : issue.state(),
			issue.author(), issue.createdAt(), tick(), issue.webUrl());
		_issues.put(Integer.valueOf(number), changed);
		return changed;
	}

	private void checkLabels(List<String> labels) {
		List<String> unknown = unknownLabels(labels);
		if (!unknown.isEmpty()) {
			throw new TopLogicException(I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN
				.fill(String.join(", ", unknown), String.join(", ", _labels)));
		}
	}

	private void checkFailure() {
		if (_failure != null) {
			throw _failure;
		}
	}

	private Instant tick() {
		return Instant.ofEpochSecond(++_time);
	}

}
