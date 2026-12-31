/*
 * SPDX-FileCopyrightText: 2004 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util.sched;

import static com.top_logic.basic.col.filter.FilterFactory.*;
import static com.top_logic.basic.shared.collection.CollectionUtilShared.*;
import static com.top_logic.util.sched.entry.SchedulerEntryUtil.*;
import static com.top_logic.util.sched.task.TaskCommon.*;

import java.lang.Thread.State;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.Stack;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import io.micrometer.core.instrument.Meter.MeterProvider;
import io.micrometer.core.instrument.Metrics;
import io.micrometer.core.instrument.Timer;

import com.top_logic.base.administration.MaintenanceWindowManager;
import com.top_logic.base.administration.MaintenanceWindowManager.MaintenanceStateListener;
import com.top_logic.base.cluster.ClusterManager;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.DebugHelper;
import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.Reloadable;
import com.top_logic.basic.ReloadableManager;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.UnreachableAssertion;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.col.GCQueue;
import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.defaults.IntDefault;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.config.format.MillisFormatInt;
import com.top_logic.basic.db.schema.properties.DBProperties;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.module.category.OperationsCategory;
import com.top_logic.basic.sched.ScheduledThread;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.sched.Timetable;
import com.top_logic.basic.sql.ConnectionPool;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.basic.sql.PooledConnection;
import com.top_logic.basic.thread.CancelScope;
import com.top_logic.basic.thread.LoggingExceptionHandler;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.Suspendable;
import com.top_logic.basic.util.retry.Retry;
import com.top_logic.basic.util.retry.RetryResult;
import com.top_logic.knowledge.objects.KnowledgeObject;
import com.top_logic.knowledge.service.HistoryUtils;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.KnowledgeBaseException;
import com.top_logic.knowledge.service.KnowledgeBaseRuntimeException;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.merge.MergeConflictException;
import com.top_logic.knowledge.wrap.Wrapper;
import com.top_logic.knowledge.wrap.WrapperFactory;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.mig.html.HTMLFormatter;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.sched.Scheduler.SchedulerConfig;
import com.top_logic.util.sched.entry.SchedulerEntry;
import com.top_logic.util.sched.entry.SchedulerEntryStorage;
import com.top_logic.util.sched.entry.comparator.SchedulerEntryByTaskComparator;
import com.top_logic.util.sched.entry.filter.BrokenSchedulerEntryFilter;
import com.top_logic.util.sched.entry.filter.SchedulerEntryStateFilter;
import com.top_logic.util.sched.entry.filter.TopLevelSchedulerEntryFilter;
import com.top_logic.util.sched.task.DataDrivenTask;
import com.top_logic.util.sched.task.Task;
import com.top_logic.util.sched.task.TaskComparator;
import com.top_logic.util.sched.task.TaskListenerNotification;
import com.top_logic.util.sched.task.TaskState;
import com.top_logic.util.sched.task.composite.CompositeTask;
import com.top_logic.util.sched.task.log.TaskLog;
import com.top_logic.util.sched.task.log.TaskLogWrapper;
import com.top_logic.util.sched.task.result.TaskResult;
import com.top_logic.util.sched.task.schedule.OnStartup;
import com.top_logic.util.sched.task.schedule.SchedulingAlgorithm;

/**
 * Scheduler for {@link Task}s.
 * 
 * <p>
 * {@link Task}s are executed periodically with configurable intervals.
 * </p>
 * 
 * @implNote The {@link Scheduler} is the only mechanism to run a {@link Task}. It is especially
 *           invalid to directly call a {@link Task}'s {@link Task#run() run method}. To explicitly
 *           request a task run, the {@link Task} must be {@link #getTaskByName(String) looked up}
 *           in the {@link Scheduler} and then {@link #startTask(Task) forced to run}.
 * 
 * @author <a href="mailto:kha@top-logic.com">kha</a>
 */
@ServiceDependencies({
	PersistencyLayer.Module.class,
	ClusterManager.Module.class,
	MaintenanceWindowManager.Module.class,
	SchedulerService.Module.class,
	ThreadContextManager.Module.class,
})
@Label("Task scheduler")
@ServiceCategory.Of(OperationsCategory.class)
public class Scheduler extends ConfiguredManagedClass<SchedulerConfig> implements Reloadable, Runnable, Suspendable {

	/**
	 * Default value for {@link SchedulerConfig#getPollingInterval()}.
	 */
	public static final int DEFAULT_POLLING_INTERVAL = 60 * 1000;

	/** Name of the metric with the duration of the runs of a {@link Task}. */
	public static final String TASK_RUNS_METRIC = "tl.tasks.run";

	/** Name of the metric with the time between the planned and the actual start of a {@link Task}. */
	public static final String TASK_DELAY_METRIC = "tl.tasks.delay";

	/** Tag of the metrics with the {@link Task#getName() name} of the {@link Task}. */
	public static final String TASK_TAG = "task";

	/**
	 * Tag of {@link #TASK_RUNS_METRIC} with the {@link TaskResult#getResultType() result} of the run in
	 * lower case.
	 */
	public static final String RESULT_TAG = "result";

	private static final MeterProvider<Timer> TASK_RUNS = Timer.builder(TASK_RUNS_METRIC)
		.description("Duration of the runs of a task.")
		.withRegistry(Metrics.globalRegistry);

	private static final MeterProvider<Timer> TASK_DELAYS = Timer.builder(TASK_DELAY_METRIC)
		.description("Time between the planned and the actual start of a task.")
		.withRegistry(Metrics.globalRegistry);
	
	/**
	 * Configuration for {@link Scheduler}.
	 */
	public interface SchedulerConfig extends ConfiguredManagedClass.Config<Scheduler> {

		/**
		 * How long to wait for the dispatch thread to finish during shutdown, in addition to the
		 * {@link #getTimeToKill() time to kill} that the dispatch thread waits for running
		 * {@link Task}s to end.
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@IntDefault(5000)
		@Format(MillisFormatInt.class)
		int getShutdownJoinTime();

		/**
		 * How often the {@link Scheduler} should check during its shutdown period whether all
		 * {@link Task}s have finished.
		 */
		@IntDefault(10)
		int getShutdownCountdown();

		/**
		 * How long to suspend after an error occurred.
		 * 
		 * <p>
		 * This suspend time prevents flooding the log files.
		 * </p>
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@LongDefault(30000)
		@Format(MillisFormat.class)
		long getWaitAfterFailTime();

		/**
		 * The maximum time a task waits for the maintenance mode to become active before checking
		 * whether it is already active.
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@LongDefault((10 * 1000))
		@Format(MillisFormat.class)
		long getMaxMaintenanceModePollingInterval();

		/**
		 * A task with a schedule in the past will result in a warning when this limit is reached.
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@LongDefault((10 * 60 * 1000))
		@Format(MillisFormat.class)
		long getPastTaskTime();

		/**
		 * The longest time after which the {@link Scheduler} checks its plan.
		 * 
		 * <p>
		 * The {@link Scheduler} waits until the next {@link Task} is due, no matter how long this
		 * interval is. The check is only needed for changes that the {@link Scheduler} is not
		 * informed about, e.g. a change of the system clock. A short interval causes load without
		 * starting any {@link Task} earlier.
		 * </p>
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@LongDefault(DEFAULT_POLLING_INTERVAL)
		@Format(MillisFormat.class)
		@Label("Safety interval")
		long getPollingInterval();

		/**
		 * Maximum amount of time that a task may run until it is signaled to stop.
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@LongDefault((10 * 60 * 1000))
		@Format(MillisFormat.class)
		long getMaxTasktime();

		/**
		 * Maximum time that a {@link Task} may ignore a stop request.
		 * 
		 * <p>
		 * If this time is exceeded, an error is logged. The {@link Task} keeps running, other
		 * {@link Task}s are started meanwhile.
		 * </p>
		 * 
		 * @implNote The configuration value is given in milliseconds.
		 */
		@LongDefault((1000 * 60))
		@Format(MillisFormat.class)
		long getTimeToKill();

		/**
		 * Maximum number of concurrent tasks to execute.
		 */
		@IntDefault(4)
		int getMaxTask();

		/**
		 * All configured tasks.
		 * 
		 * <p>
		 * The {@link com.top_logic.util.sched.task.Task.Config#isEnabled() enabled} flag of a
		 * configured {@link Task} is its {@link Scheduler#isConfiguredActive(Task) configured active
		 * state}.
		 * </p>
		 */
		@Key(Task.Config.NAME_ATTRIBUTE)
		@DefaultContainer
		@Options(fun = AllInAppImplementations.class)
		Map<String, Task.Config<?>> getTasks();

		/**
		 * Name of the system thread that executes the schedule.
		 */
		@StringDefault("DefaultScheduler")
		String getThreadName();

		/**
		 * Types of persistent tasks. All instances of the given types are added as tasks.
		 */
		@Hidden
		@Format(CommaSeparatedStrings.class)
		List<String> getKbTasks();

	}

	/**
	 * Time in milliseconds by which the start of a past run may be in the future.
	 * 
	 * <p>
	 * Such a start has been taken from the clock of another cluster node that is ahead of this one,
	 * or from the clock of this node before it was set back a little: The run counts as executed. A
	 * start further in the future shows that the clock has been set back: The dates in between are
	 * scheduled again.
	 * </p>
	 * 
	 * <p>
	 * The clocks of the cluster nodes must be synchronized with at least this accuracy. A task that
	 * is to run only once in the cluster may run twice for the same date, if the clocks of the nodes
	 * are further apart.
	 * </p>
	 */
	public static final long CLOCK_TOLERANCE = 60 * 1000;

	private enum TaskStartResponse {

		/** Task has been started. Continue with the next task. */
		NEXT,

		/**
		 * The task has not been started. Try again at its {@link Task#getNextShed() next schedule},
		 * but not before the {@link SchedulerConfig#getWaitAfterFailTime() time to wait after a
		 * failure}. Without that pause, a failing start, or a task with a very short interval that
		 * is inactive or running on another cluster node, would keep the scheduler busy.
		 */
		RESCHEDULE_DELAYED,

		/**
		 * The task is due, but has to wait for an event that {@link Scheduler#wakeUp() wakes up} the
		 * scheduler. Try again in each following round.
		 */
		BLOCKED,

	}

	/**
	 * Milliseconds to wait for the thread of a {@link Task} whose run has ended to terminate.
	 * 
	 * <p>
	 * The thread only has to finish its last action. If it takes longer, its termination is
	 * processed in a later round of the dispatch thread.
	 * </p>
	 */
	private static final long RUN_END_JOIN_TIME = 1000;

	private static final String RESTART_FAILED =
		"Failed to restart the Scheduler. Tasks are not executed until the system is restarted.";

	/**
	 * Prefix of the key of a cluster-wide {@link DBProperties} entry that stores whether a task is
	 * blocked, followed by the task name.
	 * 
	 * <p>
	 * The value is {@link #BLOCKED_VALUE} or {@link #UNBLOCKED_VALUE}. Such an entry is taken over
	 * as an active state override on first read, see {@link #isActive(Task)}, and is deleted then.
	 * </p>
	 */
	private static final String DB_PROPERTY_BLOCKED_TASKS = Scheduler.class.getName() + ".";

	/** Value of a {@link #DB_PROPERTY_BLOCKED_TASKS} entry of a blocked task. */
	private static final String BLOCKED_VALUE = Boolean.TRUE.toString();

	/** Value of a {@link #DB_PROPERTY_BLOCKED_TASKS} entry of an unblocked task. */
	private static final String UNBLOCKED_VALUE = Boolean.FALSE.toString();

	/**
	 * Prefix of the key of the cluster-wide {@link DBProperties} entry that stores an
	 * administrator's override of the active state of a task, followed by the task name.
	 * 
	 * <p>
	 * The value is the overriding state, followed by {@link #ACTIVE_OVERRIDE_SEPARATOR} and the
	 * configured state the override was made against. Each state is either {@link #STATE_ACTIVE}
	 * or {@link #STATE_INACTIVE}.
	 * </p>
	 * 
	 * @see #isActive(Task)
	 */
	private static final String DB_PROPERTY_ACTIVE_OVERRIDE = Scheduler.class.getName() + "#active.";

	/** Separator in the value of a {@link #DB_PROPERTY_ACTIVE_OVERRIDE} entry. */
	private static final String ACTIVE_OVERRIDE_SEPARATOR = "/";

	/** Encoding of the active state in a {@link #DB_PROPERTY_ACTIVE_OVERRIDE} entry. */
	private static final String STATE_ACTIVE = "active";

	/** Encoding of the inactive state in a {@link #DB_PROPERTY_ACTIVE_OVERRIDE} entry. */
	private static final String STATE_INACTIVE = "inactive";

	private final SchedulerEntryStorage _entries = new SchedulerEntryStorage();

	/**
	 * The next date at which something has to be done for a top-level {@link Task}:
	 * 
	 * <ul>
	 * <li>{@link com.top_logic.util.sched.entry.SchedulerEntry.State#WAITING}: The task has to be
	 * started, or its failed start has to be repeated. A waiting task without a date is due, but
	 * {@link TaskStartResponse#BLOCKED blocked}. It is checked in each round.</li>
	 * <li>{@link com.top_logic.util.sched.entry.SchedulerEntry.State#RUNNING}: The maximum time of
	 * the run or the time to react to the stop signal ends.</li>
	 * </ul>
	 */
	private final Timetable<SchedulerEntry> _timetable;

	/**
	 * The {@link #monotonicMillis() time}, at which the scheduler checks its plan, even if nothing is
	 * due until then.
	 */
	private long _nextCheck;

	/** The {@link #monotonicMillis() time}, before which {@link #applyFixes()} does nothing. */
	private long _nextFixAttempt = monotonicMillis();

    /**
	 * Polling interval.
	 */
    protected final long pollingInterval;
  
    /**
	 * maximum time a {@link Task} may run until it will be forcefully stopped.
	 */
    protected final long maxTasktime;

    /**
	 * Maximum Time a {@link Task} may use to react to <code>signalStop()</code>
	 */
    protected final long timeToKill;

    /**
     * Maximum concurrent number of tasks to execute.
     */
    protected final int maxTask;
    
    /**
     * Arbitrary String showing the current doings of the Scheduler.
     */
    protected final StringBuffer status;

    /** Signals that the Scheduler should stop.
     */
	private final AtomicBoolean _shouldStop = new AtomicBoolean(false);

	/**
	 * Guards {@link #_wakeUpPending} and the waits of the scheduler; {@link #_shouldStop} is set
	 * while holding it.
	 */
	private final Lock _waitLock = new ReentrantLock();

	/**
	 * Signalled when the scheduler {@link #signalStop() should stop} or is {@link #wakeUp() woken
	 * up}.
	 */
	private final Condition _waitCondition = _waitLock.newCondition();

	/**
	 * Whether a {@link #wakeUp()} has not yet been consumed by {@link #waitForWork()}.
	 * 
	 * <p>
	 * Guarded by {@link #_waitLock}. A wake-up that arrives while the dispatch thread is not
	 * waiting makes the next wait return immediately, so that no wake-up is lost.
	 * </p>
	 */
	private boolean _wakeUpPending;
    
    private volatile Thread schedulerThread;

	private final String threadName;

	private Date startTime;

	/**
	 * Starts the dispatch thread, when the module system is running.
	 * 
	 * @see ModuleUtil#whenRunning(Runnable)
	 */
	private final Runnable _startDispatch = this::startDispatch;

	/**
	 * Guards {@link #_active}, {@link #schedulerThread} and {@link #_dispatchStart} during start
	 * and shutdown of the dispatch thread.
	 */
	private final Object _dispatchLock = new Object();

	/**
	 * Whether this {@link Scheduler} service is started and not shut down.
	 */
	private boolean _active;

	/**
	 * @see #getDispatchStart()
	 */
	private volatile long _dispatchStart = SchedulingAlgorithm.NO_SCHEDULE;

	private Task _maintenanceModeRequester;

	private final Object _maintenanceModeLockObject = new Object();

	/**
	 * Actions to run once the end of the current run of a {@link Task} has been processed.
	 * 
	 * <p>
	 * Guarded by synchronizing on the map itself.
	 * </p>
	 * 
	 * @see #runAfterTaskDone(Task, Runnable)
	 */
	private final Map<Task, List<Runnable>> _afterTaskDoneActions = new HashMap<>();

	private final GCQueue<TaskListenerNotification> taskListenerRegistry = new GCQueue<>();

	private final List<Task> _clusterLocksToFix = new ArrayList<>();

	private final List<Task> _taskEndResultFix = new ArrayList<>();

	private volatile boolean _fixLeaveMaintenanceMode = false;

	/**
	 * Stores the names and not the tasks itself to prevent an infinite recursion. This happens if a
	 * Task is searched by name via {@link #getTaskByName(String)} during the scheduler creation.
	 * And the task log cleanup is done during the scheduler creation.
	 */
	private final Set<String> _taskLogsToFix = ConcurrentHashMap.newKeySet();

	private volatile boolean _suspended = false;

	private boolean _isDuringModuleStartup = true;

	private final DBProperties _dbProperties;

	/** Called by the typed configuration for creating a {@link Scheduler}. */
	@CalledByReflection
	public Scheduler(InstantiationContext context, SchedulerConfig config) {
		super(context, config);
		threadName = config.getThreadName();
		status = new StringBuffer("Setting up ").append(threadName);
		pollingInterval = config.getPollingInterval();
		maxTasktime = config.getMaxTasktime();
		timeToKill = config.getTimeToKill();
		maxTask = config.getMaxTask();
		_timetable = new Timetable<>(new SchedulerClock(), Math.max(1, pollingInterval));
		_timetable.addListener(this::nextDateChanged);
		registerTasks(context, config);
		_dbProperties = new DBProperties(ConnectionPoolRegistry.getDefaultConnectionPool());
	}

	private void registerTasks(InstantiationContext context, SchedulerConfig config) {
		registerConfiguredTasks(context, config);
		registerKBTask(context, config);
	}

	private void registerConfiguredTasks(InstantiationContext context, SchedulerConfig config) {
		for (Task.Config<?> taskConfig : config.getTasks().values()) {
			Task configuredTask = context.getInstance(taskConfig);
			if (taskConfig.isEnabled()) {
				addTask(configuredTask);
			} else {
				addDisabledTask(configuredTask);
			}
		}
	}

	/**
	 * Add all the tasks found in the default knowledgeBase
	 */
	private void registerKBTask(InstantiationContext context, SchedulerConfig config) {

		KnowledgeBase aKB = PersistencyLayer.getKnowledgeBase();

		for (String kbType : config.getKbTasks()) {
			// Add all tasks of the given Type.
			for (KnowledgeObject ko : aKB.getAllKnowledgeObjects(kbType)) {
				Wrapper koTask = WrapperFactory.getWrapper(ko);
				if (koTask instanceof Task) {
					this.addTask((Task) koTask);
				} else {
					context.error("Knowledge object '" + ko + "' of type '" + kbType + "' is not a task");
				}
			}
		}
	}

	private void startNewThread() {
		_shouldStop.set(false);
        Thread t = new Thread(this, threadName);
        t.setDaemon(true);
        t.start();
        this.schedulerThread = t;
    }
    
    /**
	 * The {@link SchedulerEntryStorage} stores all the {@link Task}s known to the Scheduler along
	 * with management information in {@link SchedulerEntry}s.
	 */
	protected SchedulerEntryStorage getEntries() {
		return _entries;
	}

	/**
	 * Add the {@link Task} to the list of known tasks.
	 * <p>
	 * The {@link Task} is {@link #isConfiguredActive(Task) configured active} and therefore run
	 * according to its schedules, as long as no administrator {@link #deactivate(Task)
	 * deactivates} it.
	 * </p>
	 * 
	 * @param aTask
	 *        Is not allowed to be null. It's {@link Task#getName()} is not allowed to be null or
	 *        empty and has to be case-insensitive unique among {@link #getAllKnownTasks()}.
	 *        Otherwise, an exception is thrown.
	 * @throws NullPointerException
	 *         If the {@link Task} is null.
	 */
	public void addTask(Task aTask) {
		addKnownTask(aTask, true);
    }

	/**
	 * Add the {@link Task} to the list of known tasks as {@link #isConfiguredActive(Task)
	 * configured inactive}.
	 * <p>
	 * The {@link Task} is not run automatically, as long as no administrator
	 * {@link #activate(Task) activates} it. It can be {@link #startTask(Task) started manually}.
	 * </p>
	 * 
	 * @param task
	 *        Is not allowed to be null. It's {@link Task#getName()} is not allowed to be null or
	 *        empty and has to be case-insensitive unique among {@link #getAllKnownTasks()}.
	 *        Otherwise, an exception is thrown.
	 * @throws NullPointerException
	 *         If the {@link Task} is null.
	 */
	public void addDisabledTask(Task task) {
		addKnownTask(task, false);
	}

	/**
	 * @param task
	 *        Is not allowed to be null. Has to have a case-insensitive unique
	 *        {@link Task#getName() name} among {@link #getAllKnownTasks()}. The same rules apply
	 *        for the children of {@link CompositeTask} s, too, recursively.
	 * @param configuredActive
	 *        See {@link #isConfiguredActive(Task)}.
	 * @throws NullPointerException
	 *         If the {@link Task} is null.
	 */
	private void addKnownTask(Task task, boolean configuredActive) {
		SchedulerEntry entry = getEntries().add(task, configuredActive);
		attach(entry);
		reschedule(entry, now());
	}

	/**
	 * Lets all {@link DataDrivenTask}s calculate their next date.
	 */
	private void requestSchedules() {
		for (Task task : getAllKnownTasks()) {
			if (task instanceof DataDrivenTask) {
				((DataDrivenTask) task).requestSchedule();
			}
		}
	}

	/**
	 * Whether the given {@link Task} is started by this {@link Scheduler}, and not by a
	 * {@link CompositeTask}.
	 */
	public boolean isTopLevel(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		return entry.hasValue() && !entry.get().isChild();
	}

	/**
	 * Called by a {@link DataDrivenTask}, when it has calculated its next date.
	 *
	 * <p>
	 * Has no effect during a run of the {@link Task}. Its next date is considered at the end of the
	 * run.
	 * </p>
	 */
	public void scheduleChanged(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (entry.hasValue()) {
			rescheduleTopLevel(entry.get());
		}
	}

	/**
	 * Returns a new {@link List} containing all top-level tasks known to the {@link Scheduler}.
	 * 
	 * @see #getAllKnownTasks()
	 * 
	 * @return Never <code>null</code>
	 */
	public List<Task> getKnownTopLevelTasks() {
		return toTasks(getEntries().getTopLevelEntries());
	}

	/**
	 * Returns a new {@link List} containing all tasks and subtasks (recursively) known to the
	 * {@link Scheduler}.
	 * <p>
	 * There is no guaranteed order.<br/>
	 * It might be unmodifiable.
	 * </p>
	 * 
	 * @see #getKnownTopLevelTasks()
	 */
	public List<Task> getAllKnownTasks() {
		return toTasks(getEntries().getAllEntries());
	}

	/**
	 * Searches for a {@link Task} with the given name in {@link Scheduler#getAllKnownTasks()}.
	 * <p>
	 * Performance: Uses a {@link Map}: Name -> {@link Task}.
	 * </p>
	 * 
	 * @see #getTask(String)
	 * 
	 * @return <code>null</code>, if there is no {@link Task} with the given name.
	 */
	public Task getTaskByName(String name) {
		Maybe<SchedulerEntry> task = getEntries().get(name);
		if (task.hasValue()) {
			return task.get().getTask();
		}
		return null;
	}

	/**
	 * Searches for a {@link Task} with the given name in {@link Scheduler#getAllKnownTasks()}.
	 * <p>
	 * Performance: Uses a {@link Map}: Name -> {@link Task}.
	 * </p>
	 */
	public Maybe<Task> getTask(String name) {
		return toTask(getEntries().get(name));
	}

	/**
	 * Remove a Task.
	 * <p>
	 * If there are knowledge based tasks they have to be removed, when the task is finished (this
	 * is needed for EWE activities).
	 * </p>
	 * <p>
	 * If the {@link Task} is being {@link Task#attachTo(Scheduler) attached} concurrently, the
	 * removal waits for the attaching to complete and detaches the {@link Task} afterwards. Must not
	 * be called while holding the monitor of this {@link Scheduler}.
	 * </p>
	 * 
	 * @return true when {@link Task} was successfully removed. If the {@link Task} is not
	 *         registered at the Scheduler: false.
	 * */
    public boolean removeTask(Task aTask) {
		Maybe<SchedulerEntry> entry = getEntries().get(aTask);
		if (!entry.hasValue()) {
			return false;
		}
		getEntries().remove(aTask);
		removeAfterTaskDoneActions(aTask);
		entry.get().remove();
		synchronized (this) {
			_timetable.remove(entry.get());
		}
		return true;
    }

    /**
	 * Signal the {@link Scheduler} that it should stop.
	 * <p>
	 * Expect the {@link Scheduler} to run some seconds until all {@link Task}s could be stopped
	 * successfully.
	 * </p>
	 */
    public void signalStop() {
		_waitLock.lock();
		try {
			_shouldStop.set(true);
			_waitCondition.signalAll();
		} finally {
			_waitLock.unlock();
		}
    }

	/**
	 * Lets the dispatch thread start its next round now instead of waiting for the next date.
	 * 
	 * <p>
	 * A wake-up while the scheduler is {@link #isSuspended() suspended} or stopping has no effect
	 * beyond an additional (empty) round of the dispatch thread.
	 * </p>
	 */
	protected final void wakeUp() {
		_waitLock.lock();
		try {
			_wakeUpPending = true;
			_waitCondition.signalAll();
		} finally {
			_waitLock.unlock();
		}
	}

    /**
	 * Signal shutdown to all {@link Task}s.
	 * 
	 * Called when Scheduler is going down.
	 */
	protected synchronized void signalShutdown() {
		Iterator<SchedulerEntry> entryIterator = getActiveEntries().iterator();
		int count = 0;
		while (entryIterator.hasNext()) {
			SchedulerEntry entry = entryIterator.next();
			ScheduledThread thread = entry.getThread();
			if ((thread == null) || thread.isAlive()) {
				entry.getTask().signalShutdown();
				count++;
			}
		}
		if (count > 0) {
			status.append(" Signaled ").append(count).append(" Threads to stop");
		}
    }
    
	/** Starts the given task. */
	protected void startTask(SchedulerEntry entry) {
		Task task = entry.getTask();
		if (task.needsMaintenanceMode()) {
			synchronized (_maintenanceModeLockObject) {
				if ((!isInMaintenanceMode()) && !isEnteringMaintenanceMode()) {
					_maintenanceModeRequester = task;
					requestMaintenanceMode(task.getMaintenanceModeDelay());
				}
			}
			if (!isInMaintenanceMode()) {
				Logger.info("Task '" + task.getName() + "' has to wait for the maintenance mode.", Scheduler.class);
				waitInNewThread(entry);
				return;
			}
		}
		startTaskNow(entry);
    }

	private void waitInNewThread(final SchedulerEntry entry) {
		final String name = entry.getTask().getName();
		Runnable runnable = () -> {
			boolean success = false;
			try {
				waitForMaintenanceMode();
				if (_shouldStop.get()) {
					Logger.info("Task '" + name + "' will not be executed, because scheduler is stopping.",
						Scheduler.class);
					return;
				}
				Logger.info("Task '" + name
					+ "' finished waiting for the maintenance mode, as it is active now.", Scheduler.class);
				startTaskNow(entry);
				success = true;
			} finally {
				if (!success) {
					Logger.error("Task '" + name + "' failed while waiting for the maintenance mode."
						+ " It will be scheduled again as soon as possible.", Scheduler.class);
					synchronized (this) {
						entry.setState(SchedulerEntry.State.WAITING);
						setDate(entry, retryDate());
					}
				}
			}
		};
		Thread waitThread = new Thread(runnable, "Waiting on maintenance mode for " + name);
		waitThread.setUncaughtExceptionHandler(LoggingExceptionHandler.INSTANCE);
		waitThread.start();
		entry.setState(SchedulerEntry.State.WAITING_FOR_MAINTENANCE_MODE);
	}

	private void startTaskNow(SchedulerEntry entry) {
		// The end of the run is processed (task result, cluster lock, maintenance mode) right away
		// instead of in the next regular round of the dispatch thread.
		entry.createThread(this::wakeUp);
		entry.getThread().setUncaughtExceptionHandler(LoggingExceptionHandler.INSTANCE);
		long start = now();
		recordDelay(entry.getTask(), start);
		setDate(entry, after(start, maxTasktime));
		entry.getThread().start(start);
		entry.setState(SchedulerEntry.State.RUNNING);
		if (_shouldStop.get()) {
			// The signal of the shutdown may have been sent before the run has begun. The thread that
			// has waited for the maintenance mode has no context for writing the task log.
			ThreadContext.inSystemContext(Scheduler.class, () -> entry.getTask().signalShutdown());
		}
		if (entry.isRunEnded()) {
			// The wake-up at the end of the run may have been consumed before the task was marked as
			// running, if the task was not started by the dispatch thread.
			wakeUp();
		}
		Logger.info("Started task: " + entry, this);
	}

	/** Measures the time between the planned and the actual start of a run. */
	private static void recordDelay(Task task, long start) {
		long planned = task.getNextShed();
		if (planned != SchedulingAlgorithm.NO_SCHEDULE && planned > 0) {
			TASK_DELAYS.withTag(TASK_TAG, task.getName()).record(Math.max(0, start - planned), TimeUnit.MILLISECONDS);
		}
	}

	/** Measures the duration and the result of the run that has just ended. */
	private void recordRun(Task task) {
		TaskResult result = task.getLog().getCurrentResult();
		if (result == null || result.getStartDate() == null) {
			return;
		}
		Long duration = result.getDuration();
		long millis = duration == null ? now() - result.getStartDate().getTime() : duration.longValue();
		TASK_RUNS
			.withTags(TASK_TAG, task.getName(), RESULT_TAG, result.getResultType().name().toLowerCase(Locale.ROOT))
			.record(Math.max(0, millis), TimeUnit.MILLISECONDS);
	}

	private void startTasks() {
		long count = 0;
		for (SchedulerEntry entry : getStartableEntries()) {
			Task task = entry.getTask();
			int running = getActiveEntries().size();
			if (running >= maxTask) {
				// The end of a run wakes up the scheduler.
				Logger.info("Tasks are not scheduled, as " + running + " are alreay running and "
						+ maxTask + " is the maximum.", Scheduler.class);
				break;
			}

			long nextShed;
			synchronized (this) {
				/* Decide under the lock of reschedule(SchedulerEntry, long): A task that is added,
				 * started manually or activated during this round gets its next schedule from
				 * another thread. Without the lock, the entry could be marked done based on the
				 * schedule read before, overwriting the waiting state set by that thread, so that
				 * the task would never be started. */
				if (entry.getState() != SchedulerEntry.State.WAITING) {
					continue;
				}
				nextShed = task.getNextShed();
				if (nextShed == SchedulingAlgorithm.NO_SCHEDULE && task instanceof DataDrivenTask) {
					// The task reports, when there is a date.
					continue;
				}
				if (nextShed == SchedulingAlgorithm.NO_SCHEDULE) {
					// Implicitly remove the task from 'tasks' by not re-adding it.
					entry.setState(SchedulerEntry.State.DONE);
				} else if (now() < nextShed) {
					setDate(entry, nextShed);
					continue;
				} else {
					entry.beginStart();
				}
			}
			if (nextShed == SchedulingAlgorithm.NO_SCHEDULE) {
				logNoNextSchedule(task);
				continue;
			}
			switch (tryStartTask(entry)) {
				case NEXT:
					count++;
					break;
				case RESCHEDULE_DELAYED:
					waitForNextStart(entry, nextShed);
					break;
				case BLOCKED:
					entry.setState(SchedulerEntry.State.WAITING);
					break;
			}
		}
		if (count > 0) {
			status.append(" Started ").append(count);
		}
	}

	/**
	 * Lets a {@link Task} that has not been started wait for its next start.
	 * 
	 * @param dueDate
	 *        The date of the start that did not happen.
	 * 
	 * @see TaskStartResponse#RESCHEDULE_DELAYED
	 */
	private synchronized void waitForNextStart(SchedulerEntry entry, long dueDate) {
		Task task = entry.getTask();
		long nextShed = task.getNextShed();
		boolean dataDriven = task instanceof DataDrivenTask;
		if (nextShed == SchedulingAlgorithm.NO_SCHEDULE && !dataDriven) {
			entry.setState(SchedulerEntry.State.DONE);
			logNoNextSchedule(task);
			return;
		}
		entry.setState(SchedulerEntry.State.WAITING);
		boolean requestedMeanwhile = entry.isStartRequested() || dataDriven && nextShed != dueDate;
		setDate(entry, requestedMeanwhile ? nextShed : Math.max(nextShed, retryDate()));
	}

	/**
	 * The waiting entries whose date has been reached, including those that have been
	 * {@link TaskStartResponse#BLOCKED blocked} in an earlier round.
	 *
	 * <p>
	 * A {@link Task} that is just being {@link #addTask(Task) added} by another thread has no
	 * {@link Task#getLog() log} before it is {@link SchedulerEntry#isAttached() attached}. That
	 * thread schedules it afterwards.
	 * </p>
	 */
	private List<SchedulerEntry> getStartableEntries() {
		List<SchedulerEntry> result = getWaitingEntries();
		result.removeIf(entry -> !entry.isAttached() || _timetable.getDate(entry) != Timetable.NO_DATE);
		return result;
	}

	private List<SchedulerEntry> getWaitingEntries() {
		Filter<? super SchedulerEntry> valid = not(BrokenSchedulerEntryFilter.INSTANCE);
		List<SchedulerEntry> result = toList(getEntries().getAllEntries(
			and(
				TopLevelSchedulerEntryFilter.INSTANCE,
				valid,
				new SchedulerEntryStateFilter(SchedulerEntry.State.WAITING))));
		Collections.sort(result, new SchedulerEntryByTaskComparator(TaskComparator.INSTANCE));
		return result;
	}

	private TaskStartResponse tryStartTask(SchedulerEntry entry) {
		Task task = entry.getTask();
		try {
			return tryStartTaskUnsafe(entry);
		} catch (Throwable ex) {
			logError("Failed to start task '" + task.getName() + "'. The task might be in an inconsistent state."
				+ " That can cause duplicate, missing or wrong executions.", ex);
			synchronized (_maintenanceModeLockObject) {
				_fixLeaveMaintenanceMode |= (_maintenanceModeRequester == task);
			}
			fixClusterLockAfterFailedStart(task);
			return ensureActiveOrScheduled(entry);
		}
	}

	/**
	 * Schedules the release of the cluster lock, if the failed start has left it behind.
	 * 
	 * <p>
	 * Never fails: The reason for the failed start may also prevent checking the lock, and the
	 * {@link Task} must be scheduled again nevertheless. A lock that is left behind in that case
	 * belongs to this node and does not prevent the next start of the {@link Task} on this node.
	 * </p>
	 */
	private void fixClusterLockAfterFailedStart(Task task) {
		try {
			if ((!task.isNodeLocal()) && task.isPersistent() && ((TaskLogWrapper) task.getLog()).hasClusterLock()) {
				_clusterLocksToFix.add(task);
			}
		} catch (Throwable ex) {
			logError("Failed to check the cluster lock of task '" + task.getName() + "' after its start has failed.",
				ex);
		}
	}

	private synchronized TaskStartResponse ensureActiveOrScheduled(SchedulerEntry entry) {
		switch (entry.getState()) {
			case STARTING: {
				/* The start may have failed before the thread was created, e.g. when the cluster
				 * lock could not be acquired. */
				if (entry.getThread() != null) {
					entry.removeThread();
				}
				return TaskStartResponse.RESCHEDULE_DELAYED;
			}
			case WAITING: {
				return TaskStartResponse.RESCHEDULE_DELAYED;
			}
			case DONE: {
				return TaskStartResponse.NEXT;
			}
			case RUNNING: {
				return TaskStartResponse.NEXT;
			}
			case WAITING_FOR_MAINTENANCE_MODE: {
				return TaskStartResponse.NEXT;
			}
			default: {
				String message = "Task in unknown state '" + entry.getState() + "'. " + entry.toString();
				Logger.error(message, new UnreachableAssertion(message), Scheduler.class);
				entry.setState(SchedulerEntry.State.RUNNING);
				return TaskStartResponse.RESCHEDULE_DELAYED;
			}
		}
	}

	private TaskStartResponse tryStartTaskUnsafe(SchedulerEntry entry) {
		Task task = entry.getTask();
		long now = now();
		if (!task.isForcedRun() && !isActive(entry) && markAsRunUnlessForced(task, now)) {
			// Skip to the next schedule time instead of delaying the execution until the task is
			// activated: An administrator who wants the task to run directly after activating it
			// starts it manually.
			if (task instanceof DataDrivenTask) {
				((DataDrivenTask) task).skipInactive();
			}
			task.calcNextShed(now);
			logDebug("Execution of task '" + task.getName() + "' has been skipped, as it is inactive.");
			return TaskStartResponse.RESCHEDULE_DELAYED;
		}
		enforceTaskLog(task);
		/* A task added during this round may have a log that was created after the session revision
		 * was updated at the beginning of the round. Such a log cannot be accessed. */
		updateSessionRevision();
		if (_taskLogsToFix.contains(task.getName())) {
			Logger.warn("Task '" + task.getName() + "' cannot be started, as the task log has to be repaired first.",
				Scheduler.class);
			return TaskStartResponse.RESCHEDULE_DELAYED;
		}
		if (delayDueToMaintenanceMode(task)) {
			Logger.info("Task '" + task.getName()
				+ "' cannot be started, as the maintenance mode is active (or requested)"
				+ " and the task is not configured as maintenance mode compatible.", Scheduler.class);
			return TaskStartResponse.BLOCKED;
		}
		if ((!task.isNodeLocal()) && !task.isPersistent()) {
			String message = "A none local but none-persistent Task ('" + task.getName()
				+ "') is not (yet) supported. The task cannot be executed.";
			Exception exception = new UnsupportedOperationException(message);
			Logger.error(message, exception, this);
			entry.markAsBroken(exception);
			entry.setState(SchedulerEntry.State.DONE);
			return TaskStartResponse.NEXT;
		}
		if ((!task.isNodeLocal()) && task.isPersistent()) {
			long dueDate = task.getNextShed();
			boolean runLocally = requestClusterLock(task);
			if (!runLocally) {
				markRecordedRun(task);
				skipDueRun(task, dueDate, now);
				Logger.info("Task '" + task.getName() + "' cannot be started,"
					+ " as it is or recently was running on an other cluster node.", Scheduler.class);
				return TaskStartResponse.RESCHEDULE_DELAYED;
			}
		}

		if ((now - task.getNextShed()) > getConfig().getPastTaskTime()) {
			Logger.warn("Task " + task.getName() + " execution to late " + nowDate(), this);

		}
		startTask(entry);
		return TaskStartResponse.NEXT;
	}

	/**
	 * {@link Task#markAsRun(long) Marks} the given {@link Task} as run without a run, unless it is
	 * {@link #startTask(Task) started manually}.
	 *
	 * <p>
	 * Marking a {@link Task} as run discards a request for a manual start up to the given time. The
	 * check and the marking therefore exclude a concurrent {@link #startTask(Task)}.
	 * </p>
	 *
	 * @return Whether the {@link Task} was marked. <code>false</code>, if it has to be started,
	 *         because this was requested manually.
	 */
	private synchronized boolean markAsRunUnlessForced(Task task, long start) {
		if (task.isForcedRun()) {
			return false;
		}
		task.markAsRun(start);
		return true;
	}

	/**
	 * Calculates the next schedule of a {@link Task} whose due run is replaced by a run of another
	 * cluster node, also if that one has been started before the due date.
	 */
	private void skipDueRun(Task task, long dueDate, long now) {
		long notBefore = Math.max(now, dueDate + 1);
		long next = task.calcNextShed(notBefore);
		if (next > notBefore) {
			// Keep the due date from being scheduled again, when the plan is checked.
			markAsRunUnlessForced(task, dueDate);
		}
	}

	/**
	 * Make sure the {@link Task#getLog()} is initialized without an outer transaction that could
	 * fail and invalidate a {@link TaskLogWrapper} that is stored as instance variable of the
	 * {@link Task}.
	 */
	private void enforceTaskLog(final Task task) {
		task.getLog();
	}

	private boolean delayDueToMaintenanceMode(Task task) {
		if (isAllowedInMaintenanceMode(task)) {
			return false;
		}
		return isInMaintenanceMode() || isEnteringMaintenanceMode();
	}

	/**
	 * {@link Task#markAsRun(long) Marks} the given {@link Task} as run at the start of the last run
	 * recorded in its log.
	 * 
	 * <p>
	 * A start in the future by more than {@link #CLOCK_TOLERANCE} is ignored: It has been recorded
	 * before the system clock was set back, and does not tell when the {@link Task} has run
	 * according to the current time.
	 * </p>
	 * 
	 * <p>
	 * A run of another cluster node does not replace a manual start, even if it has begun after the
	 * request.
	 * </p>
	 *
	 * @return The last run, or <code>null</code>, if there is none with a usable start.
	 */
	private TaskResult markRecordedRun(Task task) {
		TaskResult lastRun = task.getLog().getCurrentResult();
		if (lastRun == null) {
			return null;
		}
		long start = lastRun.getStartDate().getTime();
		if (start > now() + CLOCK_TOLERANCE) {
			return null;
		}
		markAsRunUnlessForced(task, start);
		return lastRun;
	}

	/**
	 * Requests the cluster lock to run this {@link Task} on this cluster node.
	 * 
	 * @return <code>true</code> if the cluster lock was set and the task has to be executed on this
	 *         cluster node. <code>false</code> if another node got the lock and the task must not
	 *         be run on this one.
	 */
	private boolean requestClusterLock(final Task task) {
		// No retry necessary, as a failed request means, an other cluster node is running the task.
		Transaction transaction = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(I18NConstants.REQUESTED_CLUSTER_LOCK_FOR__TASK.fill(task.getName()));
		try {
			TaskLogWrapper logWrapper = (TaskLogWrapper) task.getLog();
			logWrapper.tTouch();
			if (isTaskLocked(logWrapper) || isDueRunObsolete(task)) {
				return false;
			}
			logWrapper.markAsRunning();
			logWrapper.setClusterLock();
			transaction.commit();
			_clusterLocksToFix.remove(task);
			return true;
		} catch (KnowledgeBaseException ex) {
			// A failed request happens if the task is running somewhere else.
			// Therefore, it is a lock request denial.
			// It can also happen if the database is down.
			// But in that case, no lock can be requested anyway
			// and the task cannot be executed now.
			lockRequestDenied(task, ex);
			return false;
		} finally {
			transaction.rollback();
		}
	}

	private void lockRequestDenied(Task task, Throwable exception) {
		String message = "Cluster lock request was denied, schedule of task '" + task.getName()
			+ "' will be updated. Technical reason: " + exception;
		Logger.info(message, exception, Scheduler.class);
	}

	private boolean isTaskLocked(TaskLogWrapper logWrapper) {
		return logWrapper.isClusterLockSet() && !logWrapper.hasClusterLock();
	}

	/**
	 * Whether there is no reason any more for the run, for which the given {@link Task} is due.
	 */
	private boolean isDueRunObsolete(Task task) {
		if (task instanceof DataDrivenTask) {
			DataDrivenTask dataDriven = (DataDrivenTask) task;
			if (task.isForcedRun() || !dataDriven.isScheduleOutdated()) {
				return false;
			}
			dataDriven.requestSchedule();
			return true;
		}
		return runRecently(task);
	}

	/**
	 * Whether the run, for which the given {@link Task} is due, has already been executed.
	 * 
	 * <p>
	 * A run that started before the due date, e.g. one started manually, does not replace the due
	 * run.
	 * </p>
	 */
	private boolean runRecently(Task task) {
		long dueDate = task.getNextShed();
		TaskResult lastRun = markRecordedRun(task);
		if (lastRun == null) {
			return false;
		}
		long start = lastRun.getStartDate().getTime();
		long notBefore = start >= dueDate ? start + 1 : dueDate;
		long nextSchedule = task.calcNextShed(notBefore);
		if (nextSchedule == SchedulingAlgorithm.NO_SCHEDULE) {
			// If the task does not want to run any more, something changed,
			// as this method is only called to run the task.
			return true;
		}
		// A task without a pause between its schedules is due again at once.
		return nextSchedule > Math.max(now(), notBefore);
	}

	/**
	 * Handles the running tasks among the given due entries: Their maximum time of the run or the
	 * time to react to the stop signal has ended.
	 */
	private void checkOvertime(List<SchedulerEntry> due) {
		Stack<SchedulerEntry> overtime = new Stack<>();
		for (SchedulerEntry entry : due) {
			if (entry.getState() != SchedulerEntry.State.RUNNING || entry.isRunEnded()) {
				continue;
			}
			if (entry.isOvertimeIgnored()) {
				Logger.error("Task '" + entry.getTask().getName() + "' is still running "
					+ DebugHelper.getTime(timeToKill) + " after it has been signaled to stop.", Scheduler.class);
			} else {
				overtime.push(entry);
			}
		}
		if (!overtime.isEmpty()) {
			status.append(" Overtime ").append(overtime.size());
			handleOvertime(overtime);
		}
	}

	/**
	 * Signals all given {@link Task}s, which have been running too long, to stop.
	 * 
	 * <p>
	 * Does not wait for the end of the {@link Task}s. One that is still running after the
	 * {@link SchedulerConfig#getTimeToKill() time to react to the signal} is reported in a later
	 * round.
	 * </p>
	 */
	protected void handleOvertime(Stack<SchedulerEntry> overtime) {
        while (overtime.size() > 0) {
			SchedulerEntry entry = overtime.pop();
			entry.setOvertimeIgnored(true);
			Task theCulprit = entry.getTask();
			Logger.info("Signal stop to '" + theCulprit.getName() + "' as it is running too long. Started: "
				+ format(new Date(theCulprit.getStarted())), Scheduler.class);
			if (!signalStop(entry)) {
				Logger.error("Failed to signalStop() to " + theCulprit + " will be ignored", this);
				continue;
            }
			setDate(entry, after(now(), timeToKill));
        }
    }

	private boolean signalStop(SchedulerEntry entry) {
		try {
			return entry.getThread().signalStop();
		} catch (RuntimeException ex) {
			Logger.error("Failed to signal task '" + entry.getTask().getName() + "' to stop: " + ex.getMessage(), ex,
				Scheduler.class);
			return false;
		}
	}

	/** Get a {@link Date} based on the (faked) time from {@link #now()}. */
	protected final Date nowDate() {
		return new Date(now());
	}

	/** The current {@link Scheduler} time. */
	public long now() {
        return System.currentTimeMillis();
    }

	/** Reschedule {@link Task} if they desire so. */
	protected void handleDone(Stack<SchedulerEntry> done) {
		// It is possible that the done thread changed its state after the scheduler awoke.
		updateSessionRevision();
        while (done.size() > 0) {
			SchedulerEntry entry = done.pop();
			entry.setOvertimeIgnored(false);
			taskDone(entry);
			reschedule(entry, now());
        }
    }

	/**
	 * Is called in {@link #handleDone(Stack)}.
	 * <p>
	 * Subclasses which override this method have to call 'super', before doing anything else.
	 * </p>
	 * 
	 * @param entry
	 *        The one that is done now.
	 */
	protected void taskDone(SchedulerEntry entry) {
		Task task = entry.getTask();
		try {
			// This check has to come before the cluster lock is released.
			// Otherwise, the task may start on another node and
			// this check will fail and cause a wrong TaskResults to be written.
			checkForTaskEndResult(task);
			recordRun(task);
		} finally {
			// This code has to be in the "finally" clause to ensure it is always run,
			// even if the methods above fails. But it cannot come first, as explained above.
			if ((!task.isNodeLocal()) && task.isPersistent()) {
				clearClusterLock(task);
			}
		}
		cleanupMaintenanceMode(task);
		entry.removeThread();
		entry.setState(SchedulerEntry.State.WAITING);
		runAfterTaskDoneActions(task);
	}

	/**
	 * Registers an action that runs once this {@link Scheduler} has processed the end of the
	 * current run of the given {@link Task}.
	 * 
	 * <p>
	 * Intended for the running {@link Task} to register work that must happen only after the end of
	 * its run is completely processed: The task end result has been checked, the cluster lock has
	 * been released and the maintenance mode has been cleaned up. The end of a run is processed by
	 * the dispatch thread right after the thread of the task has ended.
	 * </p>
	 * 
	 * <p>
	 * The action runs once on the dispatch thread of this {@link Scheduler}. It therefore must not
	 * block (long running work has to be scheduled elsewhere, e.g. on the {@link SchedulerService})
	 * and must not restart this {@link Scheduler} synchronously. A failing action is logged and does
	 * not prevent the remaining actions from running.
	 * </p>
	 * 
	 * <p>
	 * Actions registered for a {@link Task} are discarded when the task is
	 * {@link #removeTask(Task) removed} from this {@link Scheduler}.
	 * </p>
	 * 
	 * @param task
	 *        The running {@link Task} after whose end the action runs.
	 * @param action
	 *        The action to run.
	 */
	public void runAfterTaskDone(Task task, Runnable action) {
		synchronized (_afterTaskDoneActions) {
			_afterTaskDoneActions.computeIfAbsent(task, key -> new ArrayList<>()).add(action);
		}
	}

	private void removeAfterTaskDoneActions(Task task) {
		synchronized (_afterTaskDoneActions) {
			_afterTaskDoneActions.remove(task);
		}
	}

	private void runAfterTaskDoneActions(Task task) {
		List<Runnable> actions;
		synchronized (_afterTaskDoneActions) {
			actions = _afterTaskDoneActions.remove(task);
		}
		if (actions == null) {
			return;
		}
		for (Runnable action : actions) {
			try {
				action.run();
			} catch (Throwable ex) {
				Logger.error("Action registered to run after the end of task '" + task.getName() + "' failed.", ex,
					Scheduler.class);
			}
		}
	}

	private void checkForTaskEndResult(Task task) {
		if (task.getLog().getState() != TaskState.INACTIVE) {
			Logger.error("Task '" + task.getName() + "' ended, but no task end result was written.", Scheduler.class);
			_taskEndResultFix.add(task);
		}
	}

	/**
	 * Can be called by a {@link Task} that initially needed the maintenance mode, but does not need
	 * it any longer. The {@link Scheduler} will leave the maintenance mode if it otherwise would
	 * have left it when the task was done. (Which means: If the maintenance mode was requested for
	 * this task and the task was not started manually.)
	 * 
	 * @param waivingTask
	 *        Has to be the {@link Task} calling this method.
	 */
	public void waiveMaintenanceMode(Task waivingTask) {
		cleanupMaintenanceMode(waivingTask);
	}

	/**
	 * Can be called by a running {@link Task} that ends the maintenance mode itself, e.g. after a
	 * restart it triggers, to take over the maintenance mode this {@link Scheduler} entered for it.
	 * 
	 * <p>
	 * The maintenance mode is not left. When the {@link Task} is done, this {@link Scheduler} no
	 * longer leaves it. A maintenance mode this {@link Scheduler} did not enter for the given task
	 * (e.g. one that was entered manually before a forced run) is never taken over.
	 * </p>
	 * 
	 * <p>
	 * The counterpart that leaves the maintenance mode immediately is
	 * {@link #waiveMaintenanceMode(Task)}.
	 * </p>
	 * 
	 * @param task
	 *        Has to be the {@link Task} calling this method.
	 * @return Whether this {@link Scheduler} had entered the maintenance mode for the given task.
	 *         Only then, the task is responsible for leaving it.
	 */
	public boolean takeOverMaintenanceMode(Task task) {
		synchronized (_maintenanceModeLockObject) {
			if (_maintenanceModeRequester != task) {
				return false;
			}
			_maintenanceModeRequester = null;
		}
		Logger.info("Task '" + task.getName()
			+ "' took over the maintenance mode and is responsible for leaving it.", Scheduler.class);
		return true;
	}

	private void cleanupMaintenanceMode(Task task) {
		synchronized (_maintenanceModeLockObject) {
			if (_maintenanceModeRequester == task) {
				_maintenanceModeRequester = null;
				if (isInMaintenanceMode()) {
					leaveMaintenanceMode();
				} else {
					Logger.info("Task '" + task.getName()
						+ "' requested the maintenance mode, but it was deactivated before the task ended.",
						Scheduler.class);
				}
			}
		}
	}

	/**
	 * Recalculate the next execution time of the {@link Task}.
	 * <p>
	 * The {@link Task} has to be registered at the {@link Scheduler}.
	 * </p>
	 */
	private void reschedule(SchedulerEntry schedulerEntry, long notBefore) {
		Task task = schedulerEntry.getTask();
		task.calcNextShed(notBefore);
		synchronized (this) {
			SchedulerEntry.State state = schedulerEntry.getState();
			if ((state != SchedulerEntry.State.WAITING) && (state != SchedulerEntry.State.DONE)) {
				return;
			}
			long nextShed = task.getNextShed();
			if (nextShed != SchedulingAlgorithm.NO_SCHEDULE || task instanceof DataDrivenTask) {
				schedulerEntry.setState(SchedulerEntry.State.WAITING);
			} else {
				logNoNextSchedule(task);
				schedulerEntry.setState(SchedulerEntry.State.DONE);
			}
			setDate(schedulerEntry, nextShed);
		}
	}

	/**
	 * Sets the date of the given entry in the {@link #_timetable}, unless the entry has been
	 * {@link #removeTask(Task) removed}.
	 */
	private synchronized void setDate(SchedulerEntry entry, long date) {
		if (!entry.isRemoved()) {
			_timetable.schedule(entry, date);
		}
	}

	/** When to try again, what has failed now. */
	private long retryDate() {
		return after(now(), getConfig().getWaitAfterFailTime());
	}

	/** The date the given number of milliseconds after the given one. */
	private static long after(long date, long millis) {
		return millis > Long.MAX_VALUE - date ? Long.MAX_VALUE : date + millis;
	}

	/**
	 * Lets the dispatch thread wait for a date that has become the first one.
	 */
	private void nextDateChanged(boolean earlier) {
		// The dispatch thread itself calculates its waiting time after its changes.
		if (earlier && Thread.currentThread() != schedulerThread) {
			wakeUp();
		}
	}

	/** Milliseconds that pass independently of the system clock, only useful for differences. */
	private static long monotonicMillis() {
		return TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
	}

	/** View of the {@link Scheduler#now() scheduler time}. */
	private final class SchedulerClock extends Clock {

		@Override
		public long millis() {
			return now();
		}

		@Override
		public Instant instant() {
			return Instant.ofEpochMilli(millis());
		}

		@Override
		public ZoneId getZone() {
			return ZoneId.systemDefault();
		}

		@Override
		public Clock withZone(ZoneId zone) {
			throw new UnsupportedOperationException("Only the time is used.");
		}

	}

	/**
	 * Logs a message on level "info" that the given {@link Task} will not be scheduled anymore.
	 * 
	 * @param task
	 *        Is not allowed to be null.
	 */
	protected void logNoNextSchedule(Task task) {
		String message = "Task requested to be scheduled no more. Task: "
			+ StringServices.getObjectDescription(task);
		Logger.info(message, Scheduler.class);
	}

	/**
	 * Whether the {@link Task} is active, i.e. run automatically according to its schedules.
	 *
	 * <p>
	 * An inactive {@link Task} is never run automatically, but can be {@link #startTask(Task)
	 * started manually}.
	 * </p>
	 *
	 * <p>
	 * The {@link #isConfiguredActive(Task) configured state} applies, unless an administrator has
	 * overridden it with {@link #activate(Task)} or {@link #deactivate(Task)}. The override is
	 * stored cluster-wide in the {@link DBProperties} and remembers the configured state it was
	 * made against. When the configured state changes (e.g. by an application update), the
	 * override is dropped and the configured state applies.
	 * </p>
	 *
	 * <p>
	 * A block of the {@link Task} stored in the {@link DBProperties} is taken over on first read:
	 * A blocked {@link Task} is overridden inactive, an unblocked one active.
	 * </p>
	 *
	 * <p>
	 * If the override cannot be read from the database, the {@link Task} is considered inactive.
	 * </p>
	 *
	 * @return <code>false</code>, if the {@link Task} is not registered at the {@link Scheduler}.
	 *
	 * @throws NullPointerException
	 *         If the {@link Task} is null.
	 */
	public final boolean isActive(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (entry.hasValue()) {
			return isActive(entry.get());
		}
		return false;
	}

	/**
	 * The part of the implementation of {@link #isActive(Task)} that can be overridden by
	 * subclasses.
	 */
	protected boolean isActive(SchedulerEntry entry) {
		Maybe<Boolean> override = fetchActiveOverride(entry);
		if (override == null) {
			// Database failure, already logged.
			return false;
		}
		if (override.hasValue()) {
			return override.get().booleanValue();
		}
		return entry.isConfiguredActive();
	}

	/**
	 * Whether the {@link Task} is active by configuration, i.e. as long as no administrator
	 * overrides it.
	 *
	 * <p>
	 * For a configured {@link Task}, this is its
	 * {@link com.top_logic.util.sched.task.Task.Config#isEnabled() enabled} flag. A {@link Task}
	 * added by {@link #addTask(Task)} is configured active, one added by
	 * {@link #addDisabledTask(Task)} is configured inactive. A child of a {@link CompositeTask} is
	 * configured active, it runs whenever its parent runs.
	 * </p>
	 *
	 * @return <code>false</code>, if the {@link Task} is not registered at the {@link Scheduler}.
	 *
	 * @see #isActive(Task)
	 */
	public final boolean isConfiguredActive(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (entry.hasValue()) {
			return entry.get().isConfiguredActive();
		}
		return false;
	}

	/**
	 * Whether an administrator override of the {@link #isConfiguredActive(Task) configured state}
	 * is in effect for the {@link Task}.
	 *
	 * @return <code>false</code>, if the {@link Task} is not registered at the {@link Scheduler},
	 *         or the override cannot be read from the database.
	 *
	 * @see #isActive(Task)
	 * @see #resetActive(Task)
	 */
	public final boolean hasActiveOverride(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (!entry.hasValue()) {
			return false;
		}
		Maybe<Boolean> override = fetchActiveOverride(entry.get());
		return override != null && override.hasValue();
	}

	/**
	 * Makes the {@link Task} {@link #isActive(Task) active} cluster-wide and persistently.
	 *
	 * <p>
	 * If the {@link Task} is {@link #isConfiguredActive(Task) configured active}, this is a
	 * {@link #resetActive(Task) reset}.
	 * </p>
	 *
	 * @throws IllegalArgumentException
	 *         If the {@link Task} is not registered at the {@link Scheduler}.
	 */
	public final void activate(Task task) {
		setActive(task, true);
	}

	/**
	 * Makes the {@link Task} {@link #isActive(Task) inactive} cluster-wide and persistently.
	 *
	 * <p>
	 * If the {@link Task} is already running, that execution is not stopped. If the {@link Task}
	 * is {@link #isConfiguredActive(Task) configured inactive}, this is a
	 * {@link #resetActive(Task) reset}.
	 * </p>
	 *
	 * @throws IllegalArgumentException
	 *         If the {@link Task} is not registered at the {@link Scheduler}.
	 */
	public final void deactivate(Task task) {
		setActive(task, false);
	}

	/**
	 * Removes an administrator override of the {@link #isConfiguredActive(Task) configured state}
	 * of the {@link Task}, so that the configured state applies again.
	 *
	 * @throws IllegalArgumentException
	 *         If the {@link Task} is not registered at the {@link Scheduler}.
	 *
	 * @see #hasActiveOverride(Task)
	 */
	public final void resetActive(Task task) {
		SchedulerEntry entry = getRegisteredEntry(task);
		if (entry.isConfiguredActive()) {
			prepareActivation(entry);
		}
		storeActiveOverride(task, null);
		if (entry.isConfiguredActive()) {
			rescheduleActivated(entry);
			wakeUp();
		}
		notifyUpdate(task);
		Logger.info("Task '" + task.getName() + "' is reset to its configured state: "
			+ encodeState(entry.isConfiguredActive()), Scheduler.class);
	}

	private void setActive(Task task, boolean active) {
		SchedulerEntry entry = getRegisteredEntry(task);
		boolean configuredActive = entry.isConfiguredActive();
		String newValue;
		if (active == configuredActive) {
			newValue = null;
		} else {
			newValue = encodeActiveOverride(active, configuredActive);
		}
		if (active) {
			prepareActivation(entry);
		}
		storeActiveOverride(task, newValue);
		if (active) {
			rescheduleActivated(entry);
			wakeUp();
		}
		notifyUpdate(task);
		Logger.info("Task '" + task.getName() + "' is " + (active ? "activated" : "deactivated")
			+ (newValue == null ? " (configured state)." : " (overriding its configured state)."),
			Scheduler.class);
	}

	/**
	 * Informs a {@link DataDrivenTask} that is currently inactive, before it becomes active. From then
	 * on, each cluster node can start it.
	 */
	private void prepareActivation(SchedulerEntry entry) {
		Task task = entry.getTask();
		if (task instanceof DataDrivenTask && !isActive(entry)) {
			((DataDrivenTask) task).beforeActivation();
		}
	}

	private void rescheduleActivated(SchedulerEntry entry) {
		// The dispatch thread may just be skipping the task, as it was inactive.
		entry.requestStart();
		rescheduleTopLevel(entry);
		if (entry.getTask() instanceof DataDrivenTask) {
			((DataDrivenTask) entry.getTask()).requestSchedule();
		}
	}

	private SchedulerEntry getRegisteredEntry(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (!entry.hasValue()) {
			throw new IllegalArgumentException("Task '" + task.getName() + "' is not registered at the scheduler.");
		}
		return entry.get();
	}

	private void rescheduleTopLevel(SchedulerEntry entry) {
		if (!entry.isChild()) {
			reschedule(entry, now());
		}
	}

	/**
	 * Stores the administrator override of the active state of the given {@link Task}.
	 *
	 * @param value
	 *        The encoded override, see {@link #DB_PROPERTY_ACTIVE_OVERRIDE}. <code>null</code>
	 *        removes the override. A stored block (see {@link #DB_PROPERTY_BLOCKED_TASKS}) is
	 *        removed in any case.
	 */
	private void storeActiveOverride(Task task, String value) {
		RetryResult<Void, List<Throwable>> result =
			Retry.<Void, Throwable> retry(COMMIT_RETRIES, () -> {
				try {
					PooledConnection connection = _dbProperties.connectionPool().borrowWriteConnection();
					try {
						DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY,
							getPropertyNameActiveOverride(task), value);
						DBProperties.setProperty(connection, DBProperties.GLOBAL_PROPERTY,
							getPropertyNameTaskBlock(task), null);
						connection.commit();
					} finally {
						_dbProperties.connectionPool().releaseWriteConnection(connection);
					}
					return RetryResult.createSuccess();
				} catch (Throwable ex) {
					return RetryResult.createFailure(ex);
				}
			});
		if (!result.isSuccess()) {
			String message = "Failed to store the active state of task '" + task.getName() + "'.";
			throw ExceptionUtil.createException(message, result.getReason());
		}
	}

	/**
	 * Fetches the administrator override of the active state of the {@link Task} of the given
	 * {@link SchedulerEntry}.
	 *
	 * <p>
	 * Takes over a stored block (see {@link #DB_PROPERTY_BLOCKED_TASKS}) and drops an override made
	 * against another configured state, see {@link #isActive(Task)}.
	 * </p>
	 *
	 * @return The overriding active state, {@link Maybe#none()} if the configured state applies,
	 *         <code>null</code> if the database access failed.
	 */
	private Maybe<Boolean> fetchActiveOverride(SchedulerEntry entry) {
		Task task = entry.getTask();
		RetryResult<Maybe<Boolean>, List<Throwable>> result =
			Retry.<Maybe<Boolean>, Throwable> retry(COMMIT_RETRIES, () -> {
				try {
					return RetryResult.createSuccess(fetchActiveOverrideUnsafe(entry));
				} catch (Throwable ex) {
					return RetryResult.createFailure(ex);
				}
			});
		if (!result.isSuccess()) {
			String message = "Failed to fetch whether task '" + task.getName() + "' is active or not."
				+ " Pretending it is inactive, until the database is available again.";
			RuntimeException error = ExceptionUtil.createException(message, result.getReason());
			Logger.error(message, error, Scheduler.class);
			// As long as the database is unavailable, no task that may be deactivated is scheduled.
			// Throwing an exception instead would cause big problems because of the various
			// callers, and pretending the task is active would run tasks that were deactivated.
			return null;
		}
		return result.getValue();
	}

	private Maybe<Boolean> fetchActiveOverrideUnsafe(SchedulerEntry entry) throws SQLException {
		Task task = entry.getTask();
		boolean configuredActive = entry.isConfiguredActive();
		String overrideKey = getPropertyNameActiveOverride(task);
		String blockKey = getPropertyNameTaskBlock(task);
		ConnectionPool pool = _dbProperties.connectionPool();

		Map<String, String> values;
		PooledConnection readConnection = pool.borrowReadConnection();
		try {
			values = DBProperties.getProperties(readConnection, DBProperties.GLOBAL_PROPERTY, overrideKey, blockKey);
		} finally {
			pool.releaseReadConnection(readConnection);
		}
		String storedOverride = values.get(overrideKey);
		String storedBlock = values.get(blockKey);

		String newOverride = storedOverride;
		if (storedOverride == null && storedBlock != null) {
			boolean active = !isBlockedValue(task, storedBlock);
			newOverride = active == configuredActive ? null : encodeActiveOverride(active, configuredActive);
			Logger.info("Taking over the stored block '" + storedBlock + "' of task '" + task.getName()
				+ "' as active state override: " + (newOverride == null ? "none" : newOverride), Scheduler.class);
		}
		Maybe<Boolean> override = decodeActiveOverride(newOverride, configuredActive);
		if (newOverride != null && !override.hasValue()) {
			Logger.info("Dropping the active state override '" + newOverride + "' of task '" + task.getName()
				+ "', as its configured state is " + encodeState(configuredActive) + ".", Scheduler.class);
			newOverride = null;
		}

		if (storedBlock != null || !Objects.equals(storedOverride, newOverride)) {
			PooledConnection writeConnection = pool.borrowWriteConnection();
			try {
				DBProperties.setProperty(writeConnection, DBProperties.GLOBAL_PROPERTY, overrideKey, newOverride);
				DBProperties.setProperty(writeConnection, DBProperties.GLOBAL_PROPERTY, blockKey, null);
				writeConnection.commit();
			} finally {
				pool.releaseWriteConnection(writeConnection);
			}
		}
		return override;
	}

	private static boolean isBlockedValue(Task task, String storedBlock) {
		if (BLOCKED_VALUE.equals(storedBlock)) {
			return true;
		}
		if (!UNBLOCKED_VALUE.equals(storedBlock)) {
			Logger.warn("Invalid stored block '" + storedBlock + "' of task '" + task.getName()
				+ "', treating it as '" + UNBLOCKED_VALUE + "'.", Scheduler.class);
		}
		return false;
	}

	private static String encodeActiveOverride(boolean active, boolean configuredActive) {
		return encodeState(active) + ACTIVE_OVERRIDE_SEPARATOR + encodeState(configuredActive);
	}

	/**
	 * Decodes a {@link #DB_PROPERTY_ACTIVE_OVERRIDE} value.
	 *
	 * @return The overriding state, {@link Maybe#none()} if there is no value, the value is
	 *         invalid, it was made against another configured state than the given one, or it does
	 *         not differ from the configured state.
	 */
	private static Maybe<Boolean> decodeActiveOverride(String value, boolean configuredActive) {
		if (value == null) {
			return Maybe.none();
		}
		int separatorIndex = value.indexOf(ACTIVE_OVERRIDE_SEPARATOR);
		if (separatorIndex < 0) {
			return Maybe.none();
		}
		Boolean active = decodeState(value.substring(0, separatorIndex));
		Boolean rememberedConfiguredActive =
			decodeState(value.substring(separatorIndex + ACTIVE_OVERRIDE_SEPARATOR.length()));
		if (active == null || rememberedConfiguredActive == null) {
			return Maybe.none();
		}
		if (rememberedConfiguredActive.booleanValue() != configuredActive) {
			return Maybe.none();
		}
		if (active.booleanValue() == configuredActive) {
			return Maybe.none();
		}
		return Maybe.some(active);
	}

	private static String encodeState(boolean active) {
		return active ? STATE_ACTIVE : STATE_INACTIVE;
	}

	private static Boolean decodeState(String state) {
		if (STATE_ACTIVE.equals(state)) {
			return Boolean.TRUE;
		}
		if (STATE_INACTIVE.equals(state)) {
			return Boolean.FALSE;
		}
		return null;
	}

	private static String getPropertyNameActiveOverride(Task task) {
		return DB_PROPERTY_ACTIVE_OVERRIDE + task.getName();
	}

	private static String getPropertyNameTaskBlock(Task task) {
		return DB_PROPERTY_BLOCKED_TASKS + task.getName();
	}

	/** Is it allowed to run this {@link Task} in maintenance mode? */
	protected boolean isAllowedInMaintenanceMode(Task task) {
		return task.isForcedRun() || task.isMaintenanceModeSafe();
	}

	private boolean isInMaintenanceMode() {
		return getMaintenanceModeState() == MaintenanceWindowManager.IN_MAINTENANCE_MODE;
	}

	private boolean isEnteringMaintenanceMode() {
		return getMaintenanceModeState() == MaintenanceWindowManager.ABOUT_TO_ENTER_MAINTENANCE_MODE;
	}

	private int getMaintenanceModeState() {
		return MaintenanceWindowManager.getInstance().getMaintenanceModeState();
	}

	private long getTimeToWaitForMaintenanceMode() {
		long timeLeft = MaintenanceWindowManager.getInstance().getTimeLeft();
		if (timeLeft <= 0) {
			// never return 0 (thread would wait forever)
			// or negative value (Thread would throw IllegalArgumentException)
			return 1;
		}
		long maxPollingInterval = getConfig().getMaxMaintenanceModePollingInterval();
		if (timeLeft > maxPollingInterval) {
			/* wait at most the given number of milliseconds at once to avoid problems with big
			 * numbers from MaintenanceWindowManager specially if system is to be shut down */
			return maxPollingInterval;
		}
		return timeLeft;
	}

	private void waitForMaintenanceMode() {
		// Loop, as sleep can return early when interrupted or when the timer is inaccurate.
		while (true) {
			if (_shouldStop.get()) {
				break;
			}
			if (isInMaintenanceMode()) {
				Logger.info("Scheduler entered maintenance mode.", Scheduler.class);
				break;
			}
			internalWait(getTimeToWaitForMaintenanceMode());
		}
	}

	private void requestMaintenanceMode(final long requestedDelay) {
		long actualDelay = Math.max(requestedDelay, getMaintenanceModeMinDelay());
		Logger.info("Scheduler is requesting maintenance mode in " + actualDelay + " ms.", Scheduler.class);
		MaintenanceWindowManager.getInstance().enterMaintenanceWindow(actualDelay);
	}

	private long getMaintenanceModeMinDelay() {
		return MaintenanceWindowManager.getInstance().minIntervallInCluster;
	}

	private void leaveMaintenanceMode() {
		RetryResult<Void, List<Throwable>> result = Retry.retry(COMMIT_RETRIES, createExponentialBackoff(),
			this::leaveMaintenanceModeUnsafe);
		if (!result.isSuccess()) {
			String message = "Scheduler failed to leave the maintenance mode after " + COMMIT_RETRIES + " attempts."
				+ " The scheduler will continue working normally,"
				+ " but will also keep trying to leave the maintenance mode."
				+ " The maintenance mode will remain active until that succeeds or an administrator deactivates it.";
			RuntimeException retryError = ExceptionUtil.createException(message, result.getReason());
			Logger.error(retryError.getMessage(), retryError, Scheduler.class);
			_fixLeaveMaintenanceMode = true;
			wakeUp();
		}
	}

	private RetryResult<Void, Throwable> leaveMaintenanceModeUnsafe() {
		try {
			Logger.info("Scheduler is leaving maintenance mode.", Scheduler.class);
			MaintenanceWindowManager.getInstance().leaveMaintenanceWindow();
			return RetryResult.createSuccess();
		} catch (RuntimeException ex) {
			return RetryResult.<Void, Throwable> createFailure(ex);
		}
	}

	private void clearClusterLock(final Task task) {
		RetryResult<Void, List<Throwable>> result = Retry.retry(COMMIT_RETRIES, createExponentialBackoff(),
			() -> clearClusterLockUnsafe(task));
		if (!result.isSuccess()) {
			String message = "Scheduler failed to clear the cluster lock for task '" + task.getName() + "' after "
				+ COMMIT_RETRIES + " attempts. The scheduler will continue working normally,"
				+ "but will also keep on trying to release the lock."
				+ " Until that succeeds, the cluster lock will remain"
				+ " and prevent any other cluster node from executing this task.";
			RuntimeException retryError = ExceptionUtil.createException(message, result.getReason());
			Logger.error(retryError.getMessage(), retryError, Scheduler.class);
			_clusterLocksToFix.add(task);
		}
	}

	private RetryResult<Void, Throwable> clearClusterLockUnsafe(Task task) {
		TaskLogWrapper logWrapper = (TaskLogWrapper) task.getLog();
		Transaction transaction = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(I18NConstants.CLEARED_CLUSTER_LOCK__TASK.fill(task.getName()));
		try {
			logWrapper.tTouch();
			if (logWrapper.hasClusterLock()) {
				logWrapper.clearClusterLock();
				transaction.commit();
				return RetryResult.<Void, Throwable> createSuccess();
			} else if (logWrapper.isClusterLockSet()) {
				Logger.error("Cluster lock violation for task '" + task.getName() + "', lock value: name="
					+ StringServices.getObjectDescription(logWrapper.getClusterLockName()) + " id="
					+ logWrapper.getClusterLockId(), Scheduler.class);
				transaction.rollback();
				// "Success", as the lock is no longer held by this cluster node.
				return RetryResult.<Void, Throwable> createSuccess();
			} else {
				Logger.error("Cluster lock violation for task '" + task.getName() + "', lock has been reset.",
					Scheduler.class);
				// dito
				return RetryResult.<Void, Throwable> createSuccess();
			}
		} catch (KnowledgeBaseException ex) {
			transaction.rollback();
			return RetryResult.<Void, Throwable> createFailure(ex);
		} catch (RuntimeException ex) {
			transaction.rollback();
			return RetryResult.<Void, Throwable> createFailure(ex);
		} finally {
			transaction.rollback();
		}
	}

	/** Processes the end of the {@link Task}s that are no longer running. */
	protected void checkRunning() {
		Stack<SchedulerEntry> done = new Stack<>();
		synchronized (this) {
			for (SchedulerEntry entry : getRunningTopLevelEntries()) {
				if (hasTerminated(entry)) {
					done.push(entry);
				}
			}
		}
		if (!done.isEmpty()) {
            status.append(" Done ").append(done.size());
            handleDone(done);
        }
    }

	/**
	 * Whether the thread of the given running {@link SchedulerEntry} has terminated.
	 * 
	 * <p>
	 * If the run of the {@link Task} has ended, the thread is about to terminate. It is waited
	 * for, as the dispatch thread is {@link #wakeUp() woken up} by that thread before it has
	 * terminated.
	 * </p>
	 */
	private boolean hasTerminated(SchedulerEntry entry) {
		ScheduledThread thread = entry.getThread();
		if (thread.getState() == State.TERMINATED) {
			return true;
		}
		if (!entry.isRunEnded()) {
			return false;
		}
		try {
			thread.join(RUN_END_JOIN_TIME);
		} catch (InterruptedException ex) {
			Logger.error("Unexpected InterruptedException", ex, Scheduler.class);
		}
		if (thread.getState() == State.TERMINATED) {
			return true;
		}
		// Nothing else wakes up the scheduler when the thread terminates.
		wakeUp();
		return false;
	}

	/**
	 * Returns a new {@link Collection} containing the {@link SchedulerEntry}s for all running
	 * top-level tasks.
	 * <p>
	 * There is no guaranteed order.<br/>
	 * The returned {@link Collection} is modifiable and resizeable.
	 * </p>
	 * 
	 * @return Never <code>null</code>
	 */
	protected Collection<SchedulerEntry> getRunningTopLevelEntries() {
		return getEntries().getAllEntries(
			and(
				TopLevelSchedulerEntryFilter.INSTANCE,
				new SchedulerEntryStateFilter(SchedulerEntry.State.RUNNING)));
	}

    /**
     * The inner part of the run method that dispatches the work. 
     * 
     * Allow subclasses/Testcases to access this */ 
    protected void dispatch() {
		try {
			dispatchUnsafe();
		} catch (Throwable ex) {
			Logger.error("Scheduler failed. It might be in an inconsistent or broken state, "
				+ "but will try to continue its work and fix its state. Cause: " + ex.getMessage(),
				ex, Scheduler.class);

			// If this problem will directly occur again on next dispatch, the server would flood
			// the log when not delaying for some time.
			internalWait(getConfig().getWaitAfterFailTime());
			// Continue with the work the failed round has left.
			wakeUp();
		}
	}

	private void dispatchUnsafe() {
		// The actual scheduling code has to run with a ThreadContext,
		// as some of the tasks persist their information in the KnowledgeBase.
		// And as the scheduler changes causes changes to these information,
		// it needs a ThreadContext to commit them.
		ThreadContext.inSystemContext(getClass(), this::dispatchWithThreadContext);
	}

	/** Performs one scheduling step. Must be called within a thread context. */
	protected void dispatchWithThreadContext() {
		setStartTime();

		waitForWork();
		if (_shouldStop.get()) {
			return;
		}

		// ensure that the Scheduler finds the current results.
		updateSessionRevision();
        status.setLength(0);
		if (isSuspended()) {
			logDebug(Scheduler.class.getSimpleName() + " is suspended.");
			return;
		}
		adjustDispatchStart();
		List<SchedulerEntry> due = _timetable.takeDue();
		status.append("Checking Tasks [");
		checkOvertime(due);
		checkRunning();
        status.append(']');
		if (_shouldStop.get()) {
            return; 
        }
		status.append(" Running Tasks [");
		startTasks();
        status.append(']');
		applyFixes();
		if (monotonicMillis() >= _nextCheck) {
			// The due tasks have been started before, so that none of them is skipped.
			checkPlan();
			_nextCheck = after(monotonicMillis(), pollingInterval);
		}
    }

	/**
	 * Moves the {@link #getDispatchStart() start of the dispatch} to the current time, if the system
	 * clock has been set back before it.
	 * 
	 * <p>
	 * Otherwise, all runs until the clock reaches that time again would count as runs before the
	 * start, so that a task to be run {@link OnStartup on startup} would run over and over.
	 * </p>
	 */
	private void adjustDispatchStart() {
		long now = now();
		if (_dispatchStart > now) {
			_dispatchStart = now;
		}
	}

	/**
	 * Calculates the dates of all entries that are not due anew, e.g. for the case that the system
	 * clock has been changed.
	 */
	private void checkPlan() {
		long now = now();
		_timetable.recalculate(entry -> recalculateDate(entry, now));
		requestSchedules();
	}

	private synchronized long recalculateDate(SchedulerEntry entry, long now) {
		long date = _timetable.getDate(entry);
		switch (entry.getState()) {
			case RUNNING:
				return Math.min(date, after(now, entry.isOvertimeIgnored() ? timeToKill : maxTasktime));
			case WAITING:
				Task task = entry.getTask();
				long nextShed = task.getNextShed();
				if (nextShed != SchedulingAlgorithm.NO_SCHEDULE && nextShed <= now) {
					// A due run waits for the repetition of its start, it must not be skipped.
					return Math.min(date, after(now, getConfig().getWaitAfterFailTime()));
				}
				return task.calcNextShed(now);
			default:
				return date;
		}
	}

	private void updateSessionRevision() {
		try {
			HistoryUtils.updateSessionRevision();
		} catch (MergeConflictException ex) {
			Logger.error("Merge conflict.", ex, Scheduler.class);
		}
	}

	/**
	 * Suspends this thread until new work has to be done.
	 * 
	 * <p>
	 * Waits for the next date of a {@link Task}, but at most until the next check of the plan (see
	 * {@link #getPollingInterval()}), or until the scheduler is {@link #wakeUp() woken up} or
	 * {@link #signalStop() should stop}.
	 * </p>
	 */
	protected void waitForWork() {
		long waitTime = getWaitTime();
		status.append(" ... sleeping ").append(DebugHelper.getTime(waitTime));
		Logger.info(status.toString(), this);
		internalWait(waitTime, true);
	}

	private long getWaitTime() {
		if (isSuspended()) {
			// Dates passing by have no effect.
			return pollingInterval;
		}
		long now = monotonicMillis();
		long result = Math.min(_timetable.getDelay(), _nextCheck - now);
		if (hasOpenFixes()) {
			result = Math.min(result, _nextFixAttempt - now);
		}
		return Math.max(0, result);
	}

	/**
	 * Sleep for the given amount of milliseconds.
	 * <p>
	 * Returns early when the scheduler {@link #signalStop() should stop}.
	 * </p>
	 * <p>
	 * Values <= 0 mean: Don't wait.
	 * </p>
	 */
	private void internalWait(long waitTime) {
		internalWait(waitTime, false);
	}

	/**
	 * Sleep for the given amount of milliseconds.
	 * 
	 * @param waitTime
	 *        Milliseconds to wait at most. Values <= 0 mean: Don't wait.
	 * @param consumeWakeUp
	 *        Whether to return early on a {@link #wakeUp()} and consume it. Only the dispatch
	 *        thread waiting for work does so.
	 */
	private void internalWait(long waitTime, boolean consumeWakeUp) {
		_waitLock.lock();
		try {
			long nanosLeft = TimeUnit.MILLISECONDS.toNanos(waitTime);
			while (!_shouldStop.get() && !(consumeWakeUp && _wakeUpPending) && nanosLeft > 0) {
				nanosLeft = _waitCondition.awaitNanos(nanosLeft);
			}
			if (consumeWakeUp) {
				_wakeUpPending = false;
			}
		} catch (InterruptedException ex) {
			Logger.error("Unexpected InterruptedException", ex, this);
		} finally {
			_waitLock.unlock();
		}
	}

	private void applyFixes() {
		if (!hasOpenFixes() || monotonicMillis() < _nextFixAttempt) {
			return;
		}
		leaveMaintenanceModeFix();
		releaseClusterLocksFix();
		writeTaskEndedResultFix();
		fixTaskLog();
		_nextFixAttempt = monotonicMillis();
		if (hasOpenFixes()) {
			_nextFixAttempt = after(_nextFixAttempt, getConfig().getWaitAfterFailTime());
		}
	}

	private boolean hasOpenFixes() {
		return _fixLeaveMaintenanceMode || !_clusterLocksToFix.isEmpty() || !_taskEndResultFix.isEmpty()
			|| !_taskLogsToFix.isEmpty();
	}

	private void leaveMaintenanceModeFix() {
		if (!_fixLeaveMaintenanceMode) {
			return;
		}
		Logger.info("Applying Fix: Deactivate Maintenance Mode.", Scheduler.class);
		try {
			synchronized (_maintenanceModeLockObject) {
				if (!isInMaintenanceMode()) {
					_fixLeaveMaintenanceMode = false;
					Logger.info("Applied Fix: Maintenance Mode was already deactivated.", Scheduler.class);
					return;
				}
			}
			Logger.info("Applying fix: Maintenance Mode is still active.", Scheduler.class);
			RetryResult<Void, Throwable> result = leaveMaintenanceModeUnsafe();
			if (result.isSuccess()) {
				_fixLeaveMaintenanceMode = false;
				Logger.info("Applied Fix: Deactivated Maintenance Mode.", Scheduler.class);
			} else {
				Throwable reason = result.getReason();
				Logger.error("Fix failed: Scheduler failed to leave the maintenance mode."
					+ " It will try again later. Cause: " + reason.getMessage(), reason, Scheduler.class);
			}
		} catch (Throwable ex) {
			Logger.error("Fix failed: Scheduler failed to leave the maintenance mode."
				+ " It will try again later. Cause: " + ex.getMessage(), ex, Scheduler.class);
		}
	}

	private void releaseClusterLocksFix() {
		if (_clusterLocksToFix.isEmpty()) {
			return;
		}
		Logger.info("Applying Fixes: Removing cluster locks.", Scheduler.class);
		Iterator<Task> fixesIterator = _clusterLocksToFix.iterator();
		while (fixesIterator.hasNext()) {
			Task task = fixesIterator.next();
			try {
				Logger.info("Applying Fix: Removing cluster lock for task '" + task.getName() + "'.", Scheduler.class);
				forceUncheckedMarkTaskAsInactive(task);
				fixesIterator.remove();
				Logger.info(
					"Applied Fix: Removed cluster lock for task '" + task.getName() + "'.", Scheduler.class);
			} catch (Throwable ex) {
				Logger.error("Fix failed: Scheduler failed to remove cluster lock for task '" + task.getName()
					+ "'. It will try again later. Cause: " + ex.getMessage(), ex, Scheduler.class);
			}
		}
	}

	private void forceUncheckedMarkTaskAsInactive(Task task) {
		TaskLogWrapper logWrapper = (TaskLogWrapper) task.getLog();
		Transaction transaction = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(I18NConstants.COMPLETED_TASK__TASK.fill(task.getName()));
		try {
			logWrapper.forceUncheckedMarkTaskAsInactive(task, I18NConstants.TASK_MARKED_AS_DONE_BY_SCHEDULER);
			transaction.commit();
		} finally {
			transaction.rollback();
		}
	}

	private void writeTaskEndedResultFix() {
		if (_taskEndResultFix.isEmpty()) {
			return;
		}
		Logger.info("Applying Fixes: Writing task end results.", Scheduler.class);
		Iterator<Task> fixesIterator = _taskEndResultFix.iterator();
		while (fixesIterator.hasNext()) {
			Task task = fixesIterator.next();
			try {
				Logger.info(
					"Applying Fix: Writing task end result for task '" + task.getName() + "'.", Scheduler.class);
				task.getLog().taskDied(I18NConstants.TASK_DONE_WITHOUT_RESULT);
				fixesIterator.remove();
				Logger.info("Applied Fix: Wrote task end result for task '" + task.getName() + "'.", Scheduler.class);
			} catch (Throwable ex) {
				Logger.error("Fix failed: Scheduler failed to write missing result for task '" + task.getName()
					+ "'. It will try again later. Cause: " + ex.getMessage(), ex, Scheduler.class);
			}
		}
	}

	private void fixTaskLog() {
		if (_taskLogsToFix.isEmpty()) {
			return;
		}
		Logger.info("Applying Fixes: Fixing task logs.", Scheduler.class);
		Iterator<String> fixesIterator = _taskLogsToFix.iterator();
		while (fixesIterator.hasNext()) {
			String taskName = fixesIterator.next();
			Maybe<Task> maybeTask = getTask(taskName);
			if (!maybeTask.hasValue()) {
				Logger.info("Fix failed: Fixing log of task '" + taskName + "' is not possible,"
					+ " as the Task is no longer registered at the Scheduler.", Scheduler.class);
				fixesIterator.remove();
				continue;
			}
			Task task = maybeTask.get();
			try {
				Logger.info("Applying Fix: Fixing log of task '" + task.getName() + "'.", Scheduler.class);
				// TransientTaskLogs are empty and therefore never corrupted on startup.
				// Therefore, this cast is safe here.
				TaskLogWrapper logWrapper = (TaskLogWrapper) task.getLog();
				RetryResult<Void, Throwable> result = logWrapper.tryStartupNodeClean(task);
				if (result.isSuccess()) {
					fixesIterator.remove();
					Logger.info("Applied Fix: Fixed log of task '" + task.getName() + "'.", Scheduler.class);
					startAfterFix(task);
				} else {
					Throwable reason = result.getReason();
					Logger.error("Fix failed: Scheduler failed to fix log of task '" + task.getName()
						+ "', will try again later. Cause: " + reason.getMessage(), reason, Scheduler.class);
				}
			} catch (Throwable ex) {
				Logger.error("Fix failed: Scheduler failed to fix log of task '" + task.getName()
					+ "'. It will try again later. Cause: " + ex.getMessage(), ex, Scheduler.class);
			}
		}
	}

	/** Lets a waiting {@link Task} start at its schedule again. */
	private synchronized void startAfterFix(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (entry.hasValue() && !entry.get().isChild()
			&& entry.get().getState() == SchedulerEntry.State.WAITING) {
			setDate(entry.get(), task.getNextShed());
		}
	}

	/**
	 * Add a {@link TaskLog} that has to be fixed by the scheduler. Until then, the {@link Task}
	 * will not be scheduled.
	 */
	public void addTaskLogToFix(String taskName) {
		_taskLogsToFix.add(taskName);
		wakeUp();
	}

	/** Main Loop that will execute {@link Task}s */
	@Override
	public void run() {
		MaintenanceWindowManager maintenanceWindow = MaintenanceWindowManager.getInstance();
		// A task may wait for the end of the maintenance mode.
		MaintenanceStateListener stateListener = (sender, oldState, newState) -> wakeUp();
		maintenanceWindow.addMaintenanceStateListener(stateListener);
        try {
			initThread();
			_nextCheck = after(monotonicMillis(), pollingInterval);
			while (!_shouldStop.get()) {
			    dispatch();
			}
			shutDownThread();
		} catch (Throwable ex) {
			String message = "Scheduler failed. Tasks can no longer be scheduled. Cause: " + ex.getMessage();
			Logger.fatal(message, ex, Scheduler.class);
			throw new RuntimeException(message, ex);
		} finally {
			maintenanceWindow.removeMaintenanceStateListener(stateListener);
		}
    }

	private final void initThread() {
		ThreadContext.inSystemContext(getClass(), this::initThreadWithThreadContext);
	}

	/**
	 * Initialization of the {@link Scheduler} in its own {@link Thread}.
	 */
	protected void initThreadWithThreadContext() {
		synchronized (this) {
			// A task added from now on is attached by the adding thread, see attach().
			_isDuringModuleStartup = false;
		}
		/* Initializing a {@link TaskLog} can cause a transaction that should not happen
		 * indeterministically on their first access. Additionally, the logs are checked for
		 * consistency problems caused by killed cluster nodes. That can cause transactions that
		 * might need to be rolled back. This must not happen during system startup, as there is an
		 * enclosing transaction that is not allowed to be rolled back. */
		attachTasks();
	}

	/**
	 * Initialize the {@link TaskLog}s.
	 */
	protected void attachTasks() {
		for (SchedulerEntry entry : getEntries().getTopLevelEntries()) {
			attach(entry);
		}
	}

	/**
	 * Attach the {@link Task} to this {@link Scheduler}.
	 * 
	 * <p>
	 * {@link Task#attachTo(Scheduler)} runs outside the monitor of this {@link Scheduler}, as it can
	 * commit the {@link TaskLog} of the {@link Task}. It excludes a concurrent
	 * {@link #removeTask(Task)} of the same {@link Task} through the lock of the
	 * {@link SchedulerEntry}.
	 * </p>
	 */
	protected void attach(SchedulerEntry entry) {
		synchronized (this) {
			/* Tasks cannot be attached during the module startup, as there is an outer transaction
			 * that is not allowed to be rolled back, but attaching a Task can cause its TaskLog to
			 * be committed. */
			if (_isDuringModuleStartup) {
				return;
			}
			if (!entry.beginAttach()) {
				return;
			}
		}
		entry.completeAttach(this);
		requestSchedules();
	}

    /** Handle the shutting down */
	protected void shutDownThread() {
		// Has to run with a ThreadContext, as some of the tasks persist
		// their information in the KnowledgeBase. And as this method
		// changes causes changes to these information,
		// it needs a ThreadContext to commit them.
		ThreadContext.inSystemContext(getClass(), this::shutDownThreadWithThreadContext);
	}

	private void shutDownThreadWithThreadContext() {
        status.setLength(0);
        status.append("Shutting Down");

		int runCount = getActiveEntries().size();
        if (runCount == 0) {
            return; // fine fine
        }
        
        status.append(" Tasks");
		signalShutdown();
		// Process tasks that have already ended, before waiting for the others.
		checkRunning();
		runCount = getActiveEntries().size();
        
		int countdown = getConfig().getShutdownCountdown();
        long sleep     = timeToKill / countdown;
		while (runCount > 0 && countdown-- > 0) {
			awaitRunEnd(sleep);
			checkRunning();
			runCount = getActiveEntries().size();
        }
        Logger.info(status.toString(), this);
		if (runCount > 0) {
			Logger.error("Tasks still running after the time to kill of " + timeToKill + " ms at shutdown: "
				+ getActiveEntries().stream().map(entry -> entry.getTask().getName()).toList(), this);
		}
    }

	/**
	 * Waits until the threads of all active {@link Task}s have ended, at most the given time.
	 */
	private void awaitRunEnd(long maxWait) {
		long deadline = System.currentTimeMillis() + maxWait;
		for (SchedulerEntry entry : getActiveEntries()) {
			ScheduledThread thread = entry.getThread();
			if (thread == null) {
				continue;
			}
			long timeLeft = deadline - System.currentTimeMillis();
			if (timeLeft <= 0) {
				return;
			}
			try {
				thread.join(timeLeft);
			} catch (InterruptedException ex) {
				return;
			}
		}
	}

    /**
     * Acessor for the polling interval, default DEFAULT_POLLING_INTERVAL.
     */
    public long getPollingInterval() {
        return pollingInterval;
    }
    
    /**
	 * Is the {@link Task} registered at the Scheduler?
	 */
	public boolean isKnown(Task task) {
		return getEntries().get(task).hasValue();
    }
    
    /**
     * This method returns the maximum task time.
     */
    public long getMaxTasktime() {
        return (this.maxTasktime);
    }
    
    /**
     * This method returns the maximum number of tasks.
     */
    public int getMaxTask() {
        return (this.maxTask);
    }
    
    /**
	 * This method returns the number of Tasks (exclusive running ones).
	 */
    public int getNumTasks() {
		return getEntries().getTopLevelEntries().size();
    }

    /**
	 * This method returns the number of currently running top-level {@link Task}s.
	 * <p>
	 * Includes starting {@link Task}s.
	 * </p>
	 */
	public int getNumRunningTasks() {
		return getActiveEntries().size();
    }

	/**
	 * The {@link Task}s that are running or starting.
	 */
	protected Collection<SchedulerEntry> getActiveEntries() {
		Filter<? super SchedulerEntry> isActive = or(
			new SchedulerEntryStateFilter(SchedulerEntry.State.RUNNING),
			new SchedulerEntryStateFilter(SchedulerEntry.State.STARTING),
			new SchedulerEntryStateFilter(SchedulerEntry.State.WAITING_FOR_MAINTENANCE_MODE));
		return getEntries().getAllEntries(
			and(TopLevelSchedulerEntryFilter.INSTANCE, isActive));
	}

    /**
     * This method returns the status.
     */
    public String getStatus() {
        return status.toString();
    }

    /**
	 * The time at which this scheduler started its latest dispatch round.
	 * 
	 * @return The requested time, may be <code>null</code>.
	 * 
	 * @see #getDispatchStart()
	 */
	public synchronized Date getStartTime() {
		return startTime;
	}

	private synchronized void setStartTime() {
		startTime = nowDate();
	}

	/**
	 * The time at which this {@link Scheduler} started dispatching {@link Task}s.
	 * 
	 * <p>
	 * The {@link Scheduler} starts dispatching, when all services have started, or immediately
	 * with the service, if the module system is already {@link ModuleUtil#isRunning() running}. If
	 * the system clock is set back before the start, the start moves to the current time.
	 * </p>
	 * 
	 * @return The start time in milliseconds, or {@link SchedulingAlgorithm#NO_SCHEDULE}, if this
	 *         {@link Scheduler} has not yet started dispatching.
	 */
	public long getDispatchStart() {
		return _dispatchStart;
	}

	/** Log a message on level "Debug". */
	protected void logDebug(String message) {
		if (Logger.isDebugEnabled(Scheduler.class)) {
			Logger.debug(message, Scheduler.class);
		}
	}

	/** Log a message on level "Info". */
	protected void logInfo(String message) {
		Logger.info(message, Scheduler.class);
	}

	/** Log a message with exception on level "error". */
	protected void logError(String message, Throwable throwable) {
		Logger.error(message + " Cause: " + throwable.getMessage(), throwable, Scheduler.class);
	}

	@Override
	public void suspend() {
		_suspended = true;
		logInfo("Suspending");
	}

	@Override
	public void resume() {
		skipAllMissedSchedules();
		_suspended = false;
		wakeUp();
		logInfo("Resuming");
	}

	private synchronized void skipAllMissedSchedules() {
		for (SchedulerEntry entry : getEntries().getTopLevelEntries()) {
			Task task = entry.getTask();
			long now = now();
			long nextShed = task.getNextShed();
			if (nextShed != SchedulingAlgorithm.NO_SCHEDULE && nextShed < now && markAsRunUnlessForced(task, now)) {
				if (entry.getState() == SchedulerEntry.State.WAITING) {
					reschedule(entry, now);
				} else {
					task.calcNextShed(now);
				}
			}
		}
	}

	@Override
	public boolean isSuspended() {
		return _suspended;
	}

    /**
     * Return our Name as Description.
     */
    @Override
	public String getDescription() {
        return getName();
    }
    
    /**
     * true since we actually use XMLProperties.
     * 
     * @see com.top_logic.basic.Reloadable#usesXMLProperties()
     */
    @Override
	public boolean usesXMLProperties() {
        return true;
    }

    @Override
	public boolean reload() {
		boolean unreportedError = true;
		try {
			Logger.info("Restarting Scheduler.", Scheduler.class);
			ModuleUtil.INSTANCE.restart(Scheduler.Module.INSTANCE, null);
			Logger.info("Scheduler restarted successfully.", Scheduler.class);
			unreportedError = false;
			return true;
		} catch (RuntimeException ex) {
			Logger.fatal(RESTART_FAILED + " Cause: " + ex.getMessage(), ex, Scheduler.class);
			unreportedError = false;
			throw new RuntimeException(RESTART_FAILED + ex.getMessage(), ex);
		} catch (RestartException ex) {
			Logger.fatal(RESTART_FAILED + " Cause: " + ex.getMessage(), ex, Scheduler.class);
			unreportedError = false;
			throw new RuntimeException(RESTART_FAILED + ex.getMessage(), ex);
		} finally {
			if (unreportedError) {
				Logger.fatal(RESTART_FAILED, Scheduler.class);
			}
		}
    }

    @Override
	public String getName() {
		return threadName;
    }

	/** The {@link Scheduler}, if the service is active, <code>null</code> otherwise. */
    @CalledByReflection
    public static Scheduler getSchedulerInstance() {
		if (!Module.INSTANCE.isActive()) {
			return null;
		}
    	return Module.INSTANCE.getImplementationInstance();
    }
    
	/**
	 * Starts the service.
	 * 
	 * <p>
	 * {@link Task}s are not dispatched before the module system is {@link ModuleUtil#isRunning()
	 * running}: The dispatch thread starts, when the start or restart that includes this service
	 * has started all services, and all services of the application are active. Without an
	 * application that has started its services, e.g. when a test starts single services, no task
	 * is dispatched.
	 * </p>
	 */
    @Override
    protected void startUp() {
    	super.startUp();
		synchronized (_dispatchLock) {
			_active = true;
		}
		ModuleUtil moduleUtil = ModuleUtil.INSTANCE;
		if (!moduleUtil.isRunning()) {
			logInfo("Dispatching tasks starts when all services have started.");
		}
		moduleUtil.whenRunning(_startDispatch);

        ReloadableManager.getInstance().addReloadable(this);

    }

	/**
	 * Starts the dispatch thread.
	 *
	 * <p>
	 * The first round of the dispatch thread starts the due {@link Task}s, e.g. those scheduled
	 * {@link OnStartup on startup}, right away.
	 * </p>
	 */
	private void startDispatch() {
		synchronized (_dispatchLock) {
			if (!_active || schedulerThread != null) {
				return;
			}
			_dispatchStart = now();
			wakeUp();
			startNewThread();
		}
	}

	@Override
	protected void shutDown() {
		ModuleUtil.INSTANCE.cancelWhenRunning(_startDispatch);
		Thread thread;
		synchronized (_dispatchLock) {
			_active = false;
			thread = schedulerThread;
		}
		if (thread != null) {
			signalStop();
			try {
				// Tasks must not be detached while the dispatch thread waits for them to end.
				thread.join(timeToKill + getConfig().getShutdownJoinTime());
			} catch (InterruptedException e) {
				e.printStackTrace(); // This is ok here
			}

			if (thread.isAlive())
				System.err.println("Scheduler still running");
		}
		unregisterTasks();
		super.shutDown();
	}

	private void unregisterTasks() {
		// Copy the list to prevent concurrent modification error
		for (Task task : new ArrayList<>(getKnownTopLevelTasks())) {
			removeTask(task);
		}
	}

	/**
	 * {@link BasicRuntimeModule} for access to the {@link Scheduler}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	public static final class Module extends TypedRuntimeModule<Scheduler> {

		/**
		 * Sole module instance.
		 */
		public static final Module INSTANCE = new Module();

		private Module() {
			// singleton
		}

		@Override
		public Class<Scheduler> getImplementation() {
			return Scheduler.class;
		}

	}

	/**
	 * The update queue for {@link TaskListenerNotification task updates}.
	 */
	public GCQueue<TaskListenerNotification> getTaskUpdateQueue() {
		return taskListenerRegistry;
	}

	/**
	 * Force the execution of the given {@link Task} in the next possible time slot.
	 *
	 * <p>
	 * The dispatch thread is {@link #wakeUp() woken up}, so that the task starts right away, unless
	 * the scheduler is {@link #isSuspended() suspended}, the maximum number of tasks is running, or
	 * the task has to wait (e.g. for the maintenance mode or its cluster lock).
	 * </p>
	 *
	 * <p>
	 * If the task is run before the given time anyway, the task is run at the requested time,
	 * again. <br/>
	 * If the task is not {@link Task#isNodeLocal() node local} and is run on another cluster node,
	 * the forced run will still be executed. <br/>
	 * The task is started regardless of whether it is {@link #isActive(Task) active}.
	 * </p>
	 */
	public void startTask(Task task) {
		Maybe<SchedulerEntry> handle = getEntries().get(task);
		if (handle.hasValue()) {
			SchedulerEntry entry = handle.get();

			Logger.info("Task '" + task.getName() + "' is started manually.", Scheduler.class);

			long now;
			synchronized (this) {
				// See markAsRunUnlessForced().
				now = now();
				task.forceRun(now);
				entry.requestStart();
			}
			reschedule(entry, now);
			notifyUpdate(task);
			wakeUp();
		}
	}

	/**
	 * The label of the {@link Task}: its translation, if the application provides one, otherwise
	 * its name.
	 *
	 * @see I18NConstants#TASK_NAMES
	 */
	public static String getTaskLabel(Task task) {
		String name = task.getName();
		return Resources.getInstance().getString(I18NConstants.TASK_NAMES.key(name), name);
	}

	/**
	 * The configuration the {@link Task} was created from.
	 *
	 * @return The entry of the {@link SchedulerConfig#getTasks() configured tasks} of this
	 *         {@link Scheduler} with the name of the {@link Task}; <code>null</code> for a
	 *         {@link Task} that is not configured here, e.g. one {@link #addTask(Task) added} by
	 *         the application or a subtask of a composite task.
	 */
	public Task.Config<?> getTaskConfiguration(Task task) {
		return getConfig().getTasks().get(task.getName());
	}

	/**
	 * When the {@link Task} is run next.
	 *
	 * @return <code>null</code>, if no run is planned: the {@link Task} is not {@link #isActive(Task)
	 *         active} and has not been {@link #startTask(Task) started manually}, or its schedule
	 *         has no further date.
	 */
	public Date getNextRun(Task task) {
		if (!task.isForcedRun() && !isActive(task)) {
			return null;
		}
		long next = task.getNextShed();
		return next > 0 ? new Date(next) : null;
	}

	/**
	 * The cluster node holding the cluster lock of the {@link Task}: its name followed by its id in
	 * parentheses.
	 *
	 * <p>
	 * A {@link Task} that is not {@link Task#isNodeLocal() node local} and is
	 * {@link Task#isPersistent() persistent} is run on one cluster node at a time: the node running
	 * it holds its cluster lock.
	 * </p>
	 *
	 * @return <code>null</code>, if the {@link Task} cannot have a cluster lock, or no node holds
	 *         it.
	 *
	 * @see #releaseClusterLock(Task)
	 */
	public static String getClusterLockHolder(Task task) {
		if (task.isNodeLocal() || !task.isPersistent()) {
			return null;
		}
		TaskLogWrapper log = (TaskLogWrapper) task.getLog();
		if (log == null || !log.isClusterLockSet()) {
			return null;
		}
		return log.getClusterLockName() + " (" + log.getClusterLockId() + ")";
	}

	/**
	 * Why the cluster lock of the {@link Task} cannot be {@link #releaseClusterLock(Task) released}.
	 *
	 * <p>
	 * A lock held by this cluster node for a run in progress here is never stale and is therefore
	 * not released: the run releases it when it ends.
	 * </p>
	 *
	 * @return <code>null</code>, if the cluster lock is set and can be released.
	 *
	 * @see #canReleaseClusterLock(Task)
	 */
	public ResKey getClusterLockReleaseProblem(Task task) {
		if (task.isNodeLocal()) {
			return I18NConstants.ERROR_CLUSTER_LOCK_TASK_NODE_LOCAL__TASK.fill(task.getName());
		}
		if (!task.isPersistent()) {
			return I18NConstants.ERROR_CLUSTER_LOCK_TASK_NOT_PERSISTENT__TASK.fill(task.getName());
		}
		TaskLogWrapper log = (TaskLogWrapper) task.getLog();
		if (log == null || !log.isClusterLockSet()) {
			return I18NConstants.ERROR_CLUSTER_LOCK_NOT_SET__TASK.fill(task.getName());
		}
		if (log.hasClusterLock() && isRunningHere(task)) {
			return I18NConstants.ERROR_CLUSTER_LOCK_TASK_RUNNING_HERE__TASK.fill(task.getName());
		}
		return null;
	}

	/**
	 * Whether a run of the {@link Task} is in progress in a thread of this {@link Scheduler}.
	 */
	private boolean isRunningHere(Task task) {
		Maybe<SchedulerEntry> entry = getEntries().get(task);
		if (!entry.hasValue()) {
			return false;
		}
		SchedulerEntry runningEntry = entry.get();
		return runningEntry.getThread() != null && !runningEntry.isRunEnded();
	}

	/**
	 * Whether the cluster lock of the {@link Task} is set and can be
	 * {@link #releaseClusterLock(Task) released}.
	 *
	 * @see #getClusterLockReleaseProblem(Task)
	 */
	public boolean canReleaseClusterLock(Task task) {
		return getClusterLockReleaseProblem(task) == null;
	}

	/**
	 * Releases the cluster lock of the {@link Task} manually, regardless of the cluster node
	 * holding it, and marks the {@link Task} and its unfinished results as ended.
	 *
	 * <p>
	 * This repairs a lock left behind by a cluster node that died while running the {@link Task}.
	 * <b>If the {@link Task} is still running on another node holding the lock, or about to start,
	 * releasing the lock lets a further node run it at the same time, which can corrupt data.</b>
	 * The lock of a run in progress on this node is not released, see
	 * {@link #getClusterLockReleaseProblem(Task)}.
	 * The release is therefore logged as a warning, naming the {@link Task}, the node that held
	 * the lock and the acting user.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the cluster lock {@link #canReleaseClusterLock(Task) cannot be released}.
	 * @throws KnowledgeBaseRuntimeException
	 *         If the release cannot be committed.
	 */
	public void releaseClusterLock(Task task) {
		ResKey problem = getClusterLockReleaseProblem(task);
		if (problem != null) {
			throw new TopLogicException(problem);
		}
		String holder = getClusterLockHolder(task);
		Transaction transaction = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(I18NConstants.RELEASED_CLUSTER_LOCK__TASK.fill(task.getName()));
		try {
			((TaskLogWrapper) task.getLog()).forceUncheckedMarkTaskAsInactive(task,
				I18NConstants.TASK_ENDED_BY_CLUSTER_LOCK_RELEASE__TASK.fill(task.getName()));
			transaction.commit();
		} catch (KnowledgeBaseException ex) {
			throw new KnowledgeBaseRuntimeException(
				"Failed to release the cluster lock of task '" + task.getName() + "'.", ex);
		} finally {
			transaction.rollback();
		}
		Logger.warn("Cluster lock of task '" + task.getName() + "' held by cluster node " + holder
			+ " released manually by user '" + actingUserName() + "'.", Scheduler.class);
	}

	/**
	 * Tells the {@link Task} to stop its current run.
	 *
	 * <p>
	 * The {@link Task} stops at the next point its implementation checks for the request; until
	 * then its state is {@link TaskState#CANCELING}. The request is logged with the acting user.
	 * </p>
	 *
	 * <p>
	 * The request {@link CancelScope#cancel() cancels} the {@link Task#getCancelScope() scope} of
	 * the current run: a wait of the run in that scope (e.g. {@link CancelScope#sleep(long)}) ends
	 * at once. The thread running the task is not interrupted otherwise.
	 * </p>
	 *
	 * @return Whether the {@link Task} accepted the request.
	 *
	 * @see Task#signalStop()
	 */
	public boolean stopTask(Task task) {
		Logger.info("User '" + actingUserName() + "' requested stop of task '" + task.getName() + "'.",
			Scheduler.class);
		return task.signalStop();
	}

	private static String actingUserName() {
		Person user = TLContext.currentUser();
		return user == null ? null : user.getName();
	}

	private String format(Date start) {
		return HTMLFormatter.getInstance().formatDate(start);
	}

	/**
	 * The {@link TaskLog#getState() state} of the given {@link Task}.
	 *
	 * <p>
	 * A {@link Task} has no {@link Task#getLog() log} until it is {@link Task#attachTo(Scheduler)
	 * attached}, which the dispatch thread does when it starts. Such a {@link Task} cannot run and
	 * is {@link TaskState#INACTIVE}.
	 * </p>
	 */
	public static TaskState getState(Task task) {
		TaskLog log = task.getLog();
		return log == null ? TaskState.INACTIVE : log.getState();
	}

	private void notifyUpdate(Task task) {
		getTaskUpdateQueue().add(buildNotification(task));
	}

	private TaskListenerNotification buildNotification(Task task) {
		TaskState state = getState(task);
		return new TaskListenerNotification(task, state, state, null);
	}

}
