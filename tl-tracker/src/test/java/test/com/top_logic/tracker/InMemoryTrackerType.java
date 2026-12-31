/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProviderType;

/**
 * {@link TrackerProviderType} for tests, creating {@link InMemoryTrackerProvider}s.
 */
public class InMemoryTrackerType extends AbstractConfiguredInstance<InMemoryTrackerType.Config<?>>
		implements TrackerProviderType {

	/**
	 * Configuration of {@link InMemoryTrackerType}.
	 */
	public interface Config<I extends InMemoryTrackerType> extends TrackerProviderType.Config<I> {

		/** @see #getUsesUser() */
		String USES_USER = "uses-user";

		/** @see #getDefaultUrl() */
		String DEFAULT_URL = "default-url";

		/**
		 * See {@link TrackerProviderType#usesUser()}.
		 */
		@Name(USES_USER)
		boolean getUsesUser();

		/**
		 * See {@link TrackerProviderType#defaultUrl()}.
		 */
		@Name(DEFAULT_URL)
		@Nullable
		String getDefaultUrl();

	}

	/**
	 * Name of the type in the test configuration that authenticates with a token and has no default
	 * URL.
	 */
	public static final String NAME = "in-memory";

	/**
	 * Name of the type in the test configuration that authenticates with user name and password and
	 * has the default URL {@link #PUBLIC_URL}.
	 */
	public static final String NAME_WITH_USER = "in-memory-user";

	/**
	 * The {@link #defaultUrl()} of the type {@link #NAME_WITH_USER}.
	 */
	public static final String PUBLIC_URL = "https://public.tracker.test/";

	/**
	 * Creates an {@link InMemoryTrackerType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public InMemoryTrackerType(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public String getName() {
		return getConfig().getName();
	}

	@Override
	public String defaultUrl() {
		return getConfig().getDefaultUrl();
	}

	@Override
	public boolean usesUser() {
		return getConfig().getUsesUser();
	}

	@Override
	public InMemoryTrackerProvider createProvider(TrackerConnectionSettings settings) {
		return new InMemoryTrackerProvider(settings);
	}

}
