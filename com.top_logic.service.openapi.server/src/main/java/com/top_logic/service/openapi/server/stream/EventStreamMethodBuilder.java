/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.service.openapi.server.stream;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.basic.config.format.MillisFormat;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.basic.config.order.DisplayOrder;
import com.top_logic.service.openapi.server.OpenApiServer;
import com.top_logic.service.openapi.server.impl.ServiceMethod;
import com.top_logic.service.openapi.server.impl.ServiceMethodBuilder;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link ServiceMethodBuilder} for an operation that keeps the connection open and sends an event,
 * whenever objects are changed or a date is reached.
 */
@Label("Event stream")
public class EventStreamMethodBuilder extends AbstractConfiguredInstance<EventStreamMethodBuilder.Config>
		implements ServiceMethodBuilder {

	/**
	 * Configuration options for {@link EventStreamMethodBuilder}.
	 */
	@TagName("event-stream")
	@DisplayOrder({
		Config.SOURCES,
		Config.REPLAY_DURATION,
		Config.RESET_DESCRIPTION,
		Config.WITHOUT_SECURITY,
	})
	public interface Config extends PolymorphicConfiguration<EventStreamMethodBuilder>, ConfigPart {

		/** @see #getSources() */
		String SOURCES = "sources";

		/** @see #getReplayDuration() */
		String REPLAY_DURATION = "replay-duration";

		/** @see #getResetDescription() */
		String RESET_DESCRIPTION = "reset-description";

		/** @see #isWithoutSecurity() */
		String WITHOUT_SECURITY = "without-security";

		/**
		 * The events of the stream.
		 */
		@Name(SOURCES)
		@Mandatory
		@DefaultContainer
		@Key(EventSource.Config.NAME)
		List<EventSource.Config<?>> getSources();

		/**
		 * How long a client may be disconnected and still receives all events it has missed when it
		 * connects again.
		 *
		 * <p>
		 * After a longer time, it receives the event <code>reset</code> instead and must load its data
		 * again. The duration must be at least one minute.
		 * </p>
		 */
		@Name(REPLAY_DURATION)
		@Format(MillisFormat.class)
		@FormattedDefault("24h")
		long getReplayDuration();

		/** Setter for {@link #getReplayDuration()}. */
		void setReplayDuration(long value);

		/**
		 * The text that explains the event <code>reset</code> in the description of the interface.
		 *
		 * <p>
		 * To be changed, if the description of the interface is written in another language.
		 * </p>
		 */
		@Name(RESET_DESCRIPTION)
		@Label("Description of the reset event")
		@StringDefault("Missed events can no longer be delivered. The client must load its data again.")
		String getResetDescription();

		/** Setter for {@link #getResetDescription()}. */
		void setResetDescription(String value);

		/**
		 * Whether the expressions are executed without checking the access rights of the account.
		 *
		 * <p>
		 * By default, a client only receives events about objects the account may read, and an event
		 * about a change only if the account may read one of the changed attributes. The rights are
		 * checked for each event. If this option is set, the expressions are responsible for these
		 * checks.
		 * </p>
		 *
		 * <p>
		 * A request without authenticated user is always executed in the system context.
		 * </p>
		 */
		@Name(WITHOUT_SECURITY)
		boolean isWithoutSecurity();

		/** Setter for {@link #isWithoutSecurity()}. */
		void setWithoutSecurity(boolean value);

	}

	private static final long MIN_REPLAY_DURATION = 60_000;

	private final List<EventSource<?>> _sources;

	/**
	 * Creates an {@link EventStreamMethodBuilder} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public EventStreamMethodBuilder(InstantiationContext context, Config config) {
		super(context, config);
		@SuppressWarnings({ "unchecked", "rawtypes" })
		List<EventSource<?>> sources =
			(List) TypedConfigUtil.createInstanceList((List) config.getSources());
		_sources = sources;
	}

	@Override
	public ServiceMethod build(String path, List<String> parameters) {
		return build(path, parameters, () -> OpenApiServer.getInstance().getEventStreams());
	}

	/**
	 * Creates the operation with the given access to the active streams.
	 */
	EventStreamMethod build(String path, List<String> parameters, Supplier<EventStreams> streams) {
		if (getConfig().getReplayDuration() < MIN_REPLAY_DURATION) {
			throw new TopLogicException(I18NConstants.ERROR_REPLAY_DURATION_TOO_SHORT__PATH.fill(path));
		}
		boolean withoutSecurity = getConfig().isWithoutSecurity();
		Set<String> names = new HashSet<>(Set.of(EventStreamMethod.RESET_EVENT));
		for (EventSource<?> source : _sources) {
			if (!source.getName().matches(EventSource.Config.NAME_PATTERN) || !names.add(source.getName())) {
				throw new TopLogicException(
					I18NConstants.ERROR_INVALID_EVENT_NAME__PATH_NAME.fill(path, source.getName()));
			}
			try {
				source.compile(parameters, withoutSecurity);
			} catch (RuntimeException ex) {
				throw new TopLogicException(
					I18NConstants.ERROR_INVALID_EVENT_SOURCE__PATH_NAME.fill(path, source.getName()), ex);
			}
		}
		return new EventStreamMethod(path, _sources, withoutSecurity, getConfig().getReplayDuration(), streams);
	}

}
