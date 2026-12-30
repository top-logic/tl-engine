/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.util.error.TopLogicException;

/**
 * The issues of one place of an issue tracker, e.g. of a repository, a project or a component,
 * reached with the credentials of a connection (see {@link TrackerProvider#tracker(String)}).
 *
 * <p>
 * An {@link IssueTracker} reaches the issues of its {@link #name() place} only: the issue of
 * another place is not found, also if the tracker numbers the issues of all its places together.
 * Labels are named by their names; a request naming a label the tracker does not take
 * ({@link #unknownLabels(List)}) is refused with
 * {@link I18NConstants#ERROR_UNKNOWN_LABELS__LABELS_KNOWN} before the tracker changes anything.
 * Pull requests are no issues.
 * </p>
 *
 * <p>
 * An operation that fails reports the failure as {@link TopLogicException}:
 * </p>
 * <ul>
 * <li>{@link I18NConstants#ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER}: the place has no such issue.</li>
 * <li>{@link I18NConstants#ERROR_NO_PLACE__TRACKER_PLACE}: the tracker has no such place, or the
 * place has no issues.</li>
 * <li>{@link I18NConstants#ERROR_CREDENTIALS_UNAVAILABLE__TRACKER}: the credentials of the
 * connection cannot be read, e.g. because their secret is missing.</li>
 * <li>{@link I18NConstants#ERROR_AUTHENTICATION_FAILED__TRACKER}: the tracker rejects the
 * credentials.</li>
 * <li>{@link I18NConstants#ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM}: the credentials do not
 * permit the operation.</li>
 * <li>{@link I18NConstants#ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM}: the tracker does not
 * answer.</li>
 * <li>{@link I18NConstants#ERROR_TRACKER_FAILED__TRACKER_PROBLEM}: any other failure.</li>
 * <li>{@link AttachmentException}: the tracker does not attach a file.</li>
 * </ul>
 *
 * <p>
 * The requests are sent from the calling thread; an {@link IssueTracker} can be used by several
 * threads.
 * </p>
 */
public interface IssueTracker {

	/**
	 * The largest page of issues a tracker answers, see {@link #list(IssueState, List, int, int)}
	 * and {@link #search(String, IssueState, int, int)}.
	 */
	int MAX_PAGE_SIZE = 50;

	/**
	 * The name of the place whose issues the tracker reaches, for a user and the log, e.g. the full
	 * name of a repository or the key of a project; no secret.
	 */
	String name();

	/**
	 * Identifies the tracker among the trackers of all connections, e.g. by the URL of its place; no
	 * secret.
	 */
	String id();

	/**
	 * Whether the issues are stored outside of this application, so that a text written into an issue
	 * leaves it.
	 *
	 * <p>
	 * A tracker keeping its issues in this application, e.g. as objects of its model, answers
	 * <code>false</code>.
	 * </p>
	 */
	default boolean isExternal() {
		return true;
	}

	/**
	 * The names of the labels an issue of the place can have.
	 */
	List<String> labels();

	/**
	 * The given names of labels the tracker does not take.
	 *
	 * <p>
	 * By default those that are not among the {@link #labels() labels of the place}. A tracker whose
	 * labels are free text, e.g. keywords, takes every name it can store as a label.
	 * </p>
	 *
	 * @param names
	 *        Names of labels.
	 * @return The names the tracker does not take, each once, in the given order; empty if it takes
	 *         all.
	 */
	default List<String> unknownLabels(List<String> names) {
		List<String> known = labels();
		List<String> result = new ArrayList<>();
		for (String name : names) {
			if (!known.contains(name) && !result.contains(name)) {
				result.add(name);
			}
		}
		return result;
	}

	/**
	 * Creates the given labels unless the place has a label of their name, so the call can be
	 * repeated.
	 *
	 * <p>
	 * A tracker whose labels are free text has nothing to create and answers an empty list.
	 * </p>
	 *
	 * @return The names of the labels created.
	 */
	List<String> ensureLabels(List<IssueLabel> labels);

	/**
	 * A page of the issues of the place, newest first, without their
	 * {@link Issue#body() descriptions}.
	 *
	 * @param state
	 *        The state of the issues, {@code null} for issues in any state.
	 * @param labels
	 *        Names of labels the issues all have; empty for no condition.
	 * @param page
	 *        The number of the page, starting with 1.
	 * @param limit
	 *        The number of issues of a page, at most {@link #MAX_PAGE_SIZE}.
	 * @return The issues of the page, fewer than the limit on the last one.
	 */
	List<Issue> list(IssueState state, List<String> labels, int page, int limit);

	/**
	 * A page of the issues whose title or {@link Issue#body() description} contains the given text,
	 * with their descriptions.
	 *
	 * <p>
	 * The text is not case-sensitive and has no syntax: a character with a meaning in the query
	 * language of the tracker, e.g. a quote, is part of the text or separates its words, but never
	 * changes the query. A tracker with a word index finds the issues containing all words of the
	 * text, also if they are not next to each other. It may need them all in the title or all in the
	 * description, and may find an issue by its comments. The order of the issues is up to the
	 * tracker, e.g. by relevance; it is the same for all pages.
	 * </p>
	 *
	 * @param text
	 *        The text to search for, not blank.
	 * @param state
	 *        The state of the issues, {@code null} for issues in any state.
	 * @param page
	 *        The number of the page, starting with 1.
	 * @param limit
	 *        The number of issues of a page, at most {@link #MAX_PAGE_SIZE}.
	 * @return The issues of the page, fewer than the limit on the last one; empty if there is none.
	 */
	List<Issue> search(String text, IssueState state, int page, int limit);

	/**
	 * The issue of the given number with its description.
	 */
	Issue get(int number);

	/**
	 * The comments on the issue of the given number, oldest first.
	 */
	List<IssueComment> comments(int number);

	/**
	 * Files an open issue.
	 *
	 * @param title
	 *        The title.
	 * @param body
	 *        The description, empty for none.
	 * @param labels
	 *        Names of labels the issue gets.
	 * @return The issue filed.
	 */
	Issue create(String title, String body, List<String> labels);

	/**
	 * Comments on the issue of the given number.
	 *
	 * @return The comment.
	 */
	IssueComment comment(int number, String body);

	/**
	 * Whether the tracker takes files attached to issues.
	 *
	 * <p>
	 * {@code false} means that {@link #attach(int, BinaryData)} refuses every file with
	 * {@link AttachmentException.Reason#NOT_SUPPORTED}, because the kind of tracker has no
	 * attachments or because they are switched off on the server. {@code true} is no promise for a
	 * certain file, which the tracker may refuse for its size, its type or a missing permission.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the server has to be asked and does not answer.
	 */
	boolean acceptsAttachments();

	/**
	 * Attaches a file to the issue of the given number.
	 *
	 * <p>
	 * A file already attached under the same name is kept.
	 * </p>
	 *
	 * @param number
	 *        The number of the issue.
	 * @param file
	 *        The content with its name and content type.
	 * @return The attachment, with the name the tracker keeps it under.
	 * @throws AttachmentException
	 *         If the tracker takes no attachments, refuses this file, or does not confirm that it
	 *         attached it; see {@link AttachmentException#getReason()}.
	 */
	IssueAttachment attach(int number, BinaryData file);

	/**
	 * Changes the issue of the given number.
	 *
	 * @return The issue after the change.
	 */
	Issue update(int number, IssueChange change);

}
