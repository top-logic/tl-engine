/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.RunSecurityBinding;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.ReadFilter;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.ai.demo.secdemo.SecDemoAgentReadFactory;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.ai.mcp.server.dynamic.ConfigurableResourceTemplate;
import com.top_logic.ai.mcp.server.dynamic.DynamicResource;
import com.top_logic.ai.mcp.server.dynamic.ResourceTemplateConfig;
import com.top_logic.ai.mcp.server.resources.InstanceResource;
import com.top_logic.ai.mcp.server.resources.TypeInstancesResource;
import com.top_logic.ai.vector.index.VectorReadFilter;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.model.TLObject;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * Every read path of the AI modules reads with the model access of the run, which the factory of the
 * test bed makes narrower than the rights of the account (Trac #30605).
 *
 * <p>
 * {@link SecDemoAgentReadFactory} lets a run read a ticket only with the operation
 * {@code AgentRead}. {@code Cara} reads every ticket herself, as a ticket reader, and holds
 * {@code AgentRead} only on the tickets of Beta, where she is a partner: her runs read no ticket of
 * Alpha. {@code Ben} is a member of the group {@code agentReaders}, so his runs read every ticket. Each
 * case is the pair: the same read, the same ticket, one answer for Cara and the other for Ben.
 * </p>
 *
 * <p>
 * Without {@link AgentRuntimeService}, the entry points use the shipped factory; the other
 * {@code SecDemo*} tests read that way, for example {@link SecDemoMcpEndpointTest}.
 * </p>
 */
public class SecDemoRunReadTest extends SecDemoPersonaTest {

	/** The address of the configured MCP resource of the test bed. */
	private static final String TICKETS_RESOURCE = "secdemo://tickets";

	/** The script tool of the test bed that takes a ticket as argument. */
	private static final String TICKET_TITLE_TOOL = "secdemo-reporting.ticketTitle";

	/** Precondition of every case: Cara reads the ticket of Alpha herself. */
	@Override
	protected void setUp() throws Exception {
		super.setUp();
		assertTrue("Cara reads every ticket herself, as a ticket reader.",
			ModelSecurity.forAccount(account(CARA)).canRead(ticketOf(ALPHA)));
	}

	/** R1: The MCP resource of an object answers "not found" for a ticket the run may not read. */
	public void testAnInstanceResourceReadsWithTheRun() {
		String tid = tidOf(ticketOf(ALPHA));

		String forCara = readInstance(CARA, tid);
		assertTrue("The run of Cara may not read a ticket of Alpha: " + forCara, forCara.contains("\"error\""));
		assertFalse(forCara, forCara.contains("\"attributes\""));

		String forBen = readInstance(BEN, tid);
		assertFalse("The run of Ben reads it: " + forBen, forBen.contains("\"error\""));
	}

	/** R2: The MCP listing of a type counts only the tickets the run may read. */
	public void testATypeListingReadsWithTheRun() {
		assertEquals("Precondition: the fixture seeds three tickets.", 3, tickets().size());

		String forCara = listInstances(CARA, "pm", "Ticket");
		assertTrue("Cara's run reads the ticket of Beta only: " + forCara, forCara.contains("\"totalCount\": 1"));

		String forBen = listInstances(BEN, "pm", "Ticket");
		assertTrue("Ben's run reads every ticket: " + forBen, forBen.contains("\"totalCount\": 3"));
	}

	/**
	 * R3: A configured MCP resource computes with the rights of the account, and its result is
	 * filtered with the model access of the request.
	 */
	public void testAConfiguredResourceReadsWithTheRun() throws ConfigurationException {
		assertEquals("Cara's request reads the ticket of Beta only.", 1, readTickets(CARA).size());
		assertEquals("Ben's request reads every ticket.", 3, readTickets(BEN).size());
	}

	/** R5: A hit of the vector index is filtered with the model access of the run, as in vectorIndexSearch. */
	public void testAHitOfTheVectorIndexIsFilteredWithTheRun() {
		actAs(CARA);
		TLObject alpha = ticketOf(ALPHA);
		TLObject beta = ticketOf(BETA);
		List<TLObject> candidates = List.of(alpha, beta);

		assertEquals("Outside a run, Cara reads both tickets, as before.", candidates, readableHits(candidates));

		SecurityContext run = ToolContext.forCurrentUser().security();
		try (RunSecurityBinding.Binding bound = RunSecurityBinding.bind(run)) {
			assertEquals("In her run, the ticket of Alpha is dropped.", List.of(beta), readableHits(candidates));
		}
	}

	/** R6: An object argument of a script tool is resolved with the model access of the run. */
	public void testAnObjectArgumentIsResolvedWithTheRun() {
		TLObject ticket = ticketOf(ALPHA);
		String title = (String) ticket.tValueByName("title");

		String forCara = ticketTitleAs(CARA, ticket);
		assertTrue("Cara's run is refused the ticket of Alpha: " + forCara, forCara.startsWith("Nothing was run"));
		assertFalse(forCara, forCara.contains(title));

		assertTrue("Ben's run reads it.", ticketTitleAs(BEN, ticket).contains(title));
	}

	/** Reads {@code toplogic://instance/{tid}} as the given persona, through the registered handler. */
	private static String readInstance(String login, String tid) {
		McpSchema.ReadResourceRequest request = McpSchema.ReadResourceRequest.builder("toplogic://instance/" + tid).build();
		return contentOf(McpCallerContext.withCaller(account(login),
			() -> InstanceResource.createSpecification().readHandler().apply(null, request)));
	}

	/** Reads the instances of a type as the given persona, through the registered handler. */
	private static String listInstances(String login, String module, String type) {
		String uri = "toplogic://model/modules/" + module + "/types/" + type + "/instances";
		return contentOf(McpCallerContext.withCaller(account(login),
			() -> TypeInstancesResource.createSpecification().readHandler()
				.apply(null, McpSchema.ReadResourceRequest.builder(uri).build())));
	}

	/** The contents of {@link #TICKETS_RESOURCE} as the given persona: one for each ticket. */
	private static List<McpSchema.ResourceContents> readTickets(String login) throws ConfigurationException {
		ConfigurableResourceTemplate resource = new ConfigurableResourceTemplate(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY, ticketsResource());
		McpSchema.ReadResourceResult result = McpCallerContext.withCaller(account(login),
			() -> resource.createSpecification().readHandler()
				.apply(null, McpSchema.ReadResourceRequest.builder(TICKETS_RESOURCE).build()));
		return result.contents();
	}

	/** The configuration of {@link #TICKETS_RESOURCE} in {@code secdemo.config.xml}. */
	private static ResourceTemplateConfig ticketsResource() throws ConfigurationException {
		MCPServerService.Config<?> config = (MCPServerService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(MCPServerService.class);
		for (PolymorphicConfiguration<? extends DynamicResource> resource : config.getDynamicResources()) {
			if (resource instanceof ResourceTemplateConfig template
				&& TICKETS_RESOURCE.equals(template.getUriTemplate())) {
				return template;
			}
		}
		throw new AssertionError("No MCP resource '" + TICKETS_RESOURCE + "' in 'secdemo.config.xml'.");
	}

	/** The given objects whose hits {@code vectorIndexSearch} keeps on the current thread. */
	private static List<TLObject> readableHits(List<TLObject> objects) {
		ReadFilter readFilter = ReadFilter.forSecurity(RunSecurityBinding.modelSecurity());
		List<TLObject> result = new ArrayList<>();
		for (VectorReadFilter.Hit hit : VectorReadFilter.readable(
			objects.stream().map(SecDemoVectorIndexTest::hitFor).toList(), readFilter, 10).hits()) {
			result.add(hit.source());
		}
		return result;
	}

	/** Calls {@link #TICKET_TITLE_TOOL} in a run of the given persona, as {@code aiCallTool} does. */
	private static String ticketTitleAs(String login, TLObject ticket) {
		actAs(account(login));
		return ToolExecutions.execute(tool(TICKET_TITLE_TOOL), Map.of("ticket", tidOf(ticket)),
			ToolContext.forCurrentUser()).text();
	}

	/** The text of the single content item of a resource result. */
	private static String contentOf(McpSchema.ReadResourceResult result) {
		assertEquals("A resource read answers with exactly one content item.", 1, result.contents().size());
		return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
	}

	private static String tidOf(TLObject object) {
		return object.tId().asString();
	}

	/**
	 * Creates the test suite, with the factory of the test bed.
	 */
	public static Test suite() {
		return suite(SecDemoRunReadTest.class, AgentRuntimeService.Module.INSTANCE);
	}
}
