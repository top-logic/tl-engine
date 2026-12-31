/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security.report;

import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.util.ResKey;

/**
 * The sentences {@link ToolAccessLabels} assembles about a policy.
 */
public class TestToolAccessLabels extends TestCase {

	/** The labels resolve configuration types through the type index. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestToolAccessLabels.class)));
	}

	/** The names a sentence lists are ordered in the language of the user. */
	public void testNamesAreOrderedInTheLanguage() {
		ResKey warning = ToolAccessLabels.dataRoleWithoutModelRights("lookupEditor",
			Set.of(ToolGroups.DATA_WRITE), Set.of("Zoo", "Ärzte", "apfel"));
		assertEquals("apfel, Ärzte, Zoo", warning.arguments()[2]);
	}

	/**
	 * A role whose data tools reach the types without security is not told they see nothing; it is
	 * told what they reach. Without such types the original sentence stands.
	 */
	public void testDataRoleWarningNamesWhatWithoutSecurityReaches() {
		ResKey precise = ToolAccessLabels.dataRoleWithoutModelRights("lookupEditor",
			Set.of(ToolGroups.DATA_WRITE), Set.of("pm.lookup", "pm:Note"));
		assertEquals(I18NConstants.WARN_DATA_ROLE_ONLY_WITHOUT_SECURITY__ROLE_GROUPS_PARTS.getKey(),
			precise.getKey());
		assertEquals(List.of("lookupEditor", ToolGroups.DATA_WRITE, "pm:Note, pm.lookup"),
			List.of(precise.arguments()));

		ResKey nothing = ToolAccessLabels.dataRoleWithoutModelRights("dora",
			Set.of(ToolGroups.DATA_WRITE), Set.of());
		assertEquals(I18NConstants.WARN_DATA_ROLE_WITHOUT_MODEL_RIGHTS__ROLE_GROUPS.getKey(),
			nothing.getKey());
	}

}
