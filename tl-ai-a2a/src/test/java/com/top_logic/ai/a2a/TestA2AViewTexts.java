/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.a2a;

import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.misc.DescendingConfigurationItemVisitor;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.form.TextInputControlProvider;
import com.top_logic.layout.view.table.ComputedColumn;
import com.top_logic.model.search.expr.config.SearchBuilder;

/**
 * Tests the view of the conversations with other systems: what the other side, a user or a model
 * wrote names its invisible characters.
 */
public class TestA2AViewTexts extends BasicTestCase {

	private static final String VIEW = "/WEB-INF/views/tl-ai-a2a/admin/a2a.view.xml";

	/** Each column of a foreign text marks it, and no other column does. */
	public void testColumnsMarkInvisibleCharacters() throws Exception {
		Set<String> marked = new TreeSet<>();
		new DescendingConfigurationItemVisitor() {
			@Override
			public void handleProperties(ConfigurationItem config) {
				if (config instanceof ComputedColumn.Config column) {
					TLInputControl control = column.getAnnotation(TLInputControl.class);
					if (control != null && ((TextInputControlProvider.Config) control.getImpl()).getMarkInvisible()) {
						marked.add(column.getName());
					}
				}
				super.handleProperties(config);
			}

			@Override
			protected void handlePlainProperty(ConfigurationItem config, PropertyDescriptor property) {
				// Holds no column.
			}
		}.handleProperties(ViewLoader.loadConfig(VIEW));

		assertEquals(Set.of("agent", "remote", "topic", "from", "text", "tool", "arguments", "result"), marked);
	}

	/** The suite, with what loading a view needs. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(new TestSuite(TestA2AViewTexts.class), SearchBuilder.Module.INSTANCE));
	}

}
