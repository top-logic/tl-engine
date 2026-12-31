/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.feedback;

import java.util.List;

import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.ClientTLS;
import com.top_logic.basic.credential.ClientTLSConfig;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.credential.SecretSourceFormat;
import com.top_logic.basic.credential.SecretStoreService;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.module.ConfiguredManagedClass;
import com.top_logic.basic.module.ServiceDependencies;
import com.top_logic.basic.module.TypedRuntimeModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;
import com.top_logic.tracker.TrackerService;
import com.top_logic.util.Resources;
import com.top_logic.util.error.TopLogicException;

/**
 * The issue tracker the application collects the reports of its users in.
 *
 * <p>
 * Everything is filed with the one account of the connection. Without a configured kind of tracker,
 * and with incomplete settings, the application starts, but nothing can be reported.
 * </p>
 *
 * @see #problem()
 */
@ServiceDependencies({ TrackerService.Module.class, SecretStoreService.Module.class })
public class FeedbackService extends ConfiguredManagedClass<FeedbackService.Config<?>> {

	/**
	 * Configuration of {@link FeedbackService}.
	 */
	public interface Config<I extends FeedbackService> extends ConfiguredManagedClass.Config<I>, ClientTLSConfig {

		/** @see #getTracker() */
		String TRACKER = "tracker";

		/** @see #getUrl() */
		String URL = "url";

		/** @see #getPlace() */
		String PLACE = "place";

		/** @see #getUser() */
		String USER = "user";

		/** @see #getToken() */
		String TOKEN = "token";

		/**
		 * The kind of the issue tracker, one of the names registered in the {@link TrackerService}.
		 *
		 * <p>
		 * Empty if the application collects no reports.
		 * </p>
		 */
		@Name(TRACKER)
		String getTracker();

		/**
		 * The address of the issue tracker, without user name and password.
		 *
		 * <p>
		 * Can be empty for a kind of tracker with one public service.
		 * </p>
		 */
		@Name(URL)
		String getUrl();

		/**
		 * Where in the issue tracker the issues are filed, for example a repository, a project or a
		 * component.
		 */
		@Name(PLACE)
		String getPlace();

		/**
		 * The user name of the account that files the issues.
		 *
		 * <p>
		 * Empty if the tracker needs none, or if the token holds user name and password together in the
		 * form <code>user:password</code>.
		 * </p>
		 */
		@Name(USER)
		String getUser();

		/**
		 * The access token or password of the account that files the issues.
		 *
		 * <p>
		 * Not read for a kind of tracker that needs no credentials.
		 * </p>
		 *
		 * <p>
		 * The configuration names the secret, which lives in the secret storage of the installation.
		 * </p>
		 */
		@Name(TOKEN)
		@Format(SecretSourceFormat.class)
		PolymorphicConfiguration<? extends SecretSource> getToken();

	}

	private final TrackerProviderType _type;

	private final TrackerProvider _provider;

	/** What is wrong with the settings, <code>null</code> for nothing. */
	private final ResKey _settingsProblem;

	private final SecretSource _token;

	/** The client TLS of the connection, <code>null</code> for the default TLS settings of the JVM. */
	private final ClientTLS _tls;

	/**
	 * Creates a {@link FeedbackService} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	public FeedbackService(InstantiationContext context, Config<?> config) {
		super(context, config);
		_token = context.getInstance(config.getToken());
		_tls = context.getInstance(config.getTls());
		TrackerProviderType type = null;
		TrackerProvider provider = null;
		ResKey problem = null;
		if (config.getTracker().isBlank()) {
			problem = I18NConstants.NO_TRACKER;
		} else if (config.getPlace().isBlank()) {
			problem = I18NConstants.ERROR_SETTINGS__REASON.fill(I18NConstants.ERROR_MISSING_PLACE);
		} else {
			try {
				TrackerService trackers = TrackerService.getInstance();
				type = trackers.getProviderType(config.getTracker());
				provider =
					trackers.createProvider(config.getTracker(), config.getUrl(), config.getUser(), config.getToken(), _tls);
			} catch (TopLogicException ex) {
				problem = I18NConstants.ERROR_SETTINGS__REASON.fill(ex.getErrorKey());
			}
		}
		_type = type;
		_provider = provider;
		_settingsProblem = problem;
	}

	@Override
	protected void startUp() {
		super.startUp();
		ResKey problem = problem();
		if (problem != null && !getConfig().getTracker().isBlank()) {
			Logger.warn("Users cannot report problems to the issue tracker: "
				+ Resources.getSystemInstance().getString(problem), FeedbackService.class);
		}
	}

	/**
	 * Why nothing can be reported.
	 *
	 * <p>
	 * Does not ask the issue tracker. The secret is looked up at each call, so a secret provided later
	 * takes effect without a restart. No answer contains the secret.
	 * </p>
	 *
	 * @return The reason, <code>null</code> if the settings are complete.
	 */
	public ResKey problem() {
		if (_settingsProblem != null) {
			return _settingsProblem;
		}
		ResKey problem = _tls == null || _tls.isAvailable() ? tokenProblem() : I18NConstants.ERROR_MISSING_TLS;
		return problem == null ? null : I18NConstants.ERROR_SETTINGS__REASON.fill(problem);
	}

	private ResKey tokenProblem() {
		if (!_type.usesCredentials()) {
			return null;
		}
		String token;
		try {
			token = _token == null ? null : _token.lookup();
		} catch (I18NRuntimeException ex) {
			return ex.getErrorKey();
		}
		if (token == null) {
			ResKey reference = _token == null ? null : _token.reference();
			return reference == null ? I18NConstants.ERROR_MISSING_TOKEN
				: I18NConstants.ERROR_MISSING_TOKEN__SECRET.fill(reference);
		}
		if (_type.usesUser() && StringServices.isEmpty(getConfig().getUser())
			&& token.indexOf(BasicCredentials.SEPARATOR) < 0) {
			return I18NConstants.ERROR_MISSING_USER;
		}
		return null;
	}

	/**
	 * The issues the reports go to.
	 *
	 * @throws TopLogicException
	 *         With the {@link #problem()}, if there is one.
	 */
	public IssueTracker issues() {
		ResKey problem = problem();
		if (problem != null) {
			throw new TopLogicException(problem);
		}
		return _provider.tracker(getConfig().getPlace().strip());
	}

	/**
	 * Names the issue tracker and the place in it, for the person who confirms what is sent there; in
	 * the language of the current user.
	 */
	public String target() {
		return String.join("\n",
			List.of(Resources.getInstance().getString(_type.getLabel()) + ": " + issues().name(), _provider.url()));
	}

	/**
	 * The {@link FeedbackService} of the application.
	 */
	public static FeedbackService getInstance() {
		return Module.INSTANCE.getImplementationInstance();
	}

	/**
	 * Module of the {@link FeedbackService}.
	 */
	public static final class Module extends TypedRuntimeModule<FeedbackService> {

		/** Singleton {@link Module} instance. */
		public static final Module INSTANCE = new Module();

		private Module() {
			// Singleton constructor.
		}

		@Override
		public Class<FeedbackService> getImplementation() {
			return FeedbackService.class;
		}

	}

}
