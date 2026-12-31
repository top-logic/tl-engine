/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.jira;

import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTestCase;

import com.top_logic.tracker.TrackerProviderType;
import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.jira.I18NConstants;
import com.top_logic.tracker.jira.JiraProviderType;

/**
 * Test of the {@link JiraProviderType}s in the configuration of {@code tl-tracker-jira}.
 */
@SuppressWarnings("javadoc")
public class TestJiraProviderType extends TrackerTestCase {

	private static final String SECRET = "jira-token-of-type";

	public void testCloud() {
		TrackerProviderType type = TrackerService.getInstance().getProviderType(JiraProviderType.NAME_CLOUD);
		assertEquals(I18NConstants.JIRA_CLOUD, type.getLabel());
		assertTrue(type.usesUser());
		assertNull("Every site has its own URL.", type.defaultUrl());
		assertEquals("ada@example.com:" + SECRET, type.credentialSecret(" ada@example.com ", SECRET));
		assertRefused(I18NConstants.ERROR_MISSING_EMAIL, () -> type.credentialSecret(null, SECRET));
		assertRefused(I18NConstants.ERROR_MISSING_EMAIL, () -> type.credentialSecret(" ", SECRET));
		for (String email : List.of("ada", "a:da@example.com")) {
			assertRefused(I18NConstants.ERROR_INVALID_EMAIL__EMAIL.fill(email), () -> type.credentialSecret(email, SECRET));
			assertRefused(I18NConstants.ERROR_INVALID_EMAIL__EMAIL.fill(email),
				() -> provider(JiraProviderType.NAME_CLOUD, "https://example.atlassian.net", email, SECRET));
		}
		assertEquals("https://example.atlassian.net/",
			provider(JiraProviderType.NAME_CLOUD, "https://example.atlassian.net", "ada@example.com", SECRET).url());
	}

	public void testDataCenter() {
		TrackerProviderType type = TrackerService.getInstance().getProviderType(JiraProviderType.NAME_DATA_CENTER);
		assertEquals(I18NConstants.JIRA_DATA_CENTER, type.getLabel());
		assertFalse(type.usesUser());
		assertEquals(SECRET, type.credentialSecret("ignored", SECRET));
		assertEquals("https://jira.example.com/jira/",
			provider(JiraProviderType.NAME_DATA_CENTER, "https://jira.example.com/jira", null, SECRET).url());
		for (String cloud : List.of("https://example.atlassian.net/", "https://EXAMPLE.jira.com/")) {
			assertRefused(I18NConstants.ERROR_CLOUD_SITE__URL.fill(cloud),
				() -> provider(JiraProviderType.NAME_DATA_CENTER, cloud, null, SECRET));
		}
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestJiraProviderType.class, TrackerService.Module.INSTANCE));
	}

}
