/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.model.duedate.DueDatePosition;

/**
 * What a client of an event stream has received.
 *
 * <p>
 * The client gets the {@link #encode() encoded} position as identifier of each event and sends the last
 * one when it connects again. Everything after the position is still to be sent.
 * </p>
 *
 * <p>
 * The encoded position is not encrypted. The client must only get a position whose objects it has
 * received an event about, see {@link EventStream}.
 * </p>
 *
 * @param time
 *        The time at which the position was reached.
 * @param changes
 *        The last change that is done.
 * @param dates
 *        The time and revision up to which all dates are done.
 * @param run
 *        The part of the dates after {@link #dates()} that is being processed, <code>null</code>, if
 *        there is none.
 */
record StreamPosition(long time, ChangePosition changes, DueDatePosition dates, DateRun run) {

	/**
	 * The last change that is done.
	 *
	 * @param revision
	 *        All changes of the revisions before are done.
	 * @param object
	 *        The changed object. All changes of the revision up to this object in the order of
	 *        {@link KBUtils#KEY_ORDER} are done. <code>null</code>, if all changes of the revision are
	 *        done.
	 * @param source
	 *        The name of the last event source for the object that is done, <code>null</code>, if there
	 *        is no object.
	 */
	record ChangePosition(long revision, ObjectKey object, String source) {

		/** All changes up to the given revision are done. */
		static ChangePosition upTo(long revision) {
			return new ChangePosition(revision, null, null);
		}

	}

	/**
	 * An uncompleted run through the reached dates.
	 *
	 * @param target
	 *        The time and revision of the run.
	 * @param source
	 *        The event source being processed. The sources before are done. <code>null</code> for the
	 *        first one.
	 * @param object
	 *        The last object of the source that is done, <code>null</code>, if there is none.
	 */
	record DateRun(DueDatePosition target, String source, ObjectKey object) {
		// Pure data.
	}

	/** Longest accepted encoded position. Names and identifiers in a position are much shorter. */
	private static final int MAX_LENGTH = 2048;

	private static final String VERSION = "1";

	private static final char SEPARATOR = '.';

	private static final Pattern FORMAT = Pattern.compile(
		VERSION + "\\.([0-9]{1,18})" // time
			+ "\\.([0-9]{1,18})\\.(?:([\\w-]+)\\.([\\w-]+)|\\.)" // changes
			+ "\\.([0-9]{1,18})\\.([0-9]{1,18})" // dates
			+ "(?:\\.([0-9]{1,18})\\.([0-9]{1,18})\\.([\\w-]*)\\.([\\w-]*))?"); // run

	/** Everything up to the given position is done. */
	static StreamPosition upTo(DueDatePosition position) {
		return new StreamPosition(position.time(), ChangePosition.upTo(position.revision()), position, null);
	}

	StreamPosition at(long newTime) {
		return new StreamPosition(newTime, changes, dates, run);
	}

	StreamPosition withChanges(ChangePosition newChanges) {
		return new StreamPosition(time, newChanges, dates, run);
	}

	StreamPosition withDates(DueDatePosition newDates) {
		return new StreamPosition(time, changes, newDates, null);
	}

	StreamPosition withRun(DateRun newRun) {
		return new StreamPosition(time, changes, dates, newRun);
	}

	/**
	 * The newest revision this position refers to.
	 */
	long newestRevision() {
		long result = Math.max(changes.revision(), dates.revision());
		return run == null ? result : Math.max(result, run.target().revision());
	}

	/**
	 * The oldest revision this position refers to.
	 */
	long oldestRevision() {
		return Math.min(changes.revision(), dates.revision());
	}

	/**
	 * Representation that a client sends back unchanged. Contains no character with a special meaning.
	 *
	 * @see #decode(String, MORepository)
	 */
	String encode() {
		StringBuilder result = new StringBuilder(VERSION);
		append(result, time);
		append(result, changes.revision());
		append(result, encodeKey(changes.object()));
		append(result, encodeText(changes.source()));
		append(result, dates.time());
		append(result, dates.revision());
		if (run != null) {
			append(result, run.target().time());
			append(result, run.target().revision());
			append(result, encodeText(run.source()));
			append(result, encodeKey(run.object()));
		}
		return result.toString();
	}

	private static void append(StringBuilder result, Object value) {
		result.append(SEPARATOR).append(value);
	}

	/**
	 * Inverse operation of {@link #encode()}.
	 *
	 * @param encoded
	 *        The text received from the client.
	 * @param tables
	 *        The tables of the objects.
	 * @return <code>null</code>, if the text is not a valid position.
	 */
	static StreamPosition decode(String encoded, MORepository tables) {
		if (encoded.length() > MAX_LENGTH) {
			return null;
		}
		Matcher matcher = FORMAT.matcher(encoded);
		if (!matcher.matches()) {
			return null;
		}
		try {
			ChangePosition changes =
				new ChangePosition(number(matcher, 2), decodeKey(matcher.group(3), tables), decodeText(matcher.group(4)));
			DueDatePosition dates = new DueDatePosition(number(matcher, 5), number(matcher, 6));
			DateRun run = null;
			if (matcher.group(7) != null) {
				run = new DateRun(new DueDatePosition(number(matcher, 7), number(matcher, 8)),
					decodeText(matcher.group(9)), decodeKey(matcher.group(10), tables));
				if (run.object() != null && run.source() == null) {
					return null;
				}
			}
			return new StreamPosition(number(matcher, 1), changes, dates, run);
		} catch (IllegalArgumentException | UnknownTypeException ex) {
			return null;
		}
	}

	private static long number(Matcher matcher, int group) {
		return Long.parseLong(matcher.group(group));
	}

	private static String encodeKey(ObjectKey key) {
		return key == null ? "" : encodeText(KBUtils.encodeCurrentKey(key));
	}

	private static ObjectKey decodeKey(String encoded, MORepository tables) throws UnknownTypeException {
		String key = decodeText(encoded);
		return key == null ? null : KBUtils.decodeCurrentKey(tables, key);
	}

	private static String encodeText(String text) {
		return text == null ? ""
			: Base64.getUrlEncoder().withoutPadding().encodeToString(text.getBytes(StandardCharsets.UTF_8));
	}

	private static String decodeText(String encoded) {
		return encoded == null || encoded.isEmpty() ? null
			: new String(Base64.getUrlDecoder().decode(encoded), StandardCharsets.UTF_8);
	}

}
