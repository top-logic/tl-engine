/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker;

import java.time.Duration;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.LongDefault;
import com.top_logic.basic.config.format.MillisFormat;

/**
 * Base class of a {@link TrackerProviderType} whose trackers are asked over the network.
 */
public abstract class AbstractTrackerProviderType<C extends AbstractTrackerProviderType.Config<?>>
		extends AbstractConfiguredInstance<C> implements TrackerProviderType {

	/**
	 * Configuration options for {@link AbstractTrackerProviderType}.
	 */
	public interface Config<I extends AbstractTrackerProviderType<?>> extends TrackerProviderType.Config<I> {

		/**
		 * @see #getTimeout()
		 */
		String TIMEOUT = "timeout";

		/**
		 * How long connecting to the server and reading an answer may take.
		 */
		@Name(TIMEOUT)
		@Format(MillisFormat.class)
		@LongDefault(30 * 1000)
		long getTimeout();

	}

	/**
	 * Creates an {@link AbstractTrackerProviderType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	protected AbstractTrackerProviderType(InstantiationContext context, C config) {
		super(context, config);
	}

	@Override
	public final String getName() {
		return getConfig().getName();
	}

	/**
	 * How long connecting to the server and reading an answer may take.
	 */
	protected final Duration timeout() {
		return Duration.ofMillis(getConfig().getTimeout());
	}

}
