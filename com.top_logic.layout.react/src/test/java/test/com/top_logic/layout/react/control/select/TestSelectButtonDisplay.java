/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.select;

import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.form.model.SimpleSelectFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.select.ReactDropdownSelectControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.DropdownSelectState;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the shape {@link SelectDisplay#BUTTON} of a {@link ReactDropdownSelectControl}: drawn by
 * the component of the list that opens on demand, fetching its options when opened, and picking an
 * option as the value of the field.
 */
public class TestSelectButtonDisplay extends BasicTestCase {

	/** The {@code loadOptions} command of {@link ReactDropdownSelectControl}. */
	private static final String CMD_LOAD_OPTIONS = ReactDropdownSelectControl.CMD_LOAD_OPTIONS;

	/** The component drawing a list that opens on demand. */
	private static final String MODULE_DROPDOWN = "TLDropdownSelect";

	/** The shape opens a list like the dropdown and is therefore not handed every option at once. */
	public void testOpensList() {
		assertTrue(SelectDisplay.BUTTON.opensList());
		assertFalse(SelectDisplay.BUTTON.showsAllOptions());
		assertTrue(SelectDisplay.DROPDOWN.opensList());
		assertFalse(SelectDisplay.CHIPS.opensList());
		assertFalse(SelectDisplay.SEGMENTED.opensList());
		assertFalse(SelectDisplay.RADIO.opensList());
		assertEquals("button", SelectDisplay.BUTTON.getExternalName());
	}

	/** The button opens the list of the dropdown: the same component, told the shape. */
	public void testDrawnByDropdownComponent() {
		ReactDropdownSelectControl select = select(new SimpleSelectFieldModel(null, List.of("alpha", "beta"), false));

		assertEquals(MODULE_DROPDOWN, select.getReactModule());
		assertTrue(select.stateAsJSON().contains(
			property(DropdownSelectState.DISPLAY__PROP, DropdownSelectState.Display.BUTTON.protocolName())));
	}

	/** The options are fetched when the list opens, not when the button is displayed. */
	public void testOptionsLoadedOnOpen() {
		ReactDropdownSelectControl select = select(new SimpleSelectFieldModel(null, List.of("alpha", "beta"), false));

		String initial = select.stateAsJSON();
		assertTrue(initial.contains("\"" + DropdownSelectState.OPTIONS_LOADED__PROP + "\":false"));
		assertFalse("No option is described before the list opens.", initial.contains("\"alpha\""));

		select.executeClientCommand(CMD_LOAD_OPTIONS, Map.of());

		String loaded = select.stateAsJSON();
		assertTrue(loaded.contains("\"" + DropdownSelectState.OPTIONS_LOADED__PROP + "\":true"));
		assertTrue(loaded.contains("\"alpha\""));
		assertTrue(loaded.contains("\"beta\""));
	}

	/** Picking an option sets the value of the field, as in the dropdown. */
	public void testPickSetsValue() {
		SimpleSelectFieldModel model = new SimpleSelectFieldModel(null, List.of("alpha", "beta"), false);
		ReactDropdownSelectControl select = select(model);
		select.executeClientCommand(CMD_LOAD_OPTIONS, Map.of());

		String id = select.objectIdentities().idOf("beta");
		assertNotNull(id);
		select.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, List.of(id)));

		assertEquals(List.of("beta"), model.getValue());
	}

	/** The icon of the button is sent encoded; without one, the client shows the icon for adding. */
	public void testButtonImage() {
		ReactDropdownSelectControl select = select(new SimpleSelectFieldModel(null, List.of("alpha"), false));
		assertFalse(select.stateAsJSON().contains("\"" + DropdownSelectState.BUTTON_IMAGE__PROP + "\""));

		select.setButtonImage(ThemeImage.forTest("css:fa-solid fa-file-circle-plus"));
		assertTrue(select.stateAsJSON()
			.contains(property(DropdownSelectState.BUTTON_IMAGE__PROP, "css:fa-solid fa-file-circle-plus")));

		select.setButtonImage(null);
		assertFalse(select.stateAsJSON()
			.contains(property(DropdownSelectState.BUTTON_IMAGE__PROP, "css:fa-solid fa-file-circle-plus")));
	}

	/** The label names the button. */
	public void testLabel() {
		ReactDropdownSelectControl select = select(new SimpleSelectFieldModel(null, List.of("alpha"), false));

		select.setLabel("Add entry");

		assertTrue(select.stateAsJSON().contains(property(FieldState.LABEL__PROP, "Add entry")));
	}

	private static ReactDropdownSelectControl select(SimpleSelectFieldModel model) {
		return new ReactDropdownSelectControl(
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test")),
			model, String::valueOf, null, false, SelectDisplay.BUTTON);
	}

	private static String property(String name, String value) {
		return "\"" + name + "\":\"" + value + "\"";
	}

	/**
	 * The suite of tests.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestSelectButtonDisplay.class, TypeIndex.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}

}
