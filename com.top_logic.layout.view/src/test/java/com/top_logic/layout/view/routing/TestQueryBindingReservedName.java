/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.routing;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.TLTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.view.I18NConstants;
import com.top_logic.layout.view.ViewServlet;
import com.top_logic.util.Resources;

/**
 * Tests that a query binding of the reserved parameter {@link ViewServlet#WINDOW_PARAM} is a
 * configuration error.
 *
 * @see QueryBindingParticipant#checkQueryParam(com.top_logic.basic.config.InstantiationContext,
 *      QueryBindingConfig)
 */
public class TestQueryBindingReservedName extends TestCase {

	/**
	 * Binding the window parameter is reported.
	 */
	public void testWindowParamRefused() {
		QueryBindingConfig binding = binding(ViewServlet.WINDOW_PARAM);

		BufferingProtocol log = new BufferingProtocol();
		QueryBindingParticipant.checkQueryParam(new DefaultInstantiationContext(log), binding);

		assertTrue("Binding the window parameter must be reported.", log.hasErrors());
		String expected = Resources.getInstance().getString(
			I18NConstants.ERROR_RESERVED_QUERY_PARAM__NAME_LOCATION.fill(ViewServlet.WINDOW_PARAM,
				binding.location()));
		assertTrue("Unexpected message: " + log.getError(), log.getError().contains(expected));
	}

	/**
	 * Any other parameter can be bound.
	 */
	public void testOtherParamAccepted() {
		BufferingProtocol log = new BufferingProtocol();
		QueryBindingParticipant.checkQueryParam(new DefaultInstantiationContext(log), binding("window"));

		assertFalse(log.hasErrors());
	}

	private static QueryBindingConfig binding(String queryParam) {
		QueryBindingConfig result = TypedConfiguration.newConfigItem(QueryBindingConfig.class);
		result.update(result.descriptor().getProperty(QueryBindingConfig.QUERY_PARAM), queryParam);
		result.update(result.descriptor().getProperty(QueryBindingConfig.CHANNEL), "value");
		return result;
	}

	/**
	 * Test suite requiring the {@link Resources}.
	 */
	public static Test suite() {
		return TLTestSetup.createTLTestSetup(ServiceTestSetup.createSetup(TestQueryBindingReservedName.class,
			TypeIndex.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
