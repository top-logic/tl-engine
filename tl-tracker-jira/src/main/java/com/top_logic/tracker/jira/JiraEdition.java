/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.tracker.jira;

import com.top_logic.basic.config.ExternallyNamed;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.util.ResKey;

/**
 * The editions of Jira, which differ in their REST API, their credentials and the format of
 * descriptions and comments.
 */
public enum JiraEdition implements ExternallyNamed {

	/**
	 * Jira Cloud, a site of Atlassian, e.g. {@code https://example.atlassian.net}. The credentials are
	 * the e-mail address of an account and an API token.
	 */
	CLOUD("cloud", I18NConstants.JIRA_CLOUD),

	/**
	 * Jira Data Center or Jira Server on a server of its own. The credentials are a personal access
	 * token.
	 */
	@Label("Data Center")
	DATA_CENTER("datacenter", I18NConstants.JIRA_DATA_CENTER);

	private final String _externalName;

	private final ResKey _label;

	JiraEdition(String externalName, ResKey label) {
		_externalName = externalName;
		_label = label;
	}

	@Override
	public String getExternalName() {
		return _externalName;
	}

	/**
	 * The name of the edition for a user.
	 */
	public ResKey getLabel() {
		return _label;
	}

}
