/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

import com.top_logic.basic.Logger;
import com.top_logic.basic.db.sql.QueryCancellation;
import com.top_logic.basic.sched.Timetable;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.HistoryManager;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.RefetchTimeout;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLObject;
import com.top_logic.model.duedate.DueDatePosition;
import com.top_logic.model.duedate.DueDateSource;
import com.top_logic.model.duedate.DueDates;
import com.top_logic.model.duedate.DueObject;
import com.top_logic.model.duedate.NextDueDate;
import com.top_logic.model.duedate.RemainingDates;
import com.top_logic.util.error.FailureWithValue;

/**
 * The work of a {@link DueDateTask} on one cluster node: determines the next date, and processes the
 * due objects, each in a transaction of its own.
 *
 * <p>
 * Does not know when it is called. The caller must make sure that at most one cluster node
 * {@link #run(BooleanSupplier) runs} at the same time. All methods must be called in a system context
 * without uncommitted changes.
 * </p>
 *
 * <h2>Repetition</h2>
 *
 * <p>
 * Without a remembered position, an object can still be due after a run, e.g. because its action has
 * failed. Such an object is processed again after the retry interval, or at
 * once, if it has been changed after the end of the run. For that, the number of the last commit at the
 * end of the run is stored for all cluster nodes. A change made by the run itself has a smaller number.
 * It is ignored on each node, no matter when the node gets to know it.
 * </p>
 *
 * @param <T>
 *        The type of the objects.
 */
class DueDateProcessor<T extends TLObject> {

	/** Date that stands for "no date". */
	static final long NO_DATE = Timetable.NO_DATE;

	private final String _name;

	private final KnowledgeBase _kb;

	private final DueDateStore _store;

	private final DueDateSource<T> _source;

	private final DueDates<T> _dates;

	private final Consumer<? super T> _action;

	private final DueDateFailureAction _onError;

	private final boolean _rememberPosition;

	private final long _retryInterval;

	private final LongSupplier _clock;

	/** The state on which {@link #_next} is based, <code>null</code> before the first calculation. */
	private volatile DueDateState _basis;

	/** @see #getNext(Map) */
	private long _next = NO_DATE;

	/**
	 * The objects changed since the last known run with the commit number of their last change.
	 */
	private final Map<ObjectKey, Long> _changes = new HashMap<>();

	/** The objects whose date cannot be calculated, and for which this has been logged. */
	private final Set<ObjectKey> _loggedFailures = new HashSet<>();

	/** The objects for which the failure action was executed, and whose action never succeeded since. */
	private final Set<ObjectKey> _reportedFailures = new HashSet<>();

	/**
	 * Creates a {@link DueDateProcessor}.
	 *
	 * @param name
	 *        Name for messages.
	 * @param kb
	 *        The {@link KnowledgeBase} with the objects.
	 * @param store
	 *        The state shared with the other cluster nodes.
	 * @param source
	 *        The objects and their dates.
	 * @param action
	 *        Processes a due object.
	 * @param onError
	 *        Reaction to a failure, or <code>null</code>.
	 * @param rememberPosition
	 *        Whether to store up to which position everything is done.
	 * @param retryInterval
	 *        The milliseconds from the start of a run until the objects it has left are processed again.
	 * @param clock
	 *        The current time.
	 */
	DueDateProcessor(String name, KnowledgeBase kb, DueDateStore store, DueDateSource<T> source,
			Consumer<? super T> action, DueDateFailureAction onError, boolean rememberPosition, long retryInterval,
			LongSupplier clock) {
		_name = name;
		_kb = kb;
		_store = store;
		_source = source;
		_dates = new DueDates<>(source);
		_action = action;
		_onError = onError;
		_rememberPosition = rememberPosition;
		_retryInterval = retryInterval;
		_clock = clock;
	}

	/**
	 * The position up to which everything is done, <code>null</code>, if there is none.
	 */
	DueDatePosition getPosition() {
		return _rememberPosition ? _store.load().done() : null;
	}

	/**
	 * Makes the current time the position, if there is none yet, so that the first run does not process
	 * dates of the past.
	 */
	void initPosition() {
		currentState();
	}

	/**
	 * Makes the current time the position. An uncompleted run is not continued.
	 */
	void skipToNow() {
		if (_rememberPosition) {
			DueDateState now = DueDateState.doneUpTo(now());
			_store.update(current -> now);
		}
	}

	/**
	 * {@link #skipToNow() Skips} everything until now, while the given condition holds.
	 *
	 * @param condition
	 *        Is checked in a way that a position set after the condition has ceased to hold is not
	 *        overwritten.
	 */
	void skipToNowIf(BooleanSupplier condition) {
		if (_rememberPosition) {
			DueDateState current = _store.load();
			if (condition.getAsBoolean()) {
				_store.replace(current, DueDateState.doneUpTo(now()));
			}
		}
	}

	/**
	 * Sets the position to the given time. Everything since then is processed again.
	 */
	void resetPosition(Date time) {
		HistoryManager history = _kb.getHistoryManager();
		DueDatePosition position =
			new DueDatePosition(time.getTime(), history.getRevisionAt(time.getTime()).getCommitNumber());
		_store.update(current -> DueDateState.doneUpTo(position));
	}

	/**
	 * Whether the state has been changed since the next date was calculated, e.g. by a run of another
	 * cluster node.
	 */
	boolean isOutdated() {
		DueDateState basis = _basis;
		return basis == null || !basis.equals(_store.load());
	}

	/**
	 * Determines the next date from all objects.
	 *
	 * @param changes
	 *        The objects changed since the last call with the commit number of their last change.
	 * @return The next date, {@link #NO_DATE}, if there is none.
	 */
	synchronized long getNext(Map<? extends T, Long> changes) {
		DueDateState stored = currentState();
		DueDateState state = effective(stored);
		addChanges(state, changes);

		Collection<? extends T> objects = _source.getObjects();
		Set<ObjectKey> keys = keys(objects);
		_changes.keySet().retainAll(keys);
		_loggedFailures.retainAll(keys);
		_reportedFailures.retainAll(keys);

		_next = first(state, objects, true);
		_basis = stored;
		return _next;
	}

	/**
	 * Determines the next date after a change of some objects.
	 *
	 * <p>
	 * Only the dates of these objects are calculated. If one of them is earlier than the next date
	 * known so far, it is checked, whether the object is among the {@link DueDateSource#getObjects()
	 * objects of the source}. If the date of a changed object is later than before, the next date is
	 * kept. Nothing is due then.
	 * </p>
	 *
	 * @param changes
	 *        See {@link #getNext(Map)}.
	 * @return The next date, {@link #NO_DATE}, if there is none.
	 */
	synchronized long getNextAfterChange(Map<? extends T, Long> changes) {
		DueDateState stored = currentState();
		if (!stored.equals(_basis)) {
			return getNext(changes);
		}
		DueDateState state = effective(stored);
		addChanges(state, changes);
		if (isEarlier(first(state, changes.keySet(), false))) {
			Set<ObjectKey> keys = keys(_source.getObjects());
			_changes.keySet().retainAll(keys);
			List<T> relevant = new ArrayList<>(changes.keySet());
			relevant.removeIf(object -> !keys.contains(object.tId()));
			long next = first(state, relevant, true);
			if (isEarlier(next)) {
				_next = next;
			}
		}
		return _next;
	}

	private boolean isEarlier(long date) {
		return date != NO_DATE && (_next == NO_DATE || date < _next);
	}

	/**
	 * The first date of the given objects that has to be processed.
	 *
	 * @param log
	 *        Whether to log failures that no run reports. Not for objects that may not belong to the
	 *        source.
	 */
	private long first(DueDateState state, Collection<? extends T> objects, boolean log) {
		if (!state.hasEndedRun()) {
			// Includes the objects that a run aborted by a crash has not reached. They are still due.
			return first(objects, state.done(), log);
		}

		List<T> changed = new ArrayList<>();
		List<T> unchanged = new ArrayList<>();
		for (T object : objects) {
			(_changes.containsKey(object.tId()) ? changed : unchanged).add(object);
		}
		long result = first(changed, state.done(), log);
		RemainingDates<T> remaining = _dates.getRemaining(unchanged, state.run().time());
		noteFailures(unchanged, List.of(), failed(remaining.reached()), log);
		if (remaining.next() != null) {
			result = min(result, remaining.next().getTime());
		}
		if (state.done() != null || !remaining.reached().isEmpty()) {
			result = min(result, state.run().time() + _retryInterval);
		}
		return result;
	}

	private long first(Collection<? extends T> objects, DueDatePosition done, boolean log) {
		NextDueDate<T> next = _dates.getNext(objects, done);
		noteFailures(objects, next.failures(), next.processedFailures(), log);
		if (!next.failures().isEmpty()) {
			// The failure is processed in a run.
			return _clock.getAsLong();
		}
		return next.date() == null ? NO_DATE : next.date().getTime();
	}

	/** The earlier one of two dates that can be {@link #NO_DATE}. */
	static long min(long date1, long date2) {
		return date1 == NO_DATE ? date2 : date2 == NO_DATE ? date1 : Math.min(date1, date2);
	}

	private static <T extends TLObject> List<DueObject<T>> failed(List<DueObject<T>> objects) {
		return objects.stream().filter(DueObject::isFailed).toList();
	}

	/**
	 * Logs the failures that no run reports, but only once until the calculation works again.
	 *
	 * @param objects
	 *        All objects whose date has been calculated.
	 * @param open
	 *        Those whose failure is going to be reported by a run.
	 * @param processed
	 *        Those whose failure counts as processed.
	 * @param log
	 *        Whether to log at all.
	 */
	private void noteFailures(Collection<? extends T> objects, List<DueObject<T>> open,
			List<DueObject<T>> processed, boolean log) {
		Set<ObjectKey> working = keys(objects);
		open.forEach(failure -> working.remove(failure.object().tId()));
		processed.forEach(failure -> working.remove(failure.object().tId()));
		_loggedFailures.removeAll(working);
		if (!log) {
			return;
		}
		for (DueObject<T> failure : processed) {
			if (_loggedFailures.add(failure.object().tId())) {
				logFailure(failure.object(), failure.failure());
			}
		}
	}

	private void logFailure(T object, Throwable failure) {
		Logger.error("Task '" + _name + "' failed for the object '" + object + "': " + failure.getMessage(), failure,
			DueDateProcessor.class);
	}

	/**
	 * Processes all objects that are due now, or continues the run that was not completed.
	 *
	 * <p>
	 * A problem with an object is logged and does not affect the others. This also holds for a problem
	 * that occurs after the stop of the run was requested. Only an object whose processing ends with
	 * the {@link CancelScope#isCancellation(Throwable) cancellation} is left to the next run.
	 * </p>
	 *
	 * @param stop
	 *        Whether the run should end early. Checked before each object.
	 */
	synchronized DueDateRun run(BooleanSupplier stop) {
		DueDateState state = effective(currentState());
		DueDatePosition run;
		if (_rememberPosition) {
			boolean resume = state.run() != null;
			run = resume ? state.run() : runPosition();
			String last = resume ? state.last() : null;
			state = _store.update(current -> new DueDateState(current.done(), run, last, 0));
		} else {
			run = runPosition();
		}

		boolean completed = false;
		try {
			ObjectKey last = state.lastKey(_kb.getMORepository());
			int processed = 0;
			int failed = 0;
			Throwable firstFailure = null;
			for (DueObject<T> due : _dates.getDue(run, state.done(), _rememberPosition ? last : null)) {
				if (isStopped(stop)) {
					return new DueDateRun(processed, failed, firstFailure);
				}
				T object = due.object();
				if (!object.tValid()) {
					continue;
				}
				try {
					if (process(object, run)) {
						processed++;
					}
				} catch (Throwable ex) {
					if (CancelScope.isCancellation(ex) && isStopped(stop)) {
						// The consequence of the stop. The object is processed in the next run.
						Logger.info("Task '" + _name + "' was stopped while processing '" + object + "'.", ex,
							DueDateProcessor.class);
						return new DueDateRun(processed, failed, firstFailure);
					}
					failed++;
					if (firstFailure == null) {
						firstFailure = ex;
					}
					// Not in the scope of the run: A stop, before or during the handling, would lose the
					// failure, since the object is not processed again with a position.
					try (ThreadLocalBinding<CancelScope>.Handle binding = CancelScope.bind(new CancelScope())) {
						handleFailure(object, ex);
					}
				}
			}
			completed = true;
			return new DueDateRun(processed, failed, firstFailure);
		} finally {
			storeEnd(run, completed);
		}
	}

	/**
	 * Whether the run should end.
	 *
	 * <p>
	 * A stop requested on another cluster node is only visible in the current data.
	 * </p>
	 */
	private boolean isStopped(BooleanSupplier stop) {
		try (ThreadLocalBinding<Boolean>.Handle noQueryCancel = QueryCancellation.suppress()) {
			updateSession();
			return stop.getAsBoolean();
		}
	}

	/**
	 * Processes the given object in a transaction of its own.
	 *
	 * @return <code>false</code>, if the object is no longer due, because it has been changed since the
	 *         start of the run.
	 */
	private boolean process(T object, DueDatePosition run) {
		ObjectKey key = object.tId();
		try (Transaction tx = _kb.beginTransaction(I18NConstants.PROCESSED_DUE_OBJECT__TASK.fill(_name))) {
			Date date = _source.getDueDate(object);
			if (date == null || date.getTime() > run.time()) {
				return false;
			}
			_action.accept(object);
			commitWithLast(tx, key);
		}
		_reportedFailures.remove(key);
		return true;
	}

	/**
	 * Commits the given transaction. With a position, this stores the given object as the last one
	 * processed. If nothing else has been changed, this is still a commit of its own.
	 */
	private void commitWithLast(Transaction tx, ObjectKey key) {
		if (_rememberPosition) {
			((CommitHandler) _kb).addCommittable(_store.storeLast(key));
		}
		tx.commit();
	}

	private void handleFailure(T object, Throwable failure) {
		ObjectKey key = object.tId();
		logFailure(object, failure);
		_loggedFailures.add(key);

		// With a position, each failure is processed only once anyway.
		boolean report = _onError != null && (_rememberPosition | _reportedFailures.add(key));
		if (report) {
			try {
				updateSession();
				try (Transaction tx = _kb.beginTransaction(I18NConstants.PROCESSED_FAILURE__TASK.fill(_name))) {
					if (object.tValid()) {
						_onError.onFailure(object, FailureWithValue.message(failure), FailureWithValue.value(failure),
							failure);
					}
					commitWithLast(tx, key);
				}
				return;
			} catch (Throwable ex) {
				Logger.error("The failure action of task '" + _name + "' failed for the object '" + object + "': "
					+ ex.getMessage(), ex, DueDateProcessor.class);
			}
		}
		if (_rememberPosition) {
			_store.update(current -> current.withLast(key));
		}
	}

	/**
	 * Makes the end of the run known to all cluster nodes.
	 */
	private void storeEnd(DueDatePosition run, boolean completed) {
		long end = _kb.getHistoryManager().getLastRevision();
		_store.update(current -> {
			if (!_rememberPosition) {
				return new DueDateState(null, run, null, end);
			}
			if (current.run() == null) {
				// The position has been moved during the run.
				return current;
			}
			if (completed) {
				return DueDateState.doneUpTo(run);
			}
			return new DueDateState(current.done(), run, current.last(), end);
		});
	}

	/**
	 * The stored state, with a position, if one is to be remembered. The session sees all data the
	 * state refers to.
	 */
	private DueDateState currentState() {
		DueDateState result = _store.load();
		if (_rememberPosition && result.done() == null) {
			_store.replace(result, DueDateState.doneUpTo(now()));
			result = _store.load();
		}
		if (result.newestRevision() > _kb.getHistoryManager().getLastRevision()) {
			// Written by another cluster node, whose commits have not arrived here.
			try {
				_kb.refetch();
			} catch (RefetchTimeout ex) {
				throw new KnowledgeBaseRuntimeException(ex);
			}
		}
		updateSession();
		return result;
	}

	/**
	 * The part of the given state that is relevant for this configuration.
	 *
	 * <p>
	 * The option to remember a position may have been switched off since the last run.
	 * </p>
	 */
	private DueDateState effective(DueDateState state) {
		if (_rememberPosition || state.done() == null) {
			return state;
		}
		return state.hasEndedRun() ? new DueDateState(null, state.run(), null, state.end()) : DueDateState.NONE;
	}

	private void addChanges(DueDateState state, Map<? extends T, Long> changes) {
		for (Entry<? extends T, Long> change : changes.entrySet()) {
			_changes.merge(change.getKey().tId(), change.getValue(), Math::max);
		}
		if (state.hasEndedRun()) {
			_changes.values().removeIf(commitNumber -> commitNumber <= state.end());
		} else if (_rememberPosition) {
			// The position decides.
			_changes.clear();
		}
	}

	/** The position for skipping everything up to the current time. */
	private DueDatePosition now() {
		return new DueDatePosition(_clock.getAsLong(), _kb.getHistoryManager().getLastRevision());
	}

	/** The position of a new run. The session sees exactly its revision. */
	private DueDatePosition runPosition() {
		return new DueDatePosition(_clock.getAsLong(), updateSession());
	}

	private long updateSession() {
		return _kb.getHistoryManager().updateSessionRevision();
	}

	private static Set<ObjectKey> keys(Collection<? extends TLObject> objects) {
		Set<ObjectKey> result = new HashSet<>();
		for (TLObject object : objects) {
			result.add(object.tId());
		}
		return result;
	}

}
