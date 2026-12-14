/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.mcp;

import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.form.FieldSubmitArguments;
import com.top_logic.layout.react.control.form.FieldValueArguments;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.identity.ProjectionMode;
import com.top_logic.layout.react.scripting.ScriptRecorder;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.error.TopLogicException;

/**
 * The field of the token of a sign-in at an MCP server ({@link McpTokenInputControlProvider}) takes
 * the token from the browser of the person only: an agent operating the page cannot enter a token,
 * does not see the one entered, and the script recorder does not keep it.
 */
public class TestMcpTokenInputControlProvider extends TestCase {

	/** The token the person types. */
	private static final String TOKEN = "token-of-the-person";

	/** The commands that enter or complete an input of a field. */
	private static final List<String> INPUT_COMMANDS = List.of(ReactFormFieldControl.CMD_VALUE_CHANGED,
		ReactFormFieldControl.COMMIT_COMMAND, ReactFormFieldControl.SUBMIT_COMMAND);

	/** What the person types in the browser reaches the field. */
	public void testBrowserEntersTheToken() {
		ReactFormFieldControl field = field();

		field.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, TOKEN));

		assertEquals(TOKEN, field.getFieldModel().getValue());
	}

	/**
	 * An agent is offered no input command of the field, and a command sent anyway is refused and
	 * changes nothing.
	 */
	public void testAgentCannotEnterAToken() {
		ReactFormFieldControl field = field();

		for (String command : INPUT_COMMANDS) {
			assertFalse(command, field.scriptingCommands().contains(command));
			assertFalse(command, field.scriptingCommandState(command).isExecutable());
		}
		refused(() -> field.executeCommand(ReactFormFieldControl.CMD_VALUE_CHANGED,
			Map.of(FieldValueArguments.VALUE, "token-of-another-account")));
		refused(() -> field.executeCommand(ReactFormFieldControl.SUBMIT_COMMAND,
			Map.of(FieldSubmitArguments.VALUE, "token-of-another-account")));
		refused(() -> field.executeCommand(ReactFormFieldControl.COMMIT_COMMAND, Map.of()));

		assertNull(field.getFieldModel().getValue());
	}

	/** The script recorder keeps no step of what the person types. */
	public void testInputIsNotRecorded() {
		ReactFormFieldControl field = field();
		ScriptRecorder recorder = new ScriptRecorder();
		recorder.start();

		for (String command : INPUT_COMMANDS) {
			assertFalse(command, field.isRecordable(command));
		}
		recorder.capture(field, field, ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, TOKEN));
		recorder.capture(field, field, ReactFormFieldControl.SUBMIT_COMMAND, Map.of(FieldSubmitArguments.VALUE, TOKEN));

		assertEquals(List.of(), recorder.steps());
	}

	/** What an agent reads of the page does not hold the entered token, in any projection. */
	public void testTokenIsNotProjected() {
		ReactFormFieldControl field = field();
		field.executeClientCommand(ReactFormFieldControl.CMD_VALUE_CHANGED, Map.of(FieldValueArguments.VALUE, TOKEN));

		for (ProjectionMode mode : ProjectionMode.values()) {
			Map<String, Object> state = field.scriptingScalarState(mode);
			assertFalse(mode + ": " + state, state.containsKey(FieldState.VALUE__PROP));
			assertFalse(mode + ": " + state, String.valueOf(state).contains(TOKEN));
		}
	}

	private static void refused(Runnable input) {
		try {
			input.run();
		} catch (TopLogicException ex) {
			return;
		}
		fail("Input of an agent taken.");
	}

	private static ReactFormFieldControl field() {
		DefaultReactContext context =
			new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
		return (ReactFormFieldControl) new McpTokenInputControlProvider().createControl(context, null,
			new AbstractFieldModel(null));
	}

	/**
	 * The test suite, started with the resource bundles a refused input needs for its message.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestMcpTokenInputControlProvider.class, ResourcesModule.Module.INSTANCE));
	}
}
