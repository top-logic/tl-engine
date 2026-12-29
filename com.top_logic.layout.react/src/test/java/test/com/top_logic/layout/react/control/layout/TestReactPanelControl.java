/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.layout;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.control.layout.ReactToolbarControl;
import com.top_logic.layout.react.control.layout.ToolbarGroupDisplay;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that {@link ReactPanelControl} propagates {@link ReactControl#attach() attach} and
 * {@link ReactControl#detach() detach} to its content child (like the other composite controls do),
 * so content lifecycle hooks ({@code onAttach}/{@code onDetach}, e.g. form model-listener
 * registration) fire while the panel is displayed, and that it sends its toolbar and button bar
 * only while they hold a command.
 */
public class TestReactPanelControl extends TestCase {

	/** Name of the state of {@link ReactPanelControl#setErrorMessage(String)}. */
	private static final String ERROR_MESSAGE = "errorMessage";

	/** Name of the icon state of {@link ReactPanelControl#setErrorMessage(String)}. */
	private static final String ERROR_ICON = "errorIcon";

	/** Name of the state of {@link ReactPanelControl#setFullLine(boolean)}. */
	private static final String FULL_LINE = "fullLine";

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/** A panel with an empty toolbar and an empty button bar sends neither. */
	public void testEmptyBarsAreNotSent() {
		ReactPanelControl panel = panel(new ReactToolbarControl(_context), new ReactToolbarControl(_context));

		assertNull(state(panel).get(ReactPanelControl.TOOLBAR));
		assertNull(state(panel).get(ReactPanelControl.BUTTON_BAR));
	}

	/** The toolbar is sent once it receives a command, and taken back when it loses it. */
	public void testToolbarFollowsItsCommands() {
		ReactToolbarControl toolbar = new ReactToolbarControl(_context);
		ReactPanelControl panel = panel(toolbar, new ReactToolbarControl(_context));

		toolbar.replaceGroups(withCommand());
		assertNotNull("A toolbar with a command is sent.", state(panel).get(ReactPanelControl.TOOLBAR));
		assertNull("The button bar stays empty.", state(panel).get(ReactPanelControl.BUTTON_BAR));

		toolbar.replaceGroups(new ReactToolbarControl(_context));
		assertNull("A toolbar without commands is taken back.", state(panel).get(ReactPanelControl.TOOLBAR));
	}

	/** The button bar is sent once it receives a command, and taken back when it loses it. */
	public void testButtonBarFollowsItsCommands() {
		ReactToolbarControl buttonBar = new ReactToolbarControl(_context);
		ReactPanelControl panel = panel(new ReactToolbarControl(_context), buttonBar);

		buttonBar.replaceGroups(withCommand());
		assertNotNull("A button bar with a command is sent.", state(panel).get(ReactPanelControl.BUTTON_BAR));
		assertNull("The toolbar stays empty.", state(panel).get(ReactPanelControl.TOOLBAR));

		buttonBar.replaceGroups(new ReactToolbarControl(_context));
		assertNull("A button bar without commands is taken back.",
			state(panel).get(ReactPanelControl.BUTTON_BAR));
	}

	/** A toolbar holding a command from the start is sent right away. */
	public void testToolbarWithCommandIsSentRightAway() {
		ReactPanelControl panel = panel(withCommand(), new ReactToolbarControl(_context));

		assertNotNull(state(panel).get(ReactPanelControl.TOOLBAR));
	}

	/** A bar the panel does not send still belongs to it and is disposed with it. */
	public void testUnsentBarsAreDisposedWithThePanel() {
		ReactToolbarControl toolbar = new ReactToolbarControl(_context);
		ReactToolbarControl buttonBar = new ReactToolbarControl(_context);
		ReactPanelControl panel = panel(toolbar, buttonBar);

		panel.cleanupTree();

		assertTrue(toolbar.isDisposed());
		assertTrue(buttonBar.isDisposed());
	}

	/** The explanation is offered as help text only together with an explanation. */
	public void testExplanation() {
		ReactPanelControl panel = panel(null, null);

		panel.setExplanation("What the panel shows.", true);
		assertEquals("What the panel shows.", state(panel).get(ReactPanelControl.EXPLANATION));
		assertEquals(Boolean.TRUE, state(panel).get(ReactPanelControl.EXPLANATION_HELP));

		panel.setExplanation(null, true);
		assertNull(state(panel).get(ReactPanelControl.EXPLANATION));
		assertEquals("No help text without an explanation.", Boolean.FALSE,
			state(panel).get(ReactPanelControl.EXPLANATION_HELP));
	}

	/** An error message is shown until it is taken back. */
	public void testErrorMessage() {
		ReactPanelControl panel = panel(null, null);
		assertNull(state(panel).get(ERROR_MESSAGE));

		panel.setErrorMessage("Invalid.");
		assertEquals("Invalid.", state(panel).get(ERROR_MESSAGE));
		assertNotNull("The message is shown behind an icon.", state(panel).get(ERROR_ICON));

		panel.setErrorMessage(null);
		assertNull(state(panel).get(ERROR_MESSAGE));
	}

	/** A panel spans the whole row of a form grid on request. */
	public void testFullLine() {
		ReactPanelControl panel = panel(null, null);
		assertNull(state(panel).get(FULL_LINE));

		panel.setFullLine(true);
		assertEquals(Boolean.TRUE, state(panel).get(FULL_LINE));
	}

	private ReactPanelControl panel(ReactToolbarControl toolbar, ReactToolbarControl buttonBar) {
		return new ReactPanelControl(_context, null, new ReactStackControl(_context, List.of()), toolbar,
			buttonBar, false, false, false);
	}

	/** A toolbar holding a single command. */
	private ReactToolbarControl withCommand() {
		ReactToolbarControl toolbar = new ReactToolbarControl(_context);
		toolbar.addGroup("edit", ToolbarGroupDisplay.INLINE, null, null,
			List.of(new ReactControl(_context, null, "TLText")));
		return toolbar;
	}

	/** The client state of the given panel. */
	private static Map<?, ?> state(ReactPanelControl panel) {
		try {
			return (Map<?, ?>) JSON.fromString(panel.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	/**
	 * The panel's content child is attached while the panel is attached, and detached again on
	 * detach.
	 */
	public void testPropagatesAttachToContent() {
		ReactContext context = new DefaultReactContext("", "test", new SSEUpdateQueue(),
				new ReactWindowRegistry("test"));
		ReactControl child = new ReactStackControl(context, List.of());
		ReactPanelControl panel =
			new ReactPanelControl(context, "title", child, null, null, false, false, false);

		assertFalse("Content is not attached before the panel is attached.", child.isAttached());

		panel.attach();
		assertTrue("Panel propagates attach to its content.", child.isAttached());

		panel.detach();
		assertFalse("Panel propagates detach to its content.", child.isAttached());
	}

	/**
	 * Test suite, providing the theme the icon of an error message is resolved in.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(TestReactPanelControl.class,
			TypeIndex.Module.INSTANCE, ThemeFactory.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}
}
