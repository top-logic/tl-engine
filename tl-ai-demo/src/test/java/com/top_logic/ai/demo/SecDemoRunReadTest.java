/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import junit.framework.Test;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.SecurityContext;
import com.top_logic.ai.core.agent.ToolContext;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.security.RunPrincipal;
import com.top_logic.ai.core.security.SecurityContextFactory;
import com.top_logic.ai.core.tools.ToolExecutions;
import com.top_logic.ai.demo.secdemo.SecDemoAgentReadFactory;
import com.top_logic.ai.index.AiIndexConfig;
import com.top_logic.ai.index.AiIndexService;
import com.top_logic.ai.index.script.AiIndexScriptFunctions;
import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.ai.mcp.server.dynamic.ConfigurableResourceTemplate;
import com.top_logic.ai.mcp.server.dynamic.DynamicResource;
import com.top_logic.ai.mcp.server.dynamic.ResourceTemplateConfig;
import com.top_logic.ai.mcp.server.resources.InstanceResource;
import com.top_logic.ai.mcp.server.resources.TypeInstancesResource;
import com.top_logic.ai.mcp.server.tools.ExposedTool;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.ai.mcp.server.tools.McpToolAdapter;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ModuleException;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.convert.FormatConverterFactory;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.util.model.ModelService;

import io.modelcontextprotocol.spec.McpSchema;

/**
 * The read paths of the AI modules read with the model access of the run, which the factory of the
 * test bed makes narrower than the rights of the account (Trac #30605).
 *
 * <p>
 * {@link SecDemoAgentReadFactory} lets a run read a ticket only with the operation
 * {@code AgentRead}. {@code Cara} reads every ticket herself, as a ticket reader, and holds
 * {@code AgentRead} only on the tickets of Beta, where she is a partner: her runs read no ticket of
 * Alpha. {@code Ben} is a member of the group {@code agentReaders}, so his runs read every ticket. Each
 * case is the pair: the same read, the same ticket, one answer for Cara and the other for Ben, or the
 * same read of Cara in a run and outside a run.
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

	/** The script tool of the test bed that calls {@code aiIndexSearch}. */
	private static final String SEARCH_TOOL = "secdemo-reporting.searchTickets";

	/** The script tool of the test bed that calls {@code aiIndexSimilar}. */
	private static final String SIMILAR_TOOL = "secdemo-reporting.similarTickets";

	/** The title of the seeded ticket of Alpha that the searches look for. */
	private static final String ALPHA_RELEASE = "Alpha: cut the release branch";

	/** The title of a ticket of Beta that a search test creates beside {@link #ALPHA_RELEASE}. */
	private static final String BETA_RELEASE = "Beta: cut the release branch";

	/** How the representation of {@link #RELATED_TICKETS} starts each reference. */
	private static final String RELATED = "Related: ";

	/** An agent representation of a ticket that refers to each related ticket with {@code agentRef}. */
	private static final String RELATED_TICKETS =
		"t -> $t.get(`pm:Ticket#related`).map(r -> \"" + RELATED + "\" + agentRef($r))";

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

	/**
	 * A factory that refuses a request gives the same answer for an object that exists and for one
	 * that does not, so that the refusal tells no identifier.
	 */
	public void testARefusingFactoryTellsNoIdentifier() throws Exception {
		String existing = tidOf(ticketOf(BETA));
		String missing = existing.replaceAll(":.*$", ":99999999");

		withFactory(RefusingFactory.class, () -> {
			String forExisting = readInstance(CARA, existing);
			assertTrue("The factory refuses: " + forExisting, forExisting.contains(RefusingFactory.MESSAGE));
			assertEquals(forExisting, readInstance(CARA, missing));
		});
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

	/**
	 * R4: {@code aiIndexSearch} and {@code aiIndexSimilar} in the script tools of the test bed find
	 * only what the run may read; outside a run, what the account may read.
	 */
	public void testTheAiIndexSearchesWithTheRun() throws Exception {
		List<TLObject> seeded = tickets();
		TLObject betaRelease = createTicket(BETA, BETA_RELEASE);
		try {
			withAiIndex(() -> {
				String searchForCara = callAs(CARA, SEARCH_TOOL, Map.of("query", "release branch"));
				assertTrue(searchForCara, searchForCara.contains(BETA_RELEASE));
				assertFalse("Cara's run finds no ticket of Alpha: " + searchForCara,
					searchForCara.contains(ALPHA_RELEASE));
				assertTrue("Ben's run finds it.",
					callAs(BEN, SEARCH_TOOL, Map.of("query", "release branch")).contains(ALPHA_RELEASE));

				String similarForCara = callAs(CARA, SIMILAR_TOOL, Map.of("ticket", tidOf(betaRelease)));
				assertFalse("Cara's run finds no ticket of Alpha: " + similarForCara,
					similarForCara.contains(ALPHA_RELEASE));
				assertTrue("Ben's run finds it.",
					callAs(BEN, SIMILAR_TOOL, Map.of("ticket", tidOf(betaRelease))).contains(ALPHA_RELEASE));

				actAs(CARA);
				TLObject alphaRelease = ticketTitled(ALPHA_RELEASE);
				assertTrue("Outside a run, Cara finds it, as before.",
					AiIndexScriptFunctions.search("release branch", null).contains(alphaRelease));
				assertTrue("Outside a run, Cara finds it, as before.",
					AiIndexScriptFunctions.similar(betaRelease, null).contains(alphaRelease));
			});
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * R6: An object argument of a script tool is resolved with the model access of the run.
	 *
	 * <p>
	 * Checks the factory of the test bed end to end. A script tool binds the rights of its run for
	 * its arguments itself, so this held before Trac #30605 too; the fallback in a run that binds no
	 * rights is tested in {@code TestAgentObjectFormat}.
	 * </p>
	 */
	public void testAnObjectArgumentIsResolvedWithTheRun() {
		TLObject ticket = ticketOf(ALPHA);
		String title = (String) ticket.tValueByName("title");

		String forCara = callAs(CARA, TICKET_TITLE_TOOL, Map.of("ticket", tidOf(ticket)));
		assertTrue("Cara's run is refused the ticket of Alpha: " + forCara, forCara.startsWith("Nothing was run"));
		assertFalse(forCara, forCara.contains(title));

		assertTrue("Ben's run reads it.", callAs(BEN, TICKET_TITLE_TOOL, Map.of("ticket", tidOf(ticket))).contains(title));
	}

	/**
	 * R8: TL-Script in an MCP resource reads with the run of the request, as in a tool call of the
	 * request: the agent representation of a ticket masks with {@code agentRef} a related ticket that
	 * the run may not read, although the account may read it.
	 */
	public void testTheRepresentationInAnMcpResourceReadsWithTheRun() throws ConfigurationException {
		TLObject beta = ticketOf(BETA);
		TLObject alpha = ticketOf(ALPHA);
		String alphaId = tidOf(alpha);
		List<TLObject> related = related(beta);
		setRelated(beta, List.of(alpha));
		try {
			withAgentRepresentation("pm:Ticket", RELATED_TICKETS, RELATED_TICKETS, () -> {
				String tool = callOverMcp(CARA, GET_TOOL, Map.of("tids", List.of(tidOf(beta))));
				assertTrue("The tool describes the ticket by its representation: " + tool, tool.contains(RELATED));
				assertFalse("The run of Cara may not read the ticket of Alpha: " + tool, tool.contains(alphaId));

				String instance = readInstance(CARA, tidOf(beta));
				assertTrue("The resource describes the ticket by its representation: " + instance,
					instance.contains(RELATED));
				assertFalse("The resource masks the ticket of Alpha, as the tool does: " + instance,
					instance.contains(alphaId));

				String listing = listInstances(CARA, "pm", "Ticket");
				assertTrue("The listing has the brief representation: " + listing, listing.contains(RELATED));
				assertFalse("The listing masks the ticket of Alpha, as the tool does: " + listing,
					listing.contains(alphaId));

				assertTrue("The run of Ben reads it.", readInstance(BEN, tidOf(beta)).contains(alphaId));
			});
		} finally {
			setRelated(beta, related);
		}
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

	/** Calls the given tool in a run of the given persona, as {@code aiCallTool} does. */
	private static String callAs(String login, String toolName, Map<String, Object> arguments) {
		actAs(account(login));
		return ToolExecutions.execute(tool(toolName), arguments, ToolContext.forCurrentUser()).text();
	}

	/**
	 * Calls the given tool as the given persona with a credential that names no tool groups, through
	 * the MCP tool handler.
	 */
	private static String callOverMcp(String login, String toolName, Map<String, Object> arguments) {
		ExposedTool entry = TypedConfiguration.newConfigItem(ExposedTool.class);
		entry.setTool(toolName);
		List<McpExposure.Published> published = McpExposure.resolve(List.of(entry));
		assertEquals("The live registry publishes " + toolName, 1, published.size());
		// What the authentication filter binds for a request: the account, also as the person of the
		// context of the thread.
		actAs(account(login));
		McpSchema.CallToolResult result = McpCallerContext.withCaller(account(login),
			() -> McpToolAdapter.adapt(published.get(0)).callHandler().apply(null,
				McpSchema.CallToolRequest.builder(toolName).arguments(new HashMap<>(arguments)).build()));
		return ((McpSchema.TextContent) result.content().get(0)).text();
	}

	@SuppressWarnings("unchecked")
	private static List<TLObject> related(TLObject ticket) {
		return new ArrayList<>((java.util.Collection<TLObject>) ticket.tValueByName("related"));
	}

	/** Sets the related tickets of the given ticket, committed. */
	private static void setRelated(TLObject ticket, List<TLObject> related) {
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			ticket.tUpdateByName("related", related);
			tx.commit();
		}
	}

	/** A new ticket of the given title in the project of the given name, committed. */
	private static TLObject createTicket(String projectName, String title) {
		TLObject project = project(projectName);
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		try (Transaction tx = kb.beginTransaction()) {
			TLObject ticket = ModelService.getInstance().getFactory()
				.createObject((TLClass) TLModelUtil.findType("pm:Ticket"), null);
			ticket.tUpdateByName("title", title);
			List<TLObject> tickets = new ArrayList<>(tickets(project));
			tickets.add(ticket);
			project.tUpdateByName("tickets", tickets);
			tx.commit();
			return ticket;
		}
	}

	@SuppressWarnings("unchecked")
	private static List<TLObject> tickets(TLObject project) {
		return new ArrayList<>((java.util.Collection<TLObject>) project.tValueByName("tickets"));
	}

	/** The ticket of the given title, asserted to exist. */
	private static TLObject ticketTitled(String title) {
		for (TLObject ticket : tickets()) {
			if (title.equals(ticket.tValueByName("title"))) {
				return ticket;
			}
		}
		throw new AssertionError("No ticket '" + title + "'.");
	}

	/**
	 * Runs the given test with an AI index of its own: in a new directory, of words only, holding
	 * every commit so far.
	 */
	private static void withAiIndex(ThrowingRunnable test) throws Exception {
		AiIndexService.Config<?> config = (AiIndexService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(AiIndexService.class);
		Path dir = Files.createTempDirectory("secdemo-ai-index");
		try (Changed location = change(config, AiIndexConfig.LOCATION, dir.toString());
				Changed embedder = change(config, AiIndexConfig.EMBEDDER, null);
				Started service = start(AiIndexService.Module.INSTANCE)) {
			long last = PersistencyLayer.getKnowledgeBase().getHistoryManager().getLastRevision();
			assertTrue("The index catches up.", AiIndexService.getInstance().index().awaitRevision(last, 60_000));
			test.run();
		} finally {
			deleteRecursively(dir);
		}
	}

	/**
	 * Runs the given test while {@link AgentRuntimeService} builds the contexts of runs with a factory
	 * of the given class.
	 */
	private static void withFactory(Class<? extends SecurityContextFactory> factory, ThrowingRunnable test)
			throws Exception {
		AgentRuntimeService.Config<?> config = (AgentRuntimeService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(AgentRuntimeService.class);
		try (Changed securityContext = change(config, AgentRuntimeService.Config.SECURITY_CONTEXT,
			TypedConfiguration.createConfigItemForImplementationClass(factory))) {
			ModuleUtil.INSTANCE.restart(AgentRuntimeService.Module.INSTANCE, null);
			try {
				test.run();
			} finally {
				securityContext.close();
				ModuleUtil.INSTANCE.restart(AgentRuntimeService.Module.INSTANCE, null);
			}
		}
	}

	/** Sets a property of a service configuration until the handle is closed. */
	private static Changed change(ConfigurationItem config, String property, Object value) {
		PropertyDescriptor descriptor = config.descriptor().getProperty(property);
		Object before = config.value(descriptor);
		config.update(descriptor, value);
		return new Changed(config, descriptor, before);
	}

	/** Starts a service until the handle is closed. */
	private static Started start(BasicRuntimeModule<?> module) throws ModuleException {
		ModuleUtil.INSTANCE.startUp(module);
		return () -> ModuleUtil.INSTANCE.shutDown(module);
	}

	private static void deleteRecursively(Path dir) throws IOException {
		try (Stream<Path> paths = Files.walk(dir)) {
			for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(path);
			}
		}
	}

	/** The text of the single content item of a resource result. */
	private static String contentOf(McpSchema.ReadResourceResult result) {
		assertEquals("A resource read answers with exactly one content item.", 1, result.contents().size());
		return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
	}

	private static String tidOf(TLObject object) {
		return object.tId().asString();
	}

	/** A property set until {@link #close()}, which sets it back. */
	private static final class Changed implements AutoCloseable {

		private final ConfigurationItem _config;

		private final PropertyDescriptor _property;

		private final Object _before;

		private boolean _closed;

		Changed(ConfigurationItem config, PropertyDescriptor property, Object before) {
			_config = config;
			_property = property;
			_before = before;
		}

		@Override
		public void close() {
			if (!_closed) {
				_closed = true;
				_config.update(_property, _before);
			}
		}
	}

	/** A started service, shut down by {@link #close()}. */
	private interface Started extends AutoCloseable {
		@Override
		void close();
	}

	/** A test body. */
	private interface ThrowingRunnable {
		void run() throws Exception;
	}

	/** A factory that refuses every run, as an application may do for reasons of its own. */
	public static final class RefusingFactory implements SecurityContextFactory {

		/** What the refusal says. */
		static final String MESSAGE = "No run for this account at this time.";

		@Override
		public SecurityContext createSecurityContext(RunPrincipal run) {
			throw new IllegalStateException(MESSAGE);
		}
	}

	/**
	 * Creates the test suite, with the factory of the test bed, and the text extraction the AI index
	 * needs, which the test starts and stops itself.
	 */
	public static Test suite() {
		return suite(SecDemoRunReadTest.class, AgentRuntimeService.Module.INSTANCE,
			FormatConverterFactory.Module.INSTANCE);
	}
}
