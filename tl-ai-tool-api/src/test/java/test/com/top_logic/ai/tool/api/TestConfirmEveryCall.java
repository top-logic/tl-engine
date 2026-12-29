/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.ai.tool.api;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import junit.framework.TestCase;

import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.ApprovalPreview;
import com.top_logic.ai.tool.api.I18NConstants;
import com.top_logic.ai.tool.api.P;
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

		/** Sends a text of its own making, which it shows before. */
		@ToolMethod(description = "Greet", mode = ToolMode.EXTERNAL, preview = "greeting")
		public String greet(@P("Whom") String name) {
			return "Sent.";
		}

		/** What {@link #greet(String)} sends. */
		ApprovalPreview greeting(String name) {
			return new ApprovalPreview(
				List.of(new ApprovalPreview.Field(I18NConstants.TOOL_CALL__TOOL.fill("greet"), "Hello " + name)),
				List.of());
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

		assertEquals(Map.of("send", Boolean.TRUE, "greet", Boolean.FALSE, "ping", Boolean.FALSE), demands);
	}

	/** The preview method gets the arguments of the call; a tool without one has no preview. */
	public void testThePreviewIsTheOneOfTheMethod() {
		Map<String, Tool> tools = AnnotatedTools.from(new Sender()).stream()
			.collect(Collectors.toMap(Tool::name, Function.identity()));

		assertEquals("Hello Ann",
			tools.get("greet").approvalPreview(Map.of("name", "Ann"), null).fields().get(0).text());
		assertNull(tools.get("ping").approvalPreview(Map.of(), null));
	}

	/** A preview method that does not exist is an error of the tool, reported when it is created. */
	public void testAMisspelledPreviewIsReported() {
		try {
			AnnotatedTools.from(new Object() {
				@ToolMethod(description = "Send", mode = ToolMode.EXTERNAL, preview = "missing")
				public String send() {
					return "Sent.";
				}
			});
			fail("The method does not exist.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("missing"));
		}
	}
}
