/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.schema;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.CustomPropertiesDecorator;
import test.com.top_logic.basic.CustomPropertiesSetup;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.TestUtils;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.Settings;
import com.top_logic.basic.db.schema.setup.config.SchemaConfiguration;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.sql.ConnectionPoolRegistry;
import com.top_logic.knowledge.service.InitialTableSetup;
import com.top_logic.knowledge.service.KBUtils;

/**
 * Test of {@link ModelSchemaContributor} in the state of the application, in which the
 * {@link InitialTableSetup} creates the tables of an empty database: most services are not started
 * yet.
 */
@SuppressWarnings("javadoc")
public class TestModelSchemaContributor extends TestCase {

	public void testWithoutServices() throws Exception {
		boolean[] derived = { false };
		ModuleUtil.INSTANCE.restart(Settings.Module.INSTANCE, () -> {
			assertFalse(Settings.Module.INSTANCE.isActive());
			derived[0] = KBUtils.getSchemaConfigResolved(SchemaConfiguration.DEFAULT_NAME).getConfig()
				.getMetaObjects().getTypes().containsKey("TestDerivedColumnsSpecial");
			assertFalse(Settings.Module.INSTANCE.isActive());
		});
		assertTrue(derived[0]);
	}

	public static Test suite() {
		Test services = ServiceTestSetup.createSetup(TestModelSchemaContributor.class,
			ConnectionPoolRegistry.Module.INSTANCE);
		return ModuleTestSetup.setupModule(TestUtils.doNotMerge(new CustomPropertiesSetup(services,
			CustomPropertiesDecorator.createFileName(TestDerivedColumns.class,
				TestDerivedColumns.class.getSimpleName() + FileUtilities.XML_FILE_ENDING),
			true)));
	}

}
