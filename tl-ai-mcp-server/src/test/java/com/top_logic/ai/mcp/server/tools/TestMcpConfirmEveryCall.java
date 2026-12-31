/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.tools;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolResult;
import com.top_logic.ai.tool.api.AnnotatedTools;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMethod;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.util.model.ModelService;

/**
 * An MCP client can neither see nor call a tool with {@link Tool#confirmEveryCall()}: nobody
 * confirms the calls of its requests.
 */
public class TestMcpConfirmEveryCall extends BasicTestCase {

	/** The tools of the test. */
	public static class Sender {

		final AtomicInteger _sent = new AtomicInteger();

		/** Demands the confirmation of every call. */
		@ToolMethod(description = "Send", mode = ToolMode.EXTERNAL, group = ToolGroups.INTERACTION,
			confirmEveryCall = true)
		public String send() {
			_sent.incrementAndGet();
			return "Sent.";
		}

		/** The same without the demand. */
		@ToolMethod(description = "Ping", mode = ToolMode.EXTERNAL, group = ToolGroups.INTERACTION)
		public String ping() {
			return "Pong.";
		}
	}

	private final Sender _sender = new Sender();

	/** The tool is hidden, and a call that names it anyway is refused with the reason. */
	public void testTheToolIsHiddenAndRefused() {
		McpToolDefinition send = define("send");

		assertFalse(send.visibility().isVisibleTo(caller()));
		McpToolResult result = send.handler().call(caller(), Map.of());

		assertTrue(result.isError());
		assertTrue(result.text(), result.text().contains("nobody can confirm"));
		assertEquals(0, _sender._sent.get());
	}

	/** The same tool without the demand is published. */
	public void testAnotherToolIsPublished() {
		McpToolDefinition ping = define("ping");

		assertTrue(ping.visibility().isVisibleTo(caller()));
		assertFalse(ping.handler().call(caller(), Map.of()).isError());
	}

	private McpToolDefinition define(String name) {
		Tool tool = AnnotatedTools.from(_sender).stream().filter(t -> t.name().equals(name)).findFirst().orElseThrow();
		return McpToolAdapter.define(new McpExposure.Published("test." + name, tool, name, name, tool.description()));
	}

	private static McpCaller caller() {
		return new McpCaller(PersonManager.getManager().getRoot(), null);
	}

	/** The services an account and its tool access need. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(TestMcpConfirmEveryCall.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE));
	}
}
