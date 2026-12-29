/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.limits;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.Callable;
import java.util.concurrent.Future;
import java.util.concurrent.FutureTask;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;

import com.top_logic.basic.Logger;
import com.top_logic.ai.core.agent.AgentRuntimeService;

/**
 * A thread pool whose size and queue an administrator configures in the {@code <capacity>} of
 * {@link AgentRuntimeService}.
 *
 * <p>
 * The pool reads its ceiling and its queue length from two suppliers - typically accessors of
 * {@link RunLimitSettings} - every time it is used, and builds a new pool when they answer
 * differently from the pool in place. Tasks already accepted by the previous pool still run there;
 * the previous pool is shut down once they are done.
 * </p>
 *
 * <ul>
 * <li>A ceiling of {@code 0} builds a cached pool: an idle worker is handed the next task, without
 * one a new worker is started, and one that has been idle for a minute is let go. Nothing waits and
 * nothing is refused.</li>
 * <li>A positive ceiling builds a pool of that many workers. A task that finds every worker busy
 * waits in the queue: of no fixed length for {@link #UNBOUNDED_QUEUE}, of the given length for a
 * positive number, and none at all for {@link RunLimitSettings#NO_QUEUE}. A task arriving at a full
 * queue is refused with a {@link RejectedExecutionException}. Idle workers are let go after a
 * minute as well.</li>
 * </ul>
 *
 * <p>
 * The workers are daemon threads. A worker knows the pool it belongs to ({@link #isOwnWorker()}), so
 * that a task can tell whether waiting for another task of the same pool could wait forever - see
 * {@link #submitNested(Callable)}.
 * </p>
 *
 * <p>
 * A caller that wants to tell somebody that their task waits submits it with
 * {@link #submit(Runnable, IntConsumer, Runnable)} and learns the task's place in the queue as it
 * changes. {@link #withdraw(Future)} takes a waiting task off the queue.
 * </p>
 *
 * <p>
 * The owner of the pool {@link #close(long, TimeUnit) closes} it when it stops: the workers end and
 * a task arriving afterwards is refused with a {@link RejectedExecutionException}.
 * </p>
 */
public final class BoundedWorkerPool {

	/** Queue length for a queue of no fixed length: a task beyond the ceiling always waits. */
	public static final int UNBOUNDED_QUEUE = 0;

	/** Ceiling for a pool without one: a worker for every task. */
	public static final int NO_CEILING = 0;

	private static final long IDLE_SECONDS = 60L;

	/** The observer of a task that is not announced as waiting, because a worker is free. */
	private static final IntConsumer NOBODY = position -> {
		// Not of interest.
	};

	/** The pool whose worker the current thread is, or {@code null}. */
	private static final ThreadLocal<BoundedWorkerPool> WORKER_OF = new ThreadLocal<>();

	private final Class<?> _logCategory;

	private final String _subject;

	private final String _task;

	private final String _setting;

	private final IntFunction<String> _threadName;

	private final IntSupplier _ceiling;

	private final IntSupplier _queueLength;

	private final AtomicInteger _threadCount = new AtomicInteger();

	/** The pool in place, built on first use so that the configuration is read once the services are up. */
	private volatile Built _built;

	/**
	 * The pools of a former configuration that still run tasks they accepted. Guarded by this
	 * object.
	 */
	private final List<ThreadPoolExecutor> _retired = new ArrayList<>();

	/** Whether the pool was {@link #close(long, TimeUnit) closed}. Guarded by this object. */
	private boolean _closed;

	/**
	 * The tasks submitted with {@link #submit(Runnable, IntConsumer, Runnable)} that have not started,
	 * in the order they were submitted. Guarded by itself.
	 */
	private final Map<Future<?>, Watch> _watched = new LinkedHashMap<>();

	/**
	 * Creates a {@link BoundedWorkerPool}.
	 *
	 * @param logCategory
	 *        The class the log lines about the pool's size are written for.
	 * @param subject
	 *        What runs on the pool, in plural, for the log, e.g. "Chat agent runs".
	 * @param task
	 *        One task, with its article, for the log, e.g. "a send".
	 * @param setting
	 *        The name of the {@code <capacity>} setting that bounds the pool, for the log.
	 * @param threadName
	 *        The name of the n-th thread the pool starts (counted from {@code 1}).
	 * @param ceiling
	 *        How many tasks run at once; {@link #NO_CEILING} for no ceiling.
	 * @param queueLength
	 *        How many tasks may wait beyond the ceiling: {@link #UNBOUNDED_QUEUE}, a positive length,
	 *        or {@link RunLimitSettings#NO_QUEUE}.
	 */
	public BoundedWorkerPool(Class<?> logCategory, String subject, String task, String setting,
			IntFunction<String> threadName, IntSupplier ceiling, IntSupplier queueLength) {
		_logCategory = logCategory;
		_subject = subject;
		_task = task;
		_setting = setting;
		_threadName = threadName;
		_ceiling = ceiling;
		_queueLength = queueLength;
	}

	/**
	 * Runs the given task on a worker, or queues it for the next free one.
	 *
	 * @return The task's future, backed by a {@link FutureTask}: a task cancelled before it starts
	 *         never runs. It keeps its place in the queue until a worker finds it cancelled;
	 *         {@link #withdraw(Future)} takes it off at once.
	 * @throws RejectedExecutionException
	 *         If every worker is busy and the queue has no room either.
	 */
	public <T> Future<T> submit(Callable<T> task) {
		return pool().submit(task);
	}

	/**
	 * Runs the given task on a worker, or queues it for the next free one.
	 *
	 * @see #submit(Callable)
	 */
	public Future<?> submit(Runnable task) {
		return pool().submit(task);
	}

	/**
	 * Runs the given task on a worker, or queues it and reports its place in the queue while it
	 * waits.
	 *
	 * <p>
	 * The observer is told nothing for a task that a worker takes at once - one that finds a free
	 * worker, or a pool without ceiling. A task that finds every worker busy is announced with its
	 * place (counted from {@code 1}); each time a task ahead of it leaves the queue the observer is
	 * told the new place, and {@code 0} once the task itself has left the queue to run. After that,
	 * or after {@link #withdraw(Future)}, it is not told anything any more.
	 * </p>
	 *
	 * <p>
	 * The observer is called under a lock of this pool, on the submitting thread or on the worker
	 * that takes the next task. It must answer quickly and must not wait for a task of this pool.
	 * </p>
	 *
	 * @param position
	 *        Is told the task's place in the queue as it changes; {@code 0} when it no longer waits.
	 * @param dropped
	 *        Is run when the pool is {@link #close(long, TimeUnit) closed} while the task waits, on
	 *        the closing thread: the task never runs then.
	 * @return The task's future, see {@link #submit(Callable)}.
	 * @throws RejectedExecutionException
	 *         If every worker is busy and the queue has no room either.
	 */
	public Future<?> submit(Runnable task, IntConsumer position, Runnable dropped) {
		synchronized (_watched) {
			ThreadPoolExecutor pool = pool();
			boolean noIdleWorker = pool.getActiveCount() >= pool.getMaximumPoolSize();
			Future<?> future = pool.submit(task);
			_watched.put(future, new Watch(pool, noIdleWorker ? position : NOBODY, dropped));
			if (noIdleWorker) {
				refreshWatched();
			}
			return future;
		}
	}

	/**
	 * Takes the given task off the queue if it still waits: no worker gets it, its future is
	 * cancelled, and the tasks behind it move up.
	 *
	 * <p>
	 * An observer of the task that has been told a place is told {@code 0}, so that it takes its
	 * notice down.
	 * </p>
	 *
	 * @param task
	 *        A future returned by this pool.
	 * @return Whether the task waited and was taken off; {@code false} for one a worker has taken
	 *         already, which goes on.
	 */
	public boolean withdraw(Future<?> task) {
		synchronized (_watched) {
			for (ThreadPoolExecutor pool : pools()) {
				if (pool.remove((Runnable) task)) {
					task.cancel(false);
					forget(task);
					refreshWatched();
					return true;
				}
			}
			return false;
		}
	}

	/** Ends the observation of a task that was taken off the queue. */
	private void forget(Future<?> task) {
		Watch watch = _watched.remove(task);
		if (watch != null && watch._last > 0) {
			watch.tell(0);
		}
	}

	/** The pool in place and those of a former configuration. */
	private synchronized List<ThreadPoolExecutor> pools() {
		List<ThreadPoolExecutor> result = new ArrayList<>(_retired);
		if (_built != null) {
			result.add(_built._pool);
		}
		return result;
	}

	/**
	 * Like {@link #submit(Callable)}, except that a task submitted from one of this pool's own
	 * workers while the pool has a ceiling runs at once on the submitting thread.
	 *
	 * <p>
	 * For a caller that submits from inside a task of this pool and then waits for the result. With
	 * a ceiling, every worker could be such a caller, waiting for tasks that no free worker is left to
	 * start. Running the task on the waiting worker itself keeps the ceiling and never waits on the
	 * pool. Without a ceiling there is always a worker, and the task is submitted as usual.
	 * </p>
	 *
	 * @return The task's future; for a task that ran on the submitting thread, an already completed
	 *         one.
	 */
	public <T> Future<T> submitNested(Callable<T> task) {
		if (isOwnWorker() && pool().getMaximumPoolSize() != Integer.MAX_VALUE) {
			FutureTask<T> inline = new FutureTask<>(task);
			inline.run();
			return inline;
		}
		return submit(task);
	}

	/** Whether the current thread is a worker of this pool. */
	public boolean isOwnWorker() {
		return WORKER_OF.get() == this;
	}

	/**
	 * Whether a task would find room right now - a free worker, or a place to wait.
	 *
	 * <p>
	 * Always {@code true} unless a ceiling and a bounded queue are configured. Advisory: between this
	 * answer and a submit another caller may take the last place.
	 * </p>
	 */
	public boolean hasRoom() {
		ThreadPoolExecutor pool = pool();
		if (pool.getActiveCount() < pool.getMaximumPoolSize()) {
			return true;
		}
		return pool.getQueue().remainingCapacity() > 0;
	}

	/** How many tasks the pool runs at the same time; {@link #NO_CEILING} when it runs as many as arrive. */
	public int workers() {
		int max = pool().getMaximumPoolSize();
		return max == Integer.MAX_VALUE ? NO_CEILING : max;
	}

	/**
	 * The place of the given task in the queue of the pool in place, counted from {@code 1}.
	 *
	 * @param task
	 *        A future returned by this pool.
	 * @return {@code 0} if the task does not wait: it runs, has ended, was cancelled, or is unknown
	 *         to the pool in place.
	 */
	public int positionOf(Future<?> task) {
		Built built = _built;
		return built == null ? 0 : positionIn(built._pool, task);
	}

	/**
	 * The place of the given task in the queue of the given pool, counted from {@code 1}; a task
	 * already cancelled in the queue takes no place.
	 */
	private static int positionIn(ThreadPoolExecutor pool, Future<?> task) {
		int position = 0;
		for (Iterator<Runnable> it = pool.getQueue().iterator(); it.hasNext();) {
			Runnable queued = it.next();
			if (queued == task) {
				return position + 1;
			}
			if (!(queued instanceof Future<?> future && future.isDone())) {
				position++;
			}
		}
		return 0;
	}

	/**
	 * Tells every observer of a waiting task its place, where it changed, and forgets the tasks
	 * that left the queue.
	 */
	private void refreshWatched() {
		synchronized (_watched) {
			if (_watched.isEmpty()) {
				return;
			}
			for (Iterator<Map.Entry<Future<?>, Watch>> it = _watched.entrySet().iterator(); it.hasNext();) {
				Map.Entry<Future<?>, Watch> entry = it.next();
				Watch watch = entry.getValue();
				int position = positionIn(watch._pool, entry.getKey());
				if (position != watch._last) {
					watch.tell(position);
				}
				if (position == 0) {
					it.remove();
				}
			}
		}
	}

	/**
	 * Throws the pool away, interrupting what runs on it, so that the next use builds one from the
	 * configuration as it is now.
	 *
	 * <p>
	 * <b>A test seam.</b> Nothing in production calls it.
	 * </p>
	 */
	public void reset() {
		Built previous;
		synchronized (this) {
			previous = _built;
			_built = null;
		}
		if (previous != null) {
			previous._pool.shutdownNow();
		}
	}

	/**
	 * Whether this pool was {@link #close(long, TimeUnit) closed}.
	 */
	public synchronized boolean isClosed() {
		return _closed;
	}

	/**
	 * Ends this pool for good: no task is accepted any more, the tasks in progress and those
	 * waiting get the given time to end, and what still runs afterwards is interrupted and gets
	 * the given time once more.
	 *
	 * <p>
	 * A waiting task that did not start is cancelled, so that nobody waits for its result forever. One
	 * submitted with {@link #submit(Runnable, IntConsumer, Runnable)} is not started any more: it is
	 * dropped at once.
	 * </p>
	 *
	 * @param patience
	 *        How long the accepted tasks may take to end before they are interrupted, and how long
	 *        the interrupted ones may take.
	 * @param unit
	 *        The unit of the given time.
	 * @return Whether all workers have ended when this method returns. Otherwise, a task that was
	 *         interrupted is still running.
	 */
	public boolean close(long patience, TimeUnit unit) {
		List<ThreadPoolExecutor> pools;
		synchronized (this) {
			_closed = true;
			pools = pools();
			_retired.clear();
			_built = null;
		}
		for (ThreadPoolExecutor pool : pools) {
			pool.shutdown();
		}
		dropWaiting();
		boolean ended = awaitAll(pools, patience, unit);
		if (!ended) {
			for (ThreadPoolExecutor pool : pools) {
				for (Runnable waiting : pool.shutdownNow()) {
					if (waiting instanceof Future<?> future) {
						future.cancel(false);
					}
				}
			}
			ended = awaitAll(pools, patience, unit);
		}
		return ended;
	}

	/** Takes the watched tasks that wait off their queues, and tells their owners. */
	private void dropWaiting() {
		List<Runnable> dropped = new ArrayList<>();
		synchronized (_watched) {
			for (Map.Entry<Future<?>, Watch> entry : new ArrayList<>(_watched.entrySet())) {
				Future<?> task = entry.getKey();
				if (entry.getValue()._pool.remove((Runnable) task)) {
					task.cancel(false);
					forget(task);
					dropped.add(entry.getValue()._dropped);
				}
			}
		}
		for (Runnable owner : dropped) {
			try {
				owner.run();
			} catch (RuntimeException ex) {
				Logger.error("The end of a task that never ran failed.", ex, _logCategory);
			}
		}
	}

	/**
	 * Waits until the given pools have ended.
	 *
	 * @return Whether all of them have ended in the given time. An interrupt of the waiting thread
	 *         ends the waiting and is kept for the caller.
	 */
	private static boolean awaitAll(List<ThreadPoolExecutor> pools, long patience, TimeUnit unit) {
		long deadline = System.nanoTime() + unit.toNanos(patience);
		try {
			for (ThreadPoolExecutor pool : pools) {
				if (!pool.awaitTermination(deadline - System.nanoTime(), TimeUnit.NANOSECONDS)) {
					return false;
				}
			}
			return true;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			return false;
		}
	}

	private ThreadPoolExecutor pool() {
		int ceiling = Math.max(NO_CEILING, _ceiling.getAsInt());
		int queueLength = normalizedQueue(_queueLength.getAsInt());
		Built existing = _built;
		if (existing != null && existing.matches(ceiling, queueLength)) {
			return existing._pool;
		}
		synchronized (this) {
			if (_closed) {
				throw new RejectedExecutionException(_subject + " are no longer accepted: the pool is closed.");
			}
			Built current = _built;
			if (current == null || !current.matches(ceiling, queueLength)) {
				_built = new Built(ceiling, queueLength, newPool(ceiling, queueLength));
				if (current != null) {
					// Lets the tasks it accepted end; then its threads go.
					current._pool.shutdown();
					_retired.removeIf(ThreadPoolExecutor::isTerminated);
					_retired.add(current._pool);
				}
			}
			return _built._pool;
		}
	}

	private static int normalizedQueue(int configured) {
		return configured < 0 ? RunLimitSettings.NO_QUEUE : configured;
	}

	private ThreadPoolExecutor newPool(int ceiling, int queueLength) {
		return ceiling > NO_CEILING ? boundedPool(ceiling, queueLength) : unboundedPool();
	}

	private ThreadPoolExecutor unboundedPool() {
		Logger.info(_subject + " are not limited in number."
			+ " Set " + _setting + " in <capacity> of AgentRuntimeService to bound them.", _logCategory);
		return new Executor(0, Integer.MAX_VALUE, new SynchronousQueue<>());
	}

	private ThreadPoolExecutor boundedPool(int ceiling, int queueLength) {
		BlockingQueue<Runnable> queue;
		String waiting;
		if (queueLength == RunLimitSettings.NO_QUEUE) {
			// A SynchronousQueue hands a task straight to a waiting worker and refuses when there is
			// none, which with core == max is exactly "this many at once, and no waiting room".
			queue = new SynchronousQueue<>();
			waiting = "with no queue: " + _task + " that finds them busy is refused";
		} else if (queueLength == UNBOUNDED_QUEUE) {
			queue = new LinkedBlockingQueue<>();
			waiting = "with a queue of no fixed length: " + _task + " that finds them busy waits";
		} else {
			queue = new LinkedBlockingQueue<>(queueLength);
			waiting = "with room for " + queueLength + " waiting";
		}
		ThreadPoolExecutor pool = new Executor(ceiling, ceiling, queue);
		// The threads are idle far more often than they are busy; letting them go keeps an
		// installation that is quiet at night from holding the pool's worth of stacks.
		pool.allowCoreThreadTimeOut(true);
		Logger.info(_subject + " are bounded to " + ceiling + " at a time, " + waiting + ".", _logCategory);
		return pool;
	}

	/** The pool's executor, which reports the places of the waiting tasks as one of them starts. */
	private final class Executor extends ThreadPoolExecutor {

		Executor(int core, int max, BlockingQueue<Runnable> queue) {
			super(core, max, IDLE_SECONDS, TimeUnit.SECONDS, queue, new WorkerThreads());
		}

		@Override
		protected void beforeExecute(Thread t, Runnable r) {
			super.beforeExecute(t, r);
			// The task has left the queue: every task behind it moved up.
			refreshWatched();
		}
	}

	/** A waiting task's observer with what it was last told, and what ends the task when it never runs. */
	private static final class Watch {

		final ThreadPoolExecutor _pool;

		final IntConsumer _observer;

		final Runnable _dropped;

		int _last;

		Watch(ThreadPoolExecutor pool, IntConsumer observer, Runnable dropped) {
			_pool = pool;
			_observer = observer;
			_dropped = dropped;
		}

		void tell(int position) {
			_last = position;
			try {
				_observer.accept(position);
			} catch (RuntimeException ex) {
				Logger.error("The observer of a waiting task failed.", ex, BoundedWorkerPool.class);
			}
		}
	}

	/** A built pool and the configuration it was built from. */
	private static final class Built {

		final int _ceiling;

		final int _queueLength;

		final ThreadPoolExecutor _pool;

		Built(int ceiling, int queueLength, ThreadPoolExecutor pool) {
			_ceiling = ceiling;
			_queueLength = queueLength;
			_pool = pool;
		}

		boolean matches(int ceiling, int queueLength) {
			// Without a ceiling the queue length is of no consequence.
			return _ceiling == ceiling && (ceiling == NO_CEILING || _queueLength == queueLength);
		}
	}

	/** Daemon threads that know the pool they work for, named so a thread dump says which is which. */
	private final class WorkerThreads implements ThreadFactory {

		@Override
		public Thread newThread(Runnable r) {
			Thread thread = new Thread(() -> {
				WORKER_OF.set(BoundedWorkerPool.this);
				r.run();
			});
			thread.setName(_threadName.apply(_threadCount.incrementAndGet()));
			thread.setDaemon(true);
			return thread;
		}
	}
}
