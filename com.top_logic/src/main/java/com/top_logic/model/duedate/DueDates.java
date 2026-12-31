/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.duedate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.TreeMap;

import com.top_logic.basic.thread.CancelScope;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.dob.util.MetaObjectUtils;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.Revision;
import com.top_logic.knowledge.wrap.WrapperHistoryUtils;
import com.top_logic.model.TLObject;
import com.top_logic.model.listen.ObjectObserver;
import com.top_logic.util.error.TopLogicException;

/**
 * Calculates from the data of the application, when something has to be done and for which objects.
 *
 * <p>
 * This class only calculates. It neither waits for a date nor processes an object, and it keeps no
 * state. An owner that wants to react at the date typically
 * </p>
 *
 * <ul>
 * <li>determines the {@link #getNext(DueDatePosition) next date} of all objects and waits for
 * it,</li>
 * <li>lets an {@link ObjectObserver} wake it up, to check whether one of the changed objects has an
 * {@link #getNext(Collection, DueDatePosition) earlier date},</li>
 * <li>processes the {@link #getDue(DueDatePosition, DueDatePosition, ObjectKey) due objects}, when
 * the date is reached.</li>
 * </ul>
 *
 * <h2>Position</h2>
 *
 * <p>
 * Whether an object has already been processed is either visible in its data, i.e. it has no date any
 * more, or the owner keeps the {@link DueDatePosition position} of its last run. With a position, an
 * object whose date is reached has to be processed, if
 * </p>
 *
 * <ul>
 * <li>the date is after the {@link DueDatePosition#time() time} of the position, or</li>
 * <li>the object was not yet due at that time according to the data of the
 * {@link DueDatePosition#revision() revision} of the position: It did not exist, had no date, or a
 * later one.</li>
 * </ul>
 *
 * <p>
 * Accordingly, an object whose date cannot be calculated has to be processed only once: It counts as
 * processed, if its date could not be calculated in the revision of the position either, see
 * {@link NextDueDate#processedFailures()}. An object whose date can be calculated now, but not in the
 * revision of the position, counts as processed up to the time of the position.
 * </p>
 *
 * <p>
 * An object that is due in a run, is given a later date before the run reaches it, and gets back its
 * former date after the run, is not processed: It was due at the time of the position, and everything
 * up to that time is done. To have it processed, give it a date after the position, or set the
 * position back to a time before its date.
 * </p>
 *
 * <h2>Context</h2>
 *
 * <p>
 * All methods evaluate the {@link DueDateSource} in the calling thread. The owner decides, whether
 * this is done in the context of the system or of a user. It must have updated the revision of the
 * session before, and must not have uncommitted changes. An instance can be used by several threads,
 * if its source can.
 * </p>
 *
 * @param <T>
 *        The type of the objects with dates.
 */
public class DueDates<T extends TLObject> {

	/**
	 * The fixed order, in which objects are processed: by their identifier, and by their table, if
	 * objects of different tables have the same identifier.
	 */
	private static final Comparator<ObjectKey> ORDER =
		((Comparator<ObjectKey>) KBUtils::compareKey).thenComparing(key -> key.getObjectType().getName());

	private final DueDateSource<T> _source;

	/**
	 * Creates {@link DueDates}.
	 *
	 * @param source
	 *        The objects and their dates.
	 */
	public DueDates(DueDateSource<T> source) {
		_source = source;
	}

	/**
	 * The first date of all objects of the source.
	 *
	 * @param done
	 *        What has already been processed. <code>null</code>, if this is only visible in the data.
	 *        In that case, all dates are considered.
	 */
	public NextDueDate<T> getNext(DueDatePosition done) {
		return getNext(_source.getObjects(), done);
	}

	/**
	 * The first date of the given objects.
	 *
	 * <p>
	 * It is not checked, whether the objects are among the {@link DueDateSource#getObjects() objects
	 * of the source}. The result may therefore be earlier than the {@link #getNext(DueDatePosition)
	 * next date of all objects}.
	 * </p>
	 *
	 * @param objects
	 *        The objects to consider, e.g. those that have changed.
	 * @param done
	 *        See {@link #getNext(DueDatePosition)}.
	 */
	public NextDueDate<T> getNext(Collection<? extends T> objects, DueDatePosition done) {
		Map<ObjectKey, DueObject<T>> dates = calculate(byKey(objects));
		List<DueObject<T>> processedFailures = new ArrayList<>();
		for (DueObject<T> object : dates.values()) {
			if (object.isFailed()) {
				processedFailures.add(object);
			}
		}

		Date first = null;
		List<DueObject<T>> failures = new ArrayList<>();
		for (DueObject<T> open : withoutDone(dates, done).values()) {
			if (open.isFailed()) {
				failures.add(open);
			} else if (first == null || open.date().before(first)) {
				first = open.date();
			}
		}
		processedFailures.removeAll(failures);
		return new NextDueDate<>(first, failures, processedFailures);
	}

	/**
	 * The dates of the given objects that are left after a run without a position.
	 *
	 * @param objects
	 *        The objects to consider.
	 * @param runTime
	 *        The time of the run. The run has processed the objects whose date was reached at this
	 *        time.
	 */
	public RemainingDates<T> getRemaining(Collection<? extends T> objects, long runTime) {
		Date next = null;
		List<DueObject<T>> reached = new ArrayList<>();
		for (DueObject<T> object : calculate(byKey(objects)).values()) {
			if (object.isFailed() || object.date().getTime() <= runTime) {
				reached.add(object);
			} else if (next == null || object.date().before(next)) {
				next = object.date();
			}
		}
		return new RemainingDates<>(next, reached);
	}

	/**
	 * The objects that have to be processed in a run.
	 *
	 * <p>
	 * With a position, the result only depends on the data of the revision of the run: If the
	 * processing was aborted, the same run can be continued later. An object that becomes due by a
	 * change during the run is not part of the result. It belongs to the next run, for which the
	 * position of this run is what has been done. Since an object may have changed since the start of
	 * the run, the owner must check again that it is due, before it processes the object.
	 * </p>
	 *
	 * @param run
	 *        The time and the revision of the run. Both must stay the same, when the run is
	 *        continued.
	 * @param done
	 *        What has been processed before the run. <code>null</code>, if this is only visible in the
	 *        data. In that case, the current data are used, not those of the revision of the run.
	 * @param lastProcessed
	 *        The object that was processed last in this run. Only the objects after it are returned.
	 *        The object may have been deleted meanwhile. <code>null</code> at the start of the run.
	 * @return The objects in a fixed order. This includes the objects whose date cannot be
	 *         calculated.
	 */
	public List<DueObject<T>> getDue(DueDatePosition run, DueDatePosition done, ObjectKey lastProcessed) {
		Map<ObjectKey, T> objects = byKey(_source.getObjects());
		if (lastProcessed != null) {
			objects.keySet().removeIf(key -> ORDER.compare(key, lastProcessed) <= 0);
		}

		Map<ObjectKey, DueObject<T>> result =
			done == null ? calculate(objects) : calculateIn(run.revision(), objects);
		result.values().removeIf(object -> !object.isFailed() && object.date().getTime() > run.time());
		return new ArrayList<>(withoutDone(result, done).values());
	}

	/**
	 * Removes the objects that have already been processed.
	 */
	private Map<ObjectKey, DueObject<T>> withoutDone(Map<ObjectKey, DueObject<T>> objects, DueDatePosition done) {
		if (done == null) {
			return objects;
		}

		Map<ObjectKey, T> candidates = new TreeMap<>(ORDER);
		for (Entry<ObjectKey, DueObject<T>> entry : objects.entrySet()) {
			DueObject<T> object = entry.getValue();
			checkHistory(entry.getKey());
			if (object.isFailed() || object.date().getTime() <= done.time()) {
				candidates.put(entry.getKey(), object.object());
			}
		}

		Map<ObjectKey, DueObject<T>> formerStates = calculateIn(done.revision(), candidates);
		objects.entrySet().removeIf(entry -> {
			DueObject<T> former = formerStates.get(entry.getKey());
			if (former == null) {
				// Not yet due at that time, or no candidate at all.
				return false;
			}
			if (entry.getValue().isFailed()) {
				return former.isFailed();
			}
			return former.isFailed() || former.date().getTime() <= done.time();
		});
		return objects;
	}

	/**
	 * Calculates the dates of the given objects.
	 *
	 * @return The objects that have a date, or whose date cannot be calculated.
	 */
	private Map<ObjectKey, DueObject<T>> calculate(Map<ObjectKey, T> objects) {
		return calculate(objects, objects);
	}

	/**
	 * Calculates the dates of the given objects in the given revision.
	 *
	 * @return The objects that exist in the given revision, and have a date there, or whose date
	 *         cannot be calculated there. {@link DueObject#object()} is the current object.
	 */
	private Map<ObjectKey, DueObject<T>> calculateIn(long commitNumber, Map<ObjectKey, T> objects) {
		if (objects.isEmpty()) {
			return new TreeMap<>(ORDER);
		}
		objects.keySet().forEach(DueDates::checkHistory);

		KnowledgeBase kb = objects.values().iterator().next().tKnowledgeBase();
		HistoryManager history = kb.getHistoryManager();
		if (commitNumber == history.getSessionRevision()) {
			return calculate(objects);
		}

		// When the history is compacted, the first remaining revision has the oldest known state.
		Revision revision = history.getRevision(Math.max(commitNumber, history.getFirstRevision()));
		Map<ObjectKey, T> versions = new HashMap<>();
		for (T version : WrapperHistoryUtils.getWrappers(revision, new ArrayList<>(objects.values()))) {
			versions.put(KBUtils.ensureHistoryContext(version.tId(), Revision.CURRENT_REV), version);
		}
		return calculate(objects, versions);
	}

	/**
	 * Calculates the dates from the given versions of the given objects.
	 */
	private Map<ObjectKey, DueObject<T>> calculate(Map<ObjectKey, T> objects, Map<ObjectKey, T> versions) {
		Map<ObjectKey, DueObject<T>> result = new TreeMap<>(ORDER);
		for (Entry<ObjectKey, T> entry : objects.entrySet()) {
			T version = versions.get(entry.getKey());
			if (version == null) {
				continue;
			}
			T object = entry.getValue();
			try {
				Date date = _source.getDueDate(version);
				if (date != null) {
					result.put(entry.getKey(), new DueObject<>(object, date, null));
				}
			} catch (RuntimeException | StackOverflowError ex) {
				if (CancelScope.isCurrentCancelled()) {
					// Not a problem of the object.
					throw ex;
				}
				result.put(entry.getKey(), new DueObject<>(object, null, ex));
			}
		}
		return result;
	}

	private Map<ObjectKey, T> byKey(Collection<? extends T> objects) {
		Map<ObjectKey, T> result = new TreeMap<>(ORDER);
		for (T object : objects) {
			if (object.tTransient()) {
				throw new TopLogicException(I18NConstants.ERROR_NOT_PERSISTENT__OBJECT.fill(object));
			}
			result.put(object.tId(), object);
		}
		return result;
	}

	private static void checkHistory(ObjectKey key) {
		MetaObject table = key.getObjectType();
		if (!MetaObjectUtils.isVersioned(table)) {
			throw new TopLogicException(I18NConstants.ERROR_NO_HISTORY__TABLE.fill(table.getName()));
		}
	}

}
