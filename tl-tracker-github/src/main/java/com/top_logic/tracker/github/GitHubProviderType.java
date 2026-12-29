/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.github;

import java.net.URI;
import java.util.Locale;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AbstractTrackerProviderType;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;

/**
 * {@link TrackerProviderType} of <i>GitHub</i>: the URL of a connection is {@link #GITHUB_URL} or the
 * one of a <i>GitHub Enterprise Server</i>. A place is a repository, named {@code owner/repository}.
 *
 * <p>
 * A connection has a personal access token: a classic one with the scope {@code repo}, or a
 * fine-grained one with the repository permission <i>Issues</i> (read and write).
 * </p>
 *
 * @see GitHubProvider
 */
@Label("GitHub provider type")
public class GitHubProviderType extends AbstractTrackerProviderType<GitHubProviderType.Config<?>> {

	/**
	 * Configuration options for {@link GitHubProviderType}.
	 */
	public interface Config<I extends GitHubProviderType> extends AbstractTrackerProviderType.Config<I> {
		// No additional properties.
	}

	/**
	 * The {@link #getName() name} the type is registered under in the configuration of
	 * {@code tl-tracker-github}.
	 */
	public static final String NAME = "github";

	/**
	 * The URL of github.com.
	 */
	public static final String GITHUB_URL = "https://github.com/";

	/** The host names of github.com, of its pages and of its API. */
	private static final Set<String> GITHUB_HOSTS = Set.of("github.com", "www.github.com", "api.github.com");

	/**
	 * Creates a {@link GitHubProviderType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public GitHubProviderType(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ResKey getLabel() {
		return I18NConstants.GITHUB;
	}

	/**
	 * {@link #GITHUB_URL}
	 */
	@Override
	public String defaultUrl() {
		return GITHUB_URL;
	}

	@Override
	public TrackerProvider createProvider(TrackerConnectionSettings settings) {
		String host = URI.create(settings.url()).getHost();
		return new GitHubProvider(GITHUB_HOSTS.contains(host.toLowerCase(Locale.ROOT))
			? new TrackerConnectionSettings(GITHUB_URL, settings.credentials(), settings.tls()) : settings, timeout());
	}

}
