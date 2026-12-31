/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.issues;

import java.util.List;

import com.top_logic.basic.AliasManager;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;
import com.top_logic.util.error.TopLogicException;

/**
 * The kind of issue tracker that keeps its issues in the model of this application, so that the demo
 * shows reporting a problem without a server and without credentials.
 *
 * @see DemoTracker
 */
public class DemoTrackerType extends AbstractConfiguredInstance<DemoTrackerType.Config<?>>
		implements TrackerProviderType {

	/**
	 * Configuration of {@link DemoTrackerType}.
	 */
	public interface Config<I extends DemoTrackerType> extends TrackerProviderType.Config<I> {
		// No additional properties.
	}

	/** The one place of the tracker. */
	public static final String PLACE = "event-planner";

	/** The page showing the issues, below the address of the application. */
	private static final String PAGE = "/view/issues";

	/** Stands for the host in the settings of a connection where the application is told none. */
	private static final String LOCAL_HOST = "http://localhost";

	/**
	 * Creates a {@link DemoTrackerType} from configuration.
	 */
	@CalledByReflection
	public DemoTrackerType(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public String getName() {
		return getConfig().getName();
	}

	@Override
	public ResKey getLabel() {
		return I18NConstants.DEMO_TRACKER;
	}

	@Override
	public String defaultUrl() {
		String host = host();
		return (host.isEmpty() ? LOCAL_HOST : host) + contextPath() + PAGE;
	}

	@Override
	public boolean usesCredentials() {
		return false;
	}

	@Override
	public TrackerProvider createProvider(TrackerConnectionSettings settings) {
		// Without a configured host the address starts at the server, so that a link works in the
		// browser that shows it.
		String url = host() + contextPath() + PAGE;
		return new TrackerProvider() {

			@Override
			public String url() {
				return url;
			}

			@Override
			public List<String> places() {
				return List.of(PLACE);
			}

			@Override
			public IssueTracker tracker(String place) {
				if (!PLACE.equals(place)) {
					throw new TopLogicException(checkPlace(place));
				}
				return new DemoTracker(url, place);
			}
		};
	}

	private static String host() {
		return StringServices.nonNull(AliasManager.getInstance().getAlias(AliasManager.HOST));
	}

	private static String contextPath() {
		return StringServices.nonNull(AliasManager.getInstance().getAlias(AliasManager.APP_CONTEXT));
	}

}
