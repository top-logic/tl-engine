/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo.connector;

import com.top_logic.ai.core.connector.ConnectorRun;
import com.top_logic.ai.core.execution.AgentExecutionStore.InteractionState;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.view.command.ViewCommand;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.util.TLContext;

/**
 * The send command of the test connector of the demo: starts an agent run through
 * {@link ConnectorRun} for the signed-in person, with the message of the page.
 *
 * <p>
 * A connector of a real application receives the message from another system and proves the person
 * there, for example by a link that the person made with their sign-in. The demo has no other
 * system: the signed-in browser window is the proof. What the run asks appears in the list "Waiting
 * requests" of the person, where the person answers it; the page shows the state and the answer of
 * the run through its conversation.
 * </p>
 *
 * <p>
 * All messages of a person go into one conversation of the test connector, so a next message
 * continues it. A message while the run of the conversation still works is refused with a reason.
 * </p>
 */
public class TestConnectorCommand implements ViewCommand {

	/** The name of the test connector; part of the title of its conversations. */
	public static final String CONNECTOR = "demo-test-connector";

	/** The key of the one conversation of a person with the test connector. */
	public static final String CONVERSATION = "demo";

	/**
	 * Configuration of {@link TestConnectorCommand}.
	 */
	public interface Config extends ViewCommand.Config {

		@Override
		@ClassDefault(TestConnectorCommand.class)
		Class<? extends ViewCommand> getImplementationClass();
	}

	/**
	 * Creates a {@link TestConnectorCommand}.
	 */
	@CalledByReflection
	public TestConnectorCommand(InstantiationContext context, Config config) {
		// No configuration of its own.
	}

	@Override
	public void execute(ReactContext context, Object input) {
		if (!(input instanceof String message) || message.isBlank()) {
			throw CommandErrors.notExecutable(ExecutableState.NO_EXEC_NO_MODEL);
		}
		ConnectorRun.start(new ConnectorRun.Request(CONNECTOR, TLContext.currentUser(), null, null, CONVERSATION,
			message), new LoggingListener());
	}

	/**
	 * What the test connector does with what it hears of its run: it writes the end of the run and of
	 * each request into the log. A connector of another system shows a request as a card in its
	 * channel and sends the text pieces to it.
	 */
	private static final class LoggingListener implements ConnectorRun.Listener {

		@Override
		public void text(String piece) {
			// The page reads the answer from the run when it ends.
		}

		@Override
		public void requestWaiting(ConnectorRun.WaitingRequest request) {
			Logger.info("Test connector: request " + request.requestId() + " waits (" + request.type() + ", "
				+ request.header() + ").", TestConnectorCommand.class);
		}

		@Override
		public void requestEnded(String requestId, InteractionState state, String resolution) {
			Logger.info("Test connector: request " + requestId + " ended " + state + ".", TestConnectorCommand.class);
		}

		@Override
		public void ended(ConnectorRun.Outcome outcome) {
			Logger.info("Test connector: run ended " + outcome.status() + ".", TestConnectorCommand.class);
		}
	}
}
