/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.layout;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.top_logic.ai.core.limits.BoundedWorkerPool;
import com.top_logic.ai.core.limits.CapacityConfig;
import com.top_logic.ai.core.limits.RunLimitSettings;
import com.top_logic.ai.tool.api.AICategory;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceCategory;
import com.top_logic.basic.module.TypedRuntimeModule;

/**
 * Owner of the threads of the chat: the workers the agent runs of the chat execute on, the workers
 * that write the frames of the conversations to the browser windows, and the threads that end the
 * runs stopped before a worker was free.
 *
 * <p>
 * The pools start their threads with their first use. The shutdown of this service ends them: an
 * agent run in progress gets a short time to end and is interrupted afterwards, one that waits for a
 * worker does not start any more and is closed as interrupted. A send or a stream
 * that arrives while this service is not running is refused.
 * </p>
 *
 * <p>
 * The number of agent runs at the same time and the queue behind them are configured in the
 * <code>capacity</code> section of the {@link com.top_logic.ai.core.agent.AgentRuntimeService},
 * where the other ceilings of the installation are set.
 * </p>
 *
 * @see RunLimitSettings#chatWorkers()
 * @see RunLimitSettings#chatQueue()
 */
@Label("Chat threads")
@ServiceCategory.Of(AICategory.class)
public class ChatThreads extends ConfiguredManagedClass<ChatThreads.Config<?>> {

	/** Prefix of the names of the threads the agent runs execute on, followed by a running number. */
	public static final String RUN_THREAD_PREFIX = "ChatProcessor-AI-Worker-";

	/** Prefix of the names of the threads writing the frames, followed by a running number. */
	public static final String STREAM_THREAD_PREFIX = "ChatFrames-Worker-";

	/** Prefix of the names of the threads of {@link #endings()}, followed by a running number. */
	public static final String ENDING_THREAD_PREFIX = "ChatProcessor-Stopped-";

	/** How long the agent runs in progress may take to end when the service shuts down, in seconds. */
	private static final long STOP_WAIT_SECONDS = 10;

	/**
	 * Configuration of {@link ChatThreads}.
	 */
	public interface Config<I extends ChatThreads> extends ConfiguredManagedClass.Config<I> {
		// No properties.
	}

	private final BoundedWorkerPool _runs = new BoundedWorkerPool(ChatRunExecutor.class,
		"Chat agent runs", "a send", CapacityConfig.CHAT_WORKERS, n -> RUN_THREAD_PREFIX + n,
		RunLimitSettings::chatWorkers, RunLimitSettings::chatQueue);

	private final AtomicInteger _streamThreadCount = new AtomicInteger();

	/** The workers writing the frames, <code>null</code> before the first use. */
	private ScheduledExecutorService _streams;

	private final AtomicInteger _endingThreadCount = new AtomicInteger();

	/** See {@link #endings()}. */
	private final ExecutorService _endings = Executors.newCachedThreadPool(
		task -> daemon(task, ENDING_THREAD_PREFIX + _endingThreadCount.incrementAndGet()));

	private boolean _stopped;

	/**
	 * Creates a {@link ChatThreads} from configuration.
	 */
	public ChatThreads(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	/**
	 * The running {@link ChatThreads}.
	 *
	 * @return The service, <code>null</code> while it is not running.
	 */
	public static ChatThreads getInstance() {
		Module module = Module.INSTANCE;
		if (module.isActive()) {
			try {
				return module.getImplementationInstance();
			} catch (IllegalStateException ex) {
				// Stopped in the meantime.
			}
		}
		return null;
	}

	/**
	 * The workers the agent runs of the chat execute on.
	 */
	public BoundedWorkerPool runs() {
		return _runs;
	}

	/**
	 * The workers that write the frames of the conversations to the browser windows.
	 *
	 * @throws RejectedExecutionException
	 *         If this service has been shut down.
	 */
	public synchronized ScheduledExecutorService streams() {
		if (_stopped) {
			throw new RejectedExecutionException("The chat threads have been shut down.");
		}
		if (_streams == null) {
			_streams = Executors.newScheduledThreadPool(
				Math.max(4, Runtime.getRuntime().availableProcessors()),
				task -> daemon(task, STREAM_THREAD_PREFIX + _streamThreadCount.incrementAndGet()));
		}
		return _streams;
	}

	/**
	 * The threads for what ends beside the runs and the streams and may have to wait: they record the
	 * end of the runs stopped while they waited for one of the {@link #runs() workers}, so that such an
	 * end waits for no other run, and take a conversation off a window whose account may not read it
	 * any more, so that the {@link #streams() streams} of other windows do not wait for that window.
	 */
	public ExecutorService endings() {
		return _endings;
	}

	private static Thread daemon(Runnable task, String name) {
		Thread thread = new Thread(task, name);
		thread.setDaemon(true);
		return thread;
	}

	@Override
	protected void shutDown() {
		try {
			stopStreams();
		} finally {
			try {
				if (!_runs.close(STOP_WAIT_SECONDS, TimeUnit.SECONDS)) {
					Logger.warn("An agent run of the chat is still running after the shutdown.", ChatThreads.class);
				}
			} finally {
				stopEndings();
				super.shutDown();
			}
		}
	}

	private void stopEndings() {
		_endings.shutdown();
		try {
			if (!_endings.awaitTermination(STOP_WAIT_SECONDS, TimeUnit.SECONDS)) {
				Logger.warn("The end of a stopped run of the chat is not recorded after the shutdown.",
					ChatThreads.class);
			}
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
		}
	}

	private void stopStreams() {
		ScheduledExecutorService streams;
		synchronized (this) {
			_stopped = true;
			streams = _streams;
			_streams = null;
		}
		if (streams != null) {
			streams.shutdownNow();
		}
	}

	/**
	 * Module for {@link ChatThreads}.
	 */
	public static final class Module extends TypedRuntimeModule<ChatThreads> {

		/** Singleton. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton.
		}

		@Override
		public Class<ChatThreads> getImplementation() {
			return ChatThreads.class;
		}
	}

}
