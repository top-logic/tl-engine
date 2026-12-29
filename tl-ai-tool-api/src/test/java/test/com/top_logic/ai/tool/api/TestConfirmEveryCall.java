/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.tool.api;

import java.util.Map;
import java.util.stream.Collectors;

import junit.framework.TestCase;

import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;

/**
 * Tests that {@link ToolMethod#confirmEveryCall()} reaches the {@link Tool} created from the method.
 */
public class TestConfirmEveryCall extends TestCase {

	/** One tool that a person confirms at every call, and one without such a demand. */
	public static class Sender {

		/** Sends something in the name of the user. */
		@ToolMethod(description = "Send", mode = ToolMode.EXTERNAL, confirmEveryCall = true)
		public String send() {
			return "Sent.";
		}

		/** Sends something nobody has to see before. */
		@ToolMethod(description = "Ping", mode = ToolMode.EXTERNAL)
		public String ping() {
			return "Sent.";
		}
	}

	/** Only the tool that demands the confirmation has it. */
	public void testTheToolDemandsWhatItsMethodDeclares() {
		Map<String, Boolean> demands = AnnotatedTools.from(new Sender()).stream()
			.collect(Collectors.toMap(Tool::name, Tool::confirmEveryCall));

		assertEquals(Map.of("send", Boolean.TRUE, "ping", Boolean.FALSE), demands);
	}
}
