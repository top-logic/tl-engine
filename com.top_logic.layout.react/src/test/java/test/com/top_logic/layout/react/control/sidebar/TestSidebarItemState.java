/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.sidebar;

import java.util.List;
import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.sidebar.CommandItem;
import com.top_logic.layout.react.control.sidebar.ExecuteCommandArguments;
import com.top_logic.layout.react.control.sidebar.ReactSidebarControl;
import com.top_logic.layout.react.control.sidebar.SidebarItem;
import com.top_logic.layout.react.control.upload.FileChooserDisplay;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.tool.execution.ExecutableState.CommandVisibility;
import com.top_logic.util.error.TopLogicException;

import test.com.top_logic.layout.react.control.CommandFailures;

/**
 * Tests that a {@link CommandItem} carries the executability of the command it hosts: to the
 * display, and to the execution the display is an offer of.
 *
 * <p>
 * The item follows a command that becomes invisible or unexecutable while the sidebar stands. What
 * the user is shown must therefore be re-sent when the item's state changes, and an item shown out
 * of reach - or not shown at all - must refuse its action: the command is addressable by anything
 * that can talk to the server, so the display alone does not withhold it.
 * </p>
 */
public class TestSidebarItemState extends TestCase {

	/** The wire name of {@link CommandItem#isHidden()}. */
	private static final String HIDDEN = "hidden";

	/** The wire name of {@link CommandItem#isDisabled()}. */
	private static final String DISABLED = "disabled";

	/** The wire name of {@link CommandItem#getTooltip()}. */
	private static final String TOOLTIP = "tooltip";

	/** The state field holding the serialized sidebar items. */
	private static final String ITEMS = "items";

	/** The state field holding an item's id. */
	private static final String ID = "id";

	private static final String COMMAND_ID = "command";

	/** The reason the hosted command's rules give for refusing it. */
	private static final ResKey REASON = ResKey.text("Refused for a reason of the command's own.");

	private int _executions;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_executions = 0;
	}

	/** An item in its ordinary state costs no extra field on the wire. */
	public void testAnOrdinaryItemReportsNeitherFlag() {
		Map<String, Object> state = commandItem().toStateMap();

		assertNull("An item that is shown does not report itself as hidden.", state.get(HIDDEN));
		assertNull("An item that can be activated does not report itself as disabled.",
			state.get(DISABLED));
		assertNull("An item with nothing to explain sends no tooltip.", state.get(TOOLTIP));
	}

	/** Both flags reach the display once set. */
	public void testTheFlagsAreReported() {
		CommandItem item = commandItem();
		item.setHidden(true);
		item.setDisabled(true);

		Map<String, Object> state = item.toStateMap();

		assertEquals(Boolean.TRUE, state.get(HIDDEN));
		assertEquals(Boolean.TRUE, state.get(DISABLED));
	}

	/**
	 * The reason an item is out of reach reaches the client, where the pointer finds it.
	 */
	public void testTheTooltipIsSent() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);

		item.setDisabled(true);
		item.setTooltip("No model");
		sidebar.refreshItems();

		assertEquals("The item is shown out of reach without saying why.",
			"No model", commandState(sidebar).get(TOOLTIP));

		item.setDisabled(false);
		item.setTooltip(null);
		sidebar.refreshItems();

		assertNull("The reason outlived the state it explained.", commandState(sidebar).get(TOOLTIP));
	}

	/**
	 * A state change applied to an item reaches the client with the item list it is part of.
	 */
	public void testARefreshSendsTheChangedItem() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);

		assertNull("The item starts out activatable.", commandState(sidebar).get(DISABLED));

		item.setDisabled(true);
		sidebar.refreshItems();

		assertEquals("The item was disabled, but the client still holds the state it was sent "
			+ "when the sidebar was built.", Boolean.TRUE, commandState(sidebar).get(DISABLED));
	}

	/** An item shown out of reach does not run its action, however its command is addressed. */
	public void testADisabledItemRefusesItsAction() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);
		item.setDisabled(true);
		sidebar.refreshItems();

		TopLogicException result = execute(sidebar);

		assertNotNull("A command the user interface shows out of reach was run.", result);
		assertEquals(0, _executions);
	}

	/** An item that is not shown at all does not run its action either. */
	public void testAHiddenItemRefusesItsAction() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);
		item.setHidden(true);
		sidebar.refreshItems();

		TopLogicException result = execute(sidebar);

		assertNotNull("A command the user interface does not offer was run.", result);
		assertEquals(0, _executions);
	}

	/**
	 * An item refused by the state of its command reports that state with the reason the rules
	 * gave, not the generic one of its flags.
	 */
	public void testADisabledItemReportsTheReasonOfItsCommand() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);
		item.setExecutableState(ExecutableState.createDisabledState(REASON));
		sidebar.refreshItems();

		TopLogicException result = execute(sidebar);

		assertNotNull(result);
		assertEquals(0, _executions);
		assertEquals("The refusal must tell why.", REASON, result.getDetails());
		assertEquals(Boolean.TRUE, commandState(sidebar).get(DISABLED));
		assertNull(commandState(sidebar).get(HIDDEN));
	}

	/** The same holds for an item its command hides. */
	public void testAHiddenItemReportsTheReasonOfItsCommand() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);
		item.setExecutableState(new ExecutableState(CommandVisibility.HIDDEN, REASON));
		sidebar.refreshItems();

		TopLogicException result = execute(sidebar);

		assertNotNull(result);
		assertEquals(0, _executions);
		assertEquals("The refusal must tell why.", REASON, result.getDetails());
		assertEquals(Boolean.TRUE, commandState(sidebar).get(HIDDEN));
	}

	/**
	 * A flag set after the command's state no longer matches that state, so its reason is not
	 * reported for a refusal it does not explain.
	 */
	public void testAStaleReasonIsNotReported() {
		CommandItem item = commandItem();
		ReactSidebarControl sidebar = sidebar(item);
		item.setExecutableState(ExecutableState.createDisabledState(REASON));
		item.setDisabled(false);
		item.setHidden(true);

		TopLogicException result = execute(sidebar);

		assertNotNull(result);
		assertEquals(ExecutableState.NOT_EXEC_HIDDEN, item.getExecutableState());
		assertNotSame(REASON, result.getDetails());
	}

	/** The item as it is offered runs its action. */
	public void testAnOfferedItemRunsItsAction() {
		ReactSidebarControl sidebar = sidebar(commandItem());

		TopLogicException result = execute(sidebar);

		assertNull(result);
		assertEquals(1, _executions);
	}

	/** The client learns which file chooser an item uploading files opens, and only for such an item. */
	public void testFileChooser() {
		assertFalse(commandState(sidebar(commandItem())).containsKey(CommandItem.FILE_CHOOSER));

		CommandItem item = commandItem();
		item.setFileChooser(FileChooserDisplay.of(".pdf", true));

		assertEquals(Map.of("accept", ".pdf", "multiple", Boolean.TRUE),
			commandState(sidebar(item)).get(CommandItem.FILE_CHOOSER));
	}

	private TopLogicException execute(ReactSidebarControl sidebar) {
		return CommandFailures.outcome(() -> sidebar.executeCommand(ReactSidebarControl.EXECUTE_COMMAND_COMMAND,
			Map.of(ExecuteCommandArguments.ITEM_ID, COMMAND_ID)));
	}

	private CommandItem commandItem() {
		return new CommandItem(COMMAND_ID, "Command", null, context -> {
			_executions++;
		});
	}

	private static ReactSidebarControl sidebar(CommandItem item) {
		ReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		List<SidebarItem> items = List.of(item);
		return new ReactSidebarControl(context, items, null, false, null, null);
	}

	/**
	 * The state of the command item as the client holds it.
	 */
	private static Map<String, Object> commandState(ReactSidebarControl sidebar) {
		for (Object item : items(sidebar)) {
			@SuppressWarnings("unchecked")
			Map<String, Object> state = (Map<String, Object>) item;
			if (COMMAND_ID.equals(state.get(ID))) {
				return state;
			}
		}
		throw new AssertionError("The sidebar does not report its command item to the client.");
	}

	private static List<?> items(ReactSidebarControl sidebar) {
		try {
			@SuppressWarnings("unchecked")
			Map<String, Object> state = (Map<String, Object>) JSON.fromString(sidebar.stateAsJSON());
			return (List<?>) state.get(ITEMS);
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

}
