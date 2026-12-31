/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.meta.MORepository;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.model.duedate.DueDatePosition;

/**
 * What the cluster nodes have to know about the runs of a {@link DueDateTask}.
 *
 * @param done
 *        The remembered position up to which everything is done. <code>null</code>, if the task
 *        remembers no position, or has not been started yet.
 * @param run
 *        Without a position, the last run. With a position, the run that has not been completed. Its
 *        revision is the one at the start of the run.
 * @param last
 *        The {@link KBUtils#encodeCurrentKey(ObjectKey) key} of the object processed last in the
 *        uncompleted run, <code>null</code>, if there is none.
 * @param end
 *        The number of the last commit at the end of {@link #run()}. All changes made by the run have
 *        this or a smaller number. <code>0</code>, if the run is in progress or was aborted by a
 *        crash.
 */
record DueDateState(DueDatePosition done, DueDatePosition run, String last, long end) {

	/** The state before the first run. */
	static final DueDateState NONE = new DueDateState(null, null, null, 0);

	private static final char FIELD_SEPARATOR = ';';

	private static final char VALUE_SEPARATOR = '=';

	private static final char REVISION_SEPARATOR = '@';

	private static final String DONE = "done";

	private static final String RUN = "run";

	private static final String END = "end";

	private static final String LAST = "last";

	/** Everything up to the given position is done, there is no uncompleted run. */
	static DueDateState doneUpTo(DueDatePosition position) {
		return new DueDateState(position, null, null, 0);
	}

	/**
	 * Whether {@link #run()} has ended, but may have left due objects.
	 */
	boolean hasEndedRun() {
		return run != null && end != 0;
	}

	/**
	 * The newest revision this state refers to.
	 */
	long newestRevision() {
		long result = end;
		if (done != null) {
			result = Math.max(result, done.revision());
		}
		if (run != null) {
			result = Math.max(result, run.revision());
		}
		return result;
	}

	/**
	 * The state after the given object has been processed in the current run.
	 *
	 * <p>
	 * Has no effect, if the run has been given up meanwhile, because the position was moved.
	 * </p>
	 */
	DueDateState withLast(ObjectKey key) {
		return run == null ? this : new DueDateState(done, run, KBUtils.encodeCurrentKey(key), end);
	}

	/** Representation for the database, <code>null</code> for {@link #NONE}. */
	String encode() {
		List<String> fields = new ArrayList<>();
		addPosition(fields, DONE, done);
		addPosition(fields, RUN, run);
		if (end != 0) {
			fields.add(END + VALUE_SEPARATOR + end);
		}
		if (last != null) {
			// The name of the table is not restricted, therefore at the end.
			fields.add(LAST + VALUE_SEPARATOR + last);
		}
		return fields.isEmpty() ? null : String.join(String.valueOf(FIELD_SEPARATOR), fields);
	}

	private static void addPosition(List<String> fields, String name, DueDatePosition position) {
		if (position != null) {
			fields.add(name + VALUE_SEPARATOR + position.time() + REVISION_SEPARATOR + position.revision());
		}
	}

	/** Inverse operation of {@link #encode()}. */
	static DueDateState decode(String value) {
		if (value == null || value.isEmpty()) {
			return NONE;
		}
		DueDatePosition done = null;
		DueDatePosition run = null;
		String last = null;
		long end = 0;
		int start = 0;
		while (start < value.length()) {
			int nameEnd = value.indexOf(VALUE_SEPARATOR, start);
			if (nameEnd < 0) {
				throw invalid(value);
			}
			String name = value.substring(start, nameEnd);
			int fieldEnd = LAST.equals(name) ? -1 : value.indexOf(FIELD_SEPARATOR, nameEnd);
			if (fieldEnd < 0) {
				fieldEnd = value.length();
			}
			String field = value.substring(nameEnd + 1, fieldEnd);
			switch (name) {
				case DONE -> done = decodePosition(value, field);
				case RUN -> run = decodePosition(value, field);
				case END -> end = Long.parseLong(field);
				case LAST -> last = field;
				default -> throw invalid(value);
			}
			start = fieldEnd + 1;
		}
		return new DueDateState(done, run, last, end);
	}

	private static DueDatePosition decodePosition(String value, String field) {
		int separator = field.indexOf(REVISION_SEPARATOR);
		if (separator < 0) {
			throw invalid(value);
		}
		return new DueDatePosition(Long.parseLong(field.substring(0, separator)),
			Long.parseLong(field.substring(separator + 1)));
	}

	private static IllegalArgumentException invalid(String value) {
		return new IllegalArgumentException("Invalid stored state: " + value);
	}

	/**
	 * The key of the object processed last in the uncompleted run.
	 *
	 * @return <code>null</code>, if there is none, or its table does no longer exist.
	 */
	ObjectKey lastKey(MORepository tables) {
		if (last == null) {
			return null;
		}
		try {
			return KBUtils.decodeCurrentKey(tables, last);
		} catch (UnknownTypeException ex) {
			Logger.warn("The table of the object processed last does no longer exist: " + last, ex,
				DueDateState.class);
			return null;
		}
	}

}
