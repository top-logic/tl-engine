/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.search.view;

import java.util.Objects;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.Positive;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelRef;
import com.top_logic.layout.view.channel.ChannelSink;
import com.top_logic.layout.view.channel.ChannelSource;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.search.SearchIndexService;

/**
 * {@link ChannelSource} publishing where the search index stands while a view displays it: the
 * dictionary <code>searchStatus()</code> answers, or <code>null</code> while the index is not
 * running.
 *
 * <p>
 * The source looks at the index every {@link Config#getPeriod() period} and publishes only a
 * status that differs from the one published before: a new generation serving, the progress of a
 * build, a new error, a commit the index follows. It asks the service anew each time, so it follows
 * a restart of the service without a new subscription.
 * </p>
 *
 * <p>
 * With a {@link Config#getModule() module channel}, it publishes only while that channel holds the
 * module of the {@link SearchIndexService}, and <code>null</code> otherwise; it does not look at
 * the index at all meanwhile.
 * </p>
 *
 * <pre>
 * &lt;source-channel name="searchIndexStatus"&gt;
 *   &lt;source class="com.top_logic.search.view.SearchIndexStatusSource" module="module"/&gt;
 * &lt;/source-channel&gt;
 * </pre>
 *
 * @see SearchIndexService#statusSummary()
 */
public class SearchIndexStatusSource extends AbstractConfiguredInstance<SearchIndexStatusSource.Config>
		implements ChannelSource {

	/**
	 * Configuration of a {@link SearchIndexStatusSource}.
	 */
	public interface Config extends PolymorphicConfiguration<SearchIndexStatusSource> {

		/** Configuration name for {@link #getModule()}. */
		String MODULE = "module";

		/** Configuration name for {@link #getPeriod()}. */
		String PERIOD = "period";

		/**
		 * The name of the channel holding the service module the view displays, e.g. the page of
		 * one service in the administration; the status is published only while it holds the
		 * module of the {@link SearchIndexService}.
		 *
		 * <p>
		 * Without a name, the status is published as long as the view is displayed.
		 * </p>
		 */
		@Name(MODULE)
		@Nullable
		String getModule();

		/**
		 * The time in milliseconds between two looks at the index.
		 */
		@Name(PERIOD)
		@LongDefault(1000)
		@Constraint(Positive.class)
		long getPeriod();

	}

	/**
	 * Creates a {@link SearchIndexStatusSource} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public SearchIndexStatusSource(InstantiationContext context, Config config) {
		super(context, config);
	}

	@Override
	public Registration subscribe(ViewContext context, ChannelSink sink) {
		Feed feed = new Feed(sink, SearchIndexStatusSource::currentStatus, getConfig().getPeriod());
		String moduleChannel = getConfig().getModule();
		if (moduleChannel == null) {
			feed.show(true);
			return Registration.onDispose(() -> feed.show(false));
		}
		if (!context.hasChannel(moduleChannel)) {
			sink.publish(null);
			return Registration.NONE;
		}
		ViewChannel module = context.resolveChannel(new ChannelRef(moduleChannel));
		ViewChannel.ChannelListener listener =
			(sender, oldValue, newValue) -> feed.show(isSearchIndex(newValue));
		module.addListener(listener);
		feed.show(isSearchIndex(module.get()));
		return Registration.onDispose(() -> {
			module.removeListener(listener);
			feed.show(false);
		});
	}

	private static boolean isSearchIndex(Object module) {
		return module == SearchIndexService.Module.INSTANCE;
	}

	/**
	 * The status of the running index, <code>null</code> while it is not running.
	 */
	static Object currentStatus() {
		if (!SearchIndexService.Module.INSTANCE.isActive()) {
			return null;
		}
		try {
			return SearchIndexService.getInstance().statusSummary();
		} catch (IllegalStateException ex) {
			// The service is starting or stopping its index.
			return null;
		}
	}

	/**
	 * The looks at the index for one subscription.
	 */
	static final class Feed implements Runnable {

		/** The status before the first publication; equal to no status. */
		private static final Object NOTHING = new Object();

		private final ChannelSink _sink;

		private final Supplier<Object> _status;

		private final long _period;

		private Object _published = NOTHING;

		private String _lastFailure;

		private ScheduledFuture<?> _task;

		/**
		 * Creates a {@link Feed}.
		 *
		 * @param sink
		 *        Where to publish the status.
		 * @param status
		 *        Computes the current status.
		 * @param period
		 *        The time in milliseconds between two looks.
		 */
		Feed(ChannelSink sink, Supplier<Object> status, long period) {
			_sink = sink;
			_status = status;
			_period = period;
		}

		/**
		 * Starts looking at the index, or stops and publishes <code>null</code>.
		 */
		synchronized void show(boolean show) {
			if (show) {
				if (_task == null) {
					poll();
					_task = SchedulerService.getInstance().scheduleAtFixedRate(this, _period, _period,
						TimeUnit.MILLISECONDS);
				}
			} else {
				if (_task != null) {
					_task.cancel(false);
					_task = null;
				}
				publish(null);
			}
		}

		@Override
		public void run() {
			try {
				poll();
				_lastFailure = null;
			} catch (RuntimeException ex) {
				String failure = String.valueOf(ex.getMessage());
				if (!failure.equals(_lastFailure)) {
					_lastFailure = failure;
					Logger.error("Cannot read the status of the search index.", ex, SearchIndexStatusSource.class);
				}
			}
		}

		/**
		 * Publishes the current status when it differs from the one published before.
		 */
		synchronized void poll() {
			publish(_status.get());
		}

		private void publish(Object status) {
			if (_published != NOTHING && Objects.equals(status, _published)) {
				return;
			}
			_published = status;
			_sink.publish(status);
		}
	}

}
