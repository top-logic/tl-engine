/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.layout;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.LabelPosition;
import com.top_logic.layout.react.control.layout.ReactFormLayoutControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests the grid, the message in place of the fields and the exchange of the fields of a
 * {@link ReactFormLayoutControl}.
 */
@SuppressWarnings("javadoc")
public class TestReactFormLayoutControl extends TestCase {

	/** Name of the state holding the fields. */
	private static final String CHILDREN = "children";

	/**
	 * A form layout over a model, handing out its own state.
	 */
	private static final class FormProbe extends ReactFormLayoutControl {

		FormProbe(ReactContext context, Object model) {
			super(context, model, List.of());
		}

		Object state(String key) {
			return getState(key);
		}
	}

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A form layout over a model keeps the layout of the client until its grid is set.
	 */
	public void testLayout() {
		FormProbe form = new FormProbe(_context, "model");
		assertEquals("model", form.getModel());
		assertNull(form.state(ReactFormLayoutControl.MAX_COLUMNS));
		assertNull(form.state(ReactFormLayoutControl.LABEL_POSITION));

		form.setLayout(2, LabelPosition.TOP);

		assertEquals(Integer.valueOf(2), form.state(ReactFormLayoutControl.MAX_COLUMNS));
		assertEquals(LabelPosition.TOP.getExternalName(), form.state(ReactFormLayoutControl.LABEL_POSITION));
	}

	/**
	 * The message is shown in place of the fields until it is taken back.
	 */
	public void testNoModelMessage() {
		FormProbe form = new FormProbe(_context, null);

		form.setNoModelMessage("Nothing selected.");
		assertEquals("Nothing selected.", form.state(ReactFormLayoutControl.NO_MODEL_MESSAGE));

		form.setNoModelMessage(null);
		assertNull(form.state(ReactFormLayoutControl.NO_MODEL_MESSAGE));
	}

	/**
	 * Exchanging the fields of a displayed form hands the display over to the new fields.
	 */
	public void testSetChildren() {
		FormProbe form = new FormProbe(_context, null);
		ReactControl first = text("first");
		form.setChildren(List.of(first));
		form.attach();
		assertTrue(first.isAttached());

		ReactControl second = text("second");
		form.setChildren(List.of(second));

		assertEquals(List.of(second), form.state(CHILDREN));
		assertTrue(second.isAttached());
		assertFalse(first.isAttached());
	}

	private ReactControl text(String text) {
		return new ReactTextControl(_context, text);
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactFormLayoutControl.class,
				TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
