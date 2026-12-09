/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.citation;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.layout.configedit.ConfigControlService;
import com.top_logic.layout.configedit.PolymorphicOptions;

/**
 * Tests which {@link CitationMarkerSyntax} the form of the {@link AgentService} offers as entry of
 * {@link com.top_logic.ai.core.agent.AgentService.Config#getCitationMarkerSyntaxes()}.
 */
public class TestCitationMarkerSyntaxOptions extends TestCase {

	/**
	 * The syntax of the framework is no option, because the service always adds it itself. The
	 * syntax of an application is one.
	 */
	public void testOnlyTheSyntaxOfAnApplicationIsOffered() {
		ConfigurationItem config = TypedConfiguration.newConfigItem(AgentService.Config.class);
		PropertyDescriptor property =
			config.descriptor().getProperty(AgentService.Config.CITATION_MARKER_SYNTAXES);

		List<Object> options = PolymorphicOptions.compute(config, property).options();

		assertTrue("The syntax of an application is offered: " + options,
			options.contains(RecordCodeMarkers.class));
		assertFalse("The syntax that is always active is not offered: " + options,
			options.contains(LinkMarkers.class));
	}

	/** The options of a property need the configured annotations of the form. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(
			new TestSuite(TestCitationMarkerSyntaxOptions.class), ConfigControlService.Module.INSTANCE));
	}
}
