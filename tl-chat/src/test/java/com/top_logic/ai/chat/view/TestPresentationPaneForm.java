/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.chat.view;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.table.AttributeColumn;
import com.top_logic.layout.view.table.ColumnProviderService;
import com.top_logic.layout.view.table.ColumnsConfig;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.security.SecurityConfigurationService;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.manager.AccessManager;
import com.top_logic.util.model.ModelService;

/**
 * The presentation pane shows the form of an object whatever its type's attributes are.
 *
 * <p>
 * A computed list of classifiers is no list of objects a table could show: the form shows it as a
 * field, as it shows a stored one, while a composition stays a table of its own.
 * </p>
 */
public class TestPresentationPaneForm extends BasicTestCase {

	/** The class of the objects shown, see {@code test.pane.model.xml}. */
	private static final String ITEM = "test.pane:Item";

	/**
	 * The form of an object with a computed list of classifiers is built; that list is a field, not
	 * a table.
	 */
	public void testAComputedListOfClassifiersIsAField() {
		TLClass type = (TLClass) TLModelUtil.findType(ITEM);
		TLObject item;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			item = ModelService.getInstance().getFactory().createObject(type, null);
			tx.commit();
		}
		assertEquals("form", shownAs(item));

		assertFalse("A list of classifiers is shown as a field.", PaneLayouts.isTable(type.getPart("colors")));
		assertTrue("A composition stays a table of its own.", PaneLayouts.isTable(type.getPart("parts")));
	}

	/**
	 * The table of a composition naming its main properties is left to choose its columns, which are
	 * these properties; for any other one of a type naming none, the pane chooses them.
	 */
	public void testMainPropertiesOfComposition() {
		TLClass type = (TLClass) TLModelUtil.findType(ITEM);

		assertNull(((AttributeTableElement.Config) PresentationPane.table(type.getPart("describedParts"))).getColumns());

		ColumnsConfig chosen =
			((AttributeTableElement.Config) PresentationPane.table(type.getPart("parts"))).getColumns();
		assertEquals(List.of("name"), chosen.getColumns().stream()
			.map(column -> ((AttributeColumn.Config) column).getAttribute()).toList());
	}

	private static Object shownAs(TLObject object) {
		ReactWindowRegistry registry = new ReactWindowRegistry("test-session");
		String window = "paneFormWindow";
		DefaultReactContext react = new DefaultReactContext("/app", window, registry.getOrCreateQueue(window), registry);
		ViewChannel input = new DefaultViewChannel("paneInput");
		PresentationPane pane = new PresentationPane(new DefaultViewContext(react), input,
			new ReactControl(react, null, "TLTest"), () -> {
				// Nothing to tell a browser.
			});
		try {
			input.set(object);
			List<Map<String, Object>> steps = pane.state();
			assertEquals("The pane built a step rather than swallowing a failure.", 1, steps.size());
			return steps.get(0).get("kind");
		} finally {
			pane.dispose();
		}
	}

	/** The model and what the pane's views are built with. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestPresentationPaneForm.class),
				ModelService.Module.INSTANCE,
				AccessManager.Module.INSTANCE,
				SecurityConfigurationService.Module.INSTANCE,
				ColumnProviderService.Module.INSTANCE,
				FieldControlService.Module.INSTANCE));
	}
}
