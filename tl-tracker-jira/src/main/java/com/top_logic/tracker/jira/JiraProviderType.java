/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.StringDefault;
import com.top_logic.basic.credential.BasicCredentials;
import com.top_logic.basic.credential.CredentialProvider;
import com.top_logic.basic.credential.SecretSource;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AbstractTrackerProviderType;
import com.top_logic.tracker.TrackerConnectionSettings;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;
import com.top_logic.util.error.TopLogicException;

/**
 * {@link TrackerProviderType} of Jira. A place is a project, named by its key.
 *
 * <p>
 * There is one type for each {@link JiraEdition}: a connection to Jira Cloud has the URL of the site,
 * the e-mail address of an Atlassian account and an API token; a connection to Jira Data Center has
 * the URL with the context path and a personal access token. The user needs the permissions to browse
 * a project and to create, edit, comment on and transition its issues, and to create attachments.
 * </p>
 *
 * @see JiraProvider
 */
public class JiraProviderType extends AbstractTrackerProviderType<JiraProviderType.Config<?>> {

	/**
	 * Configuration options for {@link JiraProviderType}.
	 */
	public interface Config<I extends JiraProviderType> extends AbstractTrackerProviderType.Config<I> {

		/**
		 * @see #getEdition()
		 */
		String EDITION = "edition";

		/**
		 * @see #getIssueType()
		 */
		String ISSUE_TYPE = "issue-type";

		/**
		 * The edition of the Jira.
		 */
		@Name(EDITION)
		@Mandatory
		JiraEdition getEdition();

		/**
		 * The name of the type new issues get. In a project without this type, they get its first type
		 * that is neither a sub-task nor an epic.
		 */
		@Name(ISSUE_TYPE)
		@StringDefault("Task")
		String getIssueType();

	}

	/**
	 * The {@link #getName() name} the type of {@link JiraEdition#CLOUD} is registered under in the
	 * configuration of {@code tl-tracker-jira}.
	 */
	public static final String NAME_CLOUD = "jira-cloud";

	/**
	 * The {@link #getName() name} the type of {@link JiraEdition#DATA_CENTER} is registered under in the
	 * configuration of {@code tl-tracker-jira}.
	 */
	public static final String NAME_DATA_CENTER = "jira-datacenter";

	private static final char AT = '@';

	/**
	 * Creates a {@link JiraProviderType} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public JiraProviderType(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ResKey getLabel() {
		return getConfig().getEdition().getLabel();
	}

	/**
	 * The user of Jira Cloud is the e-mail address of the account.
	 */
	@Override
	public boolean usesUser() {
		return getConfig().getEdition() == JiraEdition.CLOUD;
	}

	@Override
	public String credentialSecret(String user, String token) {
		if (usesUser()) {
			if (StringServices.isEmpty(user) || user.isBlank()) {
				throw new TopLogicException(I18NConstants.ERROR_MISSING_EMAIL);
			}
			checkEmail(user.strip());
		}
		return super.credentialSecret(user, token);
	}

	@Override
	public CredentialProvider credentials(String user, PolymorphicConfiguration<? extends SecretSource> secret) {
		if (usesUser() && !StringServices.isEmpty(user)) {
			checkEmail(user.strip());
		}
		return super.credentials(user, secret);
	}

	private static void checkEmail(String email) {
		if (email.indexOf(AT) < 0 || email.indexOf(BasicCredentials.SEPARATOR) >= 0) {
			throw new TopLogicException(I18NConstants.ERROR_INVALID_EMAIL__EMAIL.fill(email));
		}
	}

	@Override
	public TrackerProvider createProvider(TrackerConnectionSettings settings) {
		return new JiraProvider(getConfig().getEdition(), settings, timeout(), getConfig().getIssueType());
	}

}
