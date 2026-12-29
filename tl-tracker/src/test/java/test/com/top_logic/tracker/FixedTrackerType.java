/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProviderType;

/**
 * {@link InMemoryTrackerType} whose every place is the one tracker the test
 * {@link #use(InMemoryTracker) provides}, for tests that do not create the connection themselves.
 */
public class FixedTrackerType extends InMemoryTrackerType {

	/**
	 * Configuration of {@link FixedTrackerType}.
	 */
	public interface Config extends InMemoryTrackerType.Config<FixedTrackerType> {

		/** @see #getUsesCredentials() */
		String USES_CREDENTIALS = "uses-credentials";

		/**
		 * See {@link TrackerProviderType#usesCredentials()}.
		 */
		@Name(USES_CREDENTIALS)
		@BooleanDefault(true)
		boolean getUsesCredentials();

	}

	private static volatile InMemoryTracker _tracker;

	private static volatile TrackerConnectionSettings _settings;

	/**
	 * Creates a {@link FixedTrackerType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public FixedTrackerType(InstantiationContext context, Config config) {
		super(context, config);
	}

	/**
	 * Sets the tracker of all types of this class.
	 */
	public static void use(InMemoryTracker tracker) {
		_tracker = tracker;
	}

	/**
	 * The settings of the connection opened last.
	 */
	public static TrackerConnectionSettings lastSettings() {
		return _settings;
	}

	@Override
	public boolean usesCredentials() {
		return ((Config) getConfig()).getUsesCredentials();
	}

	@Override
	public InMemoryTrackerProvider createProvider(TrackerConnectionSettings settings) {
		_settings = settings;
		return new InMemoryTrackerProvider(settings) {
			@Override
			public InMemoryTracker tracker(String place) {
				return _tracker;
			}
		};
	}

}
