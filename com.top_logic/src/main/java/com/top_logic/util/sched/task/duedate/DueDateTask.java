/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched.task.duedate;

import java.util.Collection;
import java.util.Date;
import java.util.Map;

import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadLocalBinding;
import com.top_logic.basic.util.ResKey;
import com.top_logic.dob.MetaObject;
import com.top_logic.dob.ex.UnknownTypeException;
import com.top_logic.dob.util.MetaObjectUtils;
import com.top_logic.knowledge.service.KBUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.mig.html.layout.GlobalModelEventForwarder;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.duedate.DueDatePosition;
import com.top_logic.model.duedate.DueDateSource;
import com.top_logic.model.duedate.DueDates;
import com.top_logic.model.listen.ObjectObserver;
import com.top_logic.model.listen.ObjectObserver.Changes;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.CompatibilityService;
import com.top_logic.util.sched.Scheduler;
import com.top_logic.util.sched.task.DataDrivenTask;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.TaskState;
import com.top_logic.util.sched.task.composite.CompositeTask;
import com.top_logic.util.sched.task.impl.TaskImpl;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.result.TaskResult.ResultType;
import com.top_logic.util.sched.task.schedule.DataDrivenSchedule;
import com.top_logic.util.sched.task.schedule.NeverSchedule;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Task that starts at the earliest date given by the data of the application, and processes each
 * object whose date is reached.
 *
 * <p>
 * The task runs on one node of the cluster at a time. When an object is changed, the start is moved
 * forward, if the object has an earlier date. A date that becomes later or disappears leaves the
 * start unchanged, the run then finds nothing to do. A date that depends on another object is noticed
 * at the latest after the {@link com.top_logic.util.sched.Scheduler.SchedulerConfig#getPollingInterval()
 * safety interval} of the {@link Scheduler}.
 * </p>
 *
 * <p>
 * Configured {@link com.top_logic.util.sched.task.Task.Config#getSchedules() schedules} work in
 * addition to the dates of the data: At such a time, the task also runs and processes what is due.
 * Without schedules, only the dates of the data start the task.
 * </p>
 *
 * <p>
 * Each object is processed in a transaction of its own. A failure is logged and does not affect the
 * other objects. The run then ends with the result {@link ResultType#FAILURE}.
 * </p>
 *
 * <p>
 * A stop request ends the run after the current object. An object whose processing is aborted by the
 * request is processed in the next run. The result is {@link ResultType#CANCELED}, or
 * {@link ResultType#FAILURE}, if there was a failure before or while stopping.
 * </p>
 *
 * <p>
 * Dates that have passed while the application was not running, in maintenance mode, or while the
 * {@link Scheduler} was suspended are processed afterwards.
 * </p>
 *
 * <h2>What is done</h2>
 *
 * <p>
 * By default, the data must show what is done: An object that has been processed must no longer have a
 * reached date. An object that is still due after a run is processed again after the safety interval,
 * or at once when it is changed. After activating an inactive task, everything that is still due is
 * processed.
 * </p>
 *
 * <p>
 * With {@link Config#getRememberPosition()}, the task stores up to when everything is done, see
 * {@link DueDates}. Each date is then processed once, also if the processing has failed. The first
 * start begins with the current time. Dates that pass while the task is inactive are skipped. An
 * aborted run is continued after the object processed last. An administrator can
 * {@link #resetPosition(Date) reset} the position to process everything since then again.
 * </p>
 *
 * <h2>Child of a composite task</h2>
 *
 * <p>
 * As a child of a {@link CompositeTask}, the task does not start at a date of its own. It processes
 * what is due, when the {@link CompositeTask} runs it.
 * </p>
 *
 * @param <T>
 *        The type of the objects.
 * @param <C>
 *        The type of the configuration.
 */
public abstract class DueDateTask<T extends TLObject, C extends DueDateTask.Config<?>> extends TaskImpl<C>
		implements DataDrivenTask {

	/**
	 * Configuration options for {@link DueDateTask}.
	 */
	public interface Config<I extends DueDateTask<?, ?>> extends TaskImpl.Config<I> {

		/** Configuration name for {@link #getRememberPosition()}. */
		String REMEMBER_POSITION = "remember-position";

		/** Configuration name for {@link #getOnError()}. */
		String ON_ERROR = "on-error";

		/**
		 * Whether the task stores up to when everything is done.
		 *
		 * <p>
		 * If set, each date is processed once, e.g. for a reminder. The objects must have a history.
		 * Dates that pass while the task is inactive are skipped.
		 * </p>
		 *
		 * <p>
		 * If not set, the data must show what is done: Processing an object must remove its date or move
		 * it to the future. An object that is still due is processed again and again.
		 * </p>
		 */
		@Name(REMEMBER_POSITION)
		boolean getRememberPosition();

		/**
		 * What happens, if an object cannot be processed.
		 *
		 * <p>
		 * If not set, the failure is only logged. If the task does not remember its position, the
		 * reaction happens only for the first failure of an object, until the object is processed
		 * successfully.
		 * </p>
		 */
		@Name(ON_ERROR)
		@Nullable
		PolymorphicConfiguration<? extends DueDateFailureAction> getOnError();

	}

	/**
	 * Prefix of the key of the cluster-wide entry with the {@link DueDateState}, followed by the name
	 * of the task.
	 */
	private static final String STATE_PROPERTY = DueDateTask.class.getName() + "#state.";

	private final boolean _rememberPosition;

	private final DueDateFailureAction _onError;

	/** Guards the fields for the calculation of the next date. */
	private final Object _requestLock = new Object();

	/**
	 * Makes sure that an older calculation does not overwrite the result of a later one. Application
	 * code runs while it is held, therefore it is never requested by the dispatch thread.
	 */
	private final Object _calculationLock = new Object();

	/** Whether the next date of all objects is to be calculated. */
	private boolean _scheduleRequested;

	/** Whether the objects have been changed that are observed. */
	private boolean _changed;

	/** Whether a thread is processing the requests. */
	private boolean _calculating;

	private boolean _running;

	private boolean _detached = true;

	private ObjectObserver _observer;

	private DueDateProcessor<T> _processor;

	private volatile long _nextDueDate = SchedulingAlgorithm.NO_SCHEDULE;

	/** The next date of the {@link #getSchedulingAlgorithm() schedule}. */
	private volatile long _nextScheduled = SchedulingAlgorithm.NO_SCHEDULE;

	/**
	 * Creates a {@link DueDateTask} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public DueDateTask(InstantiationContext context, C config) {
		super(context, config);
		_rememberPosition = config.getRememberPosition();
		_onError = context.getInstance(config.getOnError());
	}

	/**
	 * The types of the objects whose changes can lead to a new date.
	 *
	 * <p>
	 * Called after each evaluation of {@link #getObjects()}.
	 * </p>
	 */
	protected abstract Collection<? extends TLStructuredType> getObservedTypes();

	/**
	 * The objects that can have a date.
	 *
	 * @see DueDateSource#getObjects()
	 */
	protected abstract Collection<? extends T> getObjects();

	/**
	 * The date at which the given object is to be processed.
	 *
	 * @return <code>null</code>, if there is nothing to do for the object.
	 *
	 * @see DueDateSource#getDueDate(TLObject)
	 */
	protected abstract Date getDueDate(T object);

	/**
	 * Processes the given object whose date is reached.
	 *
	 * <p>
	 * Called in a transaction of its own that is committed afterwards.
	 * </p>
	 */
	protected abstract void process(T object);

	/** The {@link KnowledgeBase} with the objects. */
	private static KnowledgeBase kb() {
		return PersistencyLayer.getKnowledgeBase();
	}

	/**
	 * Runs only once in the cluster, since the action changes shared data or has external effects.
	 */
	@Override
	public boolean isNodeLocal() {
		return false;
	}

	@Override
	protected void onAttachToScheduler() {
		super.onAttachToScheduler();
		DueDateProcessor<T> processor = createProcessor(getScheduler().get().getPollingInterval());
		synchronized (_requestLock) {
			_processor = processor;
			_detached = false;
		}
	}

	private DueDateProcessor<T> createProcessor(long retryInterval) {
		DueDateStore store = new DueDateStore(KBUtils.getConnectionPool(kb()), STATE_PROPERTY + getName());
		DueDateSource<T> source = new DueDateSource<>() {
			@Override
			public Collection<? extends T> getObjects() {
				return DueDateTask.this.getObjects();
			}

			@Override
			public Date getDueDate(T object) {
				return DueDateTask.this.getDueDate(object);
			}
		};
		return new DueDateProcessor<>(getName(), kb(), store, source, this::process, _onError, _rememberPosition,
			retryInterval, this::now);
	}

	@Override
	protected void onDetachFromScheduler() {
		ObjectObserver observer;
		synchronized (_requestLock) {
			_detached = true;
			_scheduleRequested = false;
			_changed = false;
			observer = _observer;
			_observer = null;
		}
		if (observer != null) {
			observer.close();
		}
		super.onDetachFromScheduler();
	}

	private DueDateProcessor<T> processor() {
		DueDateProcessor<T> result = processorOrNull();
		if (result == null) {
			throw new IllegalStateException("Task '" + getName() + "' is not attached to a scheduler.");
		}
		return result;
	}

	private DueDateProcessor<T> processorOrNull() {
		synchronized (_requestLock) {
			return _processor;
		}
	}

	@Override
	public void requestSchedule() {
		synchronized (_requestLock) {
			_scheduleRequested = true;
			startCalculation();
		}
	}

	/** Called by the {@link ObjectObserver} in the committing thread. */
	private void notifyChange() {
		synchronized (_requestLock) {
			_changed = true;
			startCalculation();
		}
	}

	/**
	 * Starts a thread for the open requests.
	 *
	 * <p>
	 * The thread ends, when there are no more requests. It does not come from a shared pool, because
	 * the application code it evaluates may block for a long time.
	 * </p>
	 */
	private void startCalculation() {
		if (_calculating || _running || _detached) {
			return;
		}
		_calculating = true;
		Thread thread = new Thread(this::processRequests, "Dates of task " + getName());
		thread.setDaemon(true);
		thread.start();
	}

	private void processRequests() {
		while (true) {
			boolean all;
			synchronized (_requestLock) {
				if (_detached || _running || !(_scheduleRequested || _changed)) {
					_calculating = false;
					return;
				}
				all = _scheduleRequested;
				_scheduleRequested = false;
				_changed = false;
			}
			updateSchedule(all);
		}
	}

	/**
	 * Calculates the next date and passes it to the {@link Scheduler}.
	 *
	 * @param all
	 *        Whether to consider all objects, or only the changed ones.
	 */
	private void updateSchedule(boolean all) {
		Scheduler scheduler = getScheduler().getElse(null);
		if (scheduler == null) {
			return;
		}
		try {
			ThreadContext.inSystemContext(DueDateTask.class, () -> {
				if (scheduler.isTopLevel(this)) {
					synchronized (_calculationLock) {
						_nextDueDate = calculateNext(all);
					}
				} else {
					processor().initPosition();
				}
			});
		} catch (Throwable ex) {
			if (isDetached()) {
				Logger.info("Calculating the next date of task '" + getName() + "' was aborted by the shutdown.", ex,
					DueDateTask.class);
				return;
			}
			// Repeated at the latest after the safety interval. A date known before remains valid, but one
			// that is already reached must not be kept. Otherwise, a task whose objects cannot be
			// determined would run without a break.
			if (_nextDueDate <= now()) {
				_nextDueDate = SchedulingAlgorithm.NO_SCHEDULE;
			}
			Logger.error("Failed to calculate the next date of task '" + getName() + "': " + ex.getMessage(), ex,
				DueDateTask.class);
		}
		scheduler.scheduleChanged(this);
	}

	private boolean isDetached() {
		synchronized (_requestLock) {
			return _detached;
		}
	}

	private long calculateNext(boolean all) {
		kb().getHistoryManager().updateSessionRevision();
		ObjectObserver observer = observer();
		if (observer == null) {
			return SchedulingAlgorithm.NO_SCHEDULE;
		}
		Changes changes = observer.takeChanges();
		if (!all && changes.commitNumbers().isEmpty()) {
			return _nextDueDate;
		}
		@SuppressWarnings("unchecked")
		Map<T, Long> changedObjects = (Map<T, Long>) changes.commitNumbers();
		long next = all ? processor().getNext(changedObjects)
			: processor().getNextAfterChange(changedObjects);
		observer.setTypes(getObservedTypes());
		if (next == SchedulingAlgorithm.NO_SCHEDULE) {
			return next;
		}
		// A date in the past is no delay of this task: The object may have got it just now.
		return Math.max(next, now());
	}

	/**
	 * The observer of the objects.
	 *
	 * @return <code>null</code>, if the task is no longer attached to a {@link Scheduler}.
	 */
	private ObjectObserver observer() {
		synchronized (_requestLock) {
			if (_observer != null || _detached) {
				return _observer;
			}
		}
		Collection<? extends TLStructuredType> types = getObservedTypes();
		if (_rememberPosition) {
			checkHistory(types);
		}
		ObjectObserver observer =
			ObjectObserver.observe(GlobalModelEventForwarder.configuredSettings(), types, this::notifyChange);
		synchronized (_requestLock) {
			if (!_detached) {
				_observer = observer;
				return observer;
			}
		}
		observer.close();
		return null;
	}

	/**
	 * Reports types whose objects have no history as configuration error.
	 */
	private void checkHistory(Collection<? extends TLStructuredType> types) {
		if (!CompatibilityService.Module.INSTANCE.isActive()) {
			// The tables of the types are not known.
			return;
		}
		for (TLStructuredType type : types) {
			if (!(type instanceof TLClass)) {
				continue;
			}
			try {
				for (String tableName : TLModelUtil.potentialTables((TLClass) type, false).keySet()) {
					MetaObject table = kb().getMORepository().getMetaObject(tableName);
					if (!MetaObjectUtils.isVersioned(table)) {
						Logger.error("Invalid configuration of task '" + getName() + "': The option '"
							+ Config.REMEMBER_POSITION + "' requires objects with history, but objects of type '"
							+ TLModelUtil.qualifiedName(type) + "' are stored without history in the table '"
							+ tableName + "'.", DueDateTask.class);
					}
				}
			} catch (UnsupportedOperationException | UnknownTypeException ex) {
				// The table is unknown. The problem is reported by the run.
				Logger.debug("No table of type '" + TLModelUtil.qualifiedName(type) + "'.", ex, DueDateTask.class);
			}
		}
	}

	@Override
	public SchedulingAlgorithm getSchedulingAlgorithm() {
		SchedulingAlgorithm configured = super.getSchedulingAlgorithm();
		return configured == NeverSchedule.INSTANCE ? DataDrivenSchedule.INSTANCE : configured;
	}

	/**
	 * The earlier one of the next date of the data and the next date of the configured
	 * {@link #getSchedulingAlgorithm() schedule}.
	 */
	@Override
	protected long nextScheduleAfterLastRun(long notBefore) {
		boolean missed = _nextScheduled != SchedulingAlgorithm.NO_SCHEDULE && _nextScheduled <= notBefore
			&& _nextScheduled > getLastSchedule();
		if (!missed) {
			_nextScheduled = super.nextScheduleAfterLastRun(notBefore);
		}
		return DueDateProcessor.min(_nextDueDate, _nextScheduled);
	}

	@Override
	public boolean isScheduleOutdated() {
		return processor().isOutdated();
	}

	@Override
	public void skipInactive() {
		_nextDueDate = SchedulingAlgorithm.NO_SCHEDULE;
		if (_rememberPosition) {
			Scheduler scheduler = getScheduler().get();
			processor().skipToNowIf(() -> !scheduler.isActive(this));
			requestSchedule();
		}
	}

	@Override
	public void beforeActivation() {
		DueDateProcessor<T> processor = processorOrNull();
		if (processor == null) {
			// Not yet attached, as the scheduler is just starting. The position is stored persistently.
			processor = createProcessor(0);
		}
		processor.skipToNow();
	}

	@Override
	public void run() {
		super.run();
		synchronized (_requestLock) {
			_running = true;
		}
		try {
			runWithResultProtocol(this::processDueObjects);
		} finally {
			ThreadContext.inSystemContext(DueDateTask.class, this::updateScheduleAfterRun);
		}
	}

	private void processDueObjects() {
		TaskLog log = getLog();
		DueDateRun result = processor().run(this::getShouldStop);
		if (result.failed() > 0) {
			log.taskEnded(ResultType.FAILURE,
				I18NConstants.RESULT_FAILED__COUNT_PROCESSED.fill(result.failed(), result.processed()),
				result.firstFailure());
		} else if (!getShouldStop()) {
			log.taskEnded(ResultType.SUCCESS, I18NConstants.RESULT_PROCESSED__COUNT.fill(result.processed()));
		}
	}

	/**
	 * Calculates the next date in the thread of the run, before the {@link Scheduler} processes the end
	 * of the run.
	 */
	private void updateScheduleAfterRun() {
		// After a stop request, the scope of the run would abort the calculation.
		CancelScope scope = getShouldStop() ? new CancelScope() : CancelScope.current();
		try (ThreadLocalBinding<CancelScope>.Handle binding = CancelScope.bind(scope)) {
			updateSchedule(true);
		}
		synchronized (_requestLock) {
			_running = false;
			if (_scheduleRequested || _changed) {
				startCalculation();
			}
		}
	}

	/**
	 * Whether the task stores up to when everything is done.
	 *
	 * @see Config#getRememberPosition()
	 */
	public final boolean isPositionRemembered() {
		return _rememberPosition;
	}

	/**
	 * The time up to which everything is done.
	 *
	 * @return <code>null</code>, if the task {@link #isPositionRemembered() stores none}, has not been
	 *         started yet, or is not attached to a {@link Scheduler}.
	 */
	public final Date getPosition() {
		DueDateProcessor<T> processor = processorOrNull();
		DueDatePosition position = processor == null ? null : processor.getPosition();
		return position == null ? null : new Date(position.time());
	}

	/**
	 * Why the position can currently not be {@link #resetPosition(Date) reset}.
	 *
	 * @return <code>null</code>, if it can.
	 */
	public final ResKey getPositionResetProblem() {
		if (!_rememberPosition) {
			return I18NConstants.ERROR_NO_POSITION__TASK.fill(Scheduler.getTaskLabel(this));
		}
		Scheduler scheduler = getScheduler().getElse(null);
		if (scheduler == null || !scheduler.isActive(this)) {
			return I18NConstants.ERROR_RESET_WHILE_INACTIVE__TASK.fill(Scheduler.getTaskLabel(this));
		}
		if (isRunning()) {
			return I18NConstants.ERROR_RESET_WHILE_RUNNING__TASK.fill(Scheduler.getTaskLabel(this));
		}
		return null;
	}

	private boolean isRunning() {
		synchronized (_requestLock) {
			if (_running) {
				return true;
			}
		}
		TaskLog log = getLog();
		return log.getState() != TaskState.INACTIVE || log instanceof TaskLogWrapper lock && lock.isClusterLockSet();
	}

	/**
	 * What an administrator who has just changed the active state of the given task has to know.
	 *
	 * @param task
	 *        Any {@link Task}.
	 * @param activeBefore
	 *        Whether the task was {@link Scheduler#isActive(Task) active} before the change.
	 * @return The message that dates have been skipped, if the change has activated a task that
	 *         {@link #isPositionRemembered() remembers its position}, <code>null</code> otherwise.
	 */
	public static ResKey getActivationMessage(Task task, boolean activeBefore) {
		if (activeBefore || !(task instanceof DueDateTask<?, ?> dueDateTask) || !dueDateTask.isPositionRemembered()) {
			return null;
		}
		Scheduler scheduler = dueDateTask.getScheduler().getElse(null);
		if (scheduler == null || !scheduler.isActive(task)) {
			return null;
		}
		return I18NConstants.ACTIVATED_WITHOUT_MISSED_DATES__TASK.fill(Scheduler.getTaskLabel(task));
	}

	/**
	 * Processes everything again since the given time, including what has already been done.
	 *
	 * @param time
	 *        The new position.
	 * @throws TopLogicException
	 *         If this is {@link #getPositionResetProblem() currently not possible}, or the time is
	 *         missing or in the future.
	 */
	public final void resetPosition(Date time) {
		if (time == null) {
			throw new TopLogicException(I18NConstants.ERROR_RESET_WITHOUT_TIME);
		}
		ResKey problem = getPositionResetProblem();
		if (problem != null) {
			throw new TopLogicException(problem);
		}
		if (time.getTime() > now()) {
			throw new TopLogicException(I18NConstants.ERROR_RESET_TO_FUTURE);
		}
		processor().resetPosition(time);
		Logger.info("The position of task '" + getName() + "' was reset to " + time + ".", DueDateTask.class);
		requestSchedule();
	}

}
