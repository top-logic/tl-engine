/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;

import com.top_logic.ai.core.agent.AgentSource;
import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpPublication;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.ai.mcp.server.skills.ExposedSkill;
import com.top_logic.ai.mcp.server.skills.McpSkillExposure;
import com.top_logic.ai.mcp.server.tools.ExposedTool;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;

import io.modelcontextprotocol.modern.McpException;
import io.modelcontextprotocol.modern.McpSchema;
import io.modelcontextprotocol.modern.client.McpSyncClient;

/**
 * The skills the MCP endpoint publishes, as a client of each protocol revision sees them.
 *
 * <p>
 * The skills come from {@link McpSkillExposure} with a {@link McpSkillExposure.SkillLookup} over a
 * map, so that a test can change a skill while the servers run. The lookup of the running
 * application, {@link McpSkillExposure#DEPLOYED}, is exercised with real accounts in
 * {@code tl-ai-demo}'s {@code SecDemoMcpSkillsTest}.
 * </p>
 */
public class TestMcpSkills extends TestCase {

	private static final String INSTRUCTIONS = "Use list_things to see what there is.";

	private static final String LIST_TOOL = "demo.listThings";

	private static final String DELETE_TOOL = "demo.deleteThing";

	private static final String LIST_TOOL_NAME = "list_things";

	private static final String LISTING_SKILL = "TL_listingThings";

	private static final String LISTING_NAME = "tl-listing-things";

	private static final String LISTING_URI = "skill://" + LISTING_NAME + "/SKILL.md";

	private static final String LISTING_DESCRIPTION = "Lists \"things\" \\ all of them.\nUse it first.";

	private static final String LISTING_CONTENT = "Call listThings, then pick one.";

	private static final String DELETING_SKILL = "TL_deletingThings";

	private static final String DELETING_URI = "skill://tl-deleting-things/SKILL.md";

	private static final int INVALID_PARAMS = -32602;

	private final Map<String, SkillDefinition> _skills = new ConcurrentHashMap<>();

	private List<McpExposure.Published> _published;

	private McpTestEndpoint _endpoint;

	/**
	 * The service's configuration is polymorphic, so creating one needs the type index.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(new TestSuite(TestMcpSkills.class));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();

		MCPServerService.Config<?> config = TypedConfiguration.newConfigItem(MCPServerService.Config.class);
		set(config, MCPServerService.Config.INSTRUCTIONS, INSTRUCTIONS);

		ExposedTool listThings = TypedConfiguration.newConfigItem(ExposedTool.class);
		listThings.setTool(LIST_TOOL);
		listThings.setName(LIST_TOOL_NAME);
		Map<String, Tool> registry = new LinkedHashMap<>();
		registry.put(LIST_TOOL, new TestMcpServerProtocol.StubTool("listThings", ToolMode.READ));
		registry.put(DELETE_TOOL, new TestMcpServerProtocol.StubTool("deleteThing", ToolMode.DATA_WRITE));
		_published = McpExposure.resolve(List.of(listThings), registry, name -> ToolGroups.DATA_READ);

		_skills.put(LISTING_SKILL, skill(LISTING_SKILL, LISTING_DESCRIPTION, LISTING_CONTENT, LIST_TOOL));
		_skills.put(DELETING_SKILL, skill(DELETING_SKILL, "Deletes things.", "Call deleteThing.", DELETE_TOOL));

		McpPublication publication = new McpPublication().setInstructions(MCPServerService.instructions(config));
		MCPServerService.publishTools(publication, _published);
		publication.setSkills(McpSkillExposure.resolve(
			List.of(exposed(LISTING_SKILL), exposed(DELETING_SKILL)), _published, lookup()));

		_endpoint = McpTestEndpoint.start(config, publication);
	}

	@Override
	protected void tearDown() throws Exception {
		try {
			_endpoint.close();
		} finally {
			super.tearDown();
		}
	}

	/** {@code server/discover} announces the Skills extension beside the resources it needs. */
	public void testDiscoverAnnouncesTheSkillsExtension() {
		McpSchema.ServerCapabilities capabilities = _endpoint.withClient(null, McpSyncClient::discover).capabilities();

		assertNotNull("Skill files are resources.", capabilities.resources());
		assertNotNull(capabilities.extensions());
		assertEquals("No directory read is offered.", Map.of(), capabilities.extensions().get(McpSkillsFeature.EXTENSION_ID));
	}

	/**
	 * {@code skills/list} has an entry for every offered skill: the URI of its file, the front matter
	 * of the file, and a manifest whose digest and size describe the bytes {@code resources/read}
	 * serves.
	 */
	public void testSkillsList() throws Exception {
		Map<String, Object> result = result(_endpoint.statelessRequest(McpSkillsFeature.METHOD_LIST, Map.of()));

		assertEquals(McpSchema.ResultType.COMPLETE, result.get(McpSkillsFeature.RESULT_TYPE));
		assertNotNull("Caching hints are required.", result.get(McpSkillsFeature.TTL_MS));
		assertEquals("private", result.get(McpSkillsFeature.CACHE_SCOPE));

		List<Map<String, Object>> skills = asList(result.get(McpSkillsFeature.SKILLS));
		assertEquals("The skill whose tool is not published is not listed.", 1, skills.size());
		assertListingEntry(skills.get(0));
	}

	/** {@code skills/get} answers the entry of a skill by the URI of its file. */
	public void testSkillsGet() throws Exception {
		Map<String, Object> result = result(_endpoint.statelessRequest(McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, LISTING_URI)));

		assertEquals(McpSchema.ResultType.COMPLETE, result.get(McpSkillsFeature.RESULT_TYPE));
		assertNotNull(result.get(McpSkillsFeature.TTL_MS));
		assertNotNull(result.get(McpSkillsFeature.CACHE_SCOPE));
		assertListingEntry(asMap(result.get(McpSkillsFeature.SKILL)));
	}

	/** An unknown skill is answered with an invalid-params error. */
	public void testSkillsGetOfAnUnknownSkill() throws Exception {
		assertEquals(INVALID_PARAMS, errorCode(_endpoint.statelessRequest(McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, "skill://nothing/SKILL.md"))));
		assertEquals(INVALID_PARAMS, errorCode(_endpoint.statelessRequest(McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, "test://things/alpha"))));
	}

	/**
	 * The file of a skill is read with {@code resources/read} on both transports, with the same
	 * content: front matter, the skill's content and its tools under the names a client calls.
	 */
	public void testTheSkillFileIsReadOnBothTransports() {
		McpSchema.TextResourceContents stateless = (McpSchema.TextResourceContents) _endpoint
			.withClient(null, client -> client.resource(LISTING_URI).read()).contents().get(0);
		assertEquals(McpSkill.MIME_TYPE, stateless.mimeType());

		String text = stateless.text();
		assertTrue(text, text.startsWith("---\nname: " + LISTING_NAME + "\n"
			+ "description: \"Lists \\\"things\\\" \\\\ all of them.\\nUse it first.\"\n---\n\n"));
		assertTrue(text, text.contains(LISTING_CONTENT));
		assertTrue(text, text.contains(McpSkillExposure.TOOLS_HEADING));
		assertTrue(text, text.contains("- `listThings` (`" + LIST_TOOL + "`): call `" + LIST_TOOL_NAME + "`"));

		try (io.modelcontextprotocol.client.McpSyncClient client = _endpoint.sessionClient()) {
			client.initialize();
			io.modelcontextprotocol.spec.McpSchema.TextResourceContents session =
				(io.modelcontextprotocol.spec.McpSchema.TextResourceContents) client
					.readResource(new io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest(LISTING_URI))
					.contents().get(0);
			assertEquals(McpSkill.MIME_TYPE, session.mimeType());
			assertEquals(text, session.text());
		}
	}

	/** {@code resources/list} lists the file of every offered skill on both transports. */
	public void testResourcesListListsTheSkillFiles() {
		List<String> stateless = new ArrayList<>();
		for (McpSchema.Resource resource : _endpoint.withClient(null, client -> client.resources().list()).resources()) {
			stateless.add(resource.uri());
		}
		assertEquals(List.of(LISTING_URI), stateless);

		try (io.modelcontextprotocol.client.McpSyncClient client = _endpoint.sessionClient()) {
			client.initialize();
			List<io.modelcontextprotocol.spec.McpSchema.Resource> session = client.listResources().resources();
			assertEquals(1, session.size());
			assertEquals(LISTING_URI, session.get(0).uri());
			assertEquals(LISTING_NAME, session.get(0).name());
			assertEquals(McpSkill.MIME_TYPE, session.get(0).mimeType());
		}
	}

	/**
	 * A skill that uses a tool the endpoint does not publish is absent everywhere: neither listed nor
	 * readable on any transport.
	 */
	public void testASkillUsingAnUnpublishedToolIsAbsent() throws Exception {
		assertEquals(INVALID_PARAMS, errorCode(_endpoint.statelessRequest(McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, DELETING_URI))));

		McpException error = expectMcpError(() -> _endpoint.withClient(null, client -> client.resource(DELETING_URI).read()));
		assertTrue(error.getMessage(), error.getMessage().contains("Unknown resource"));

		try (io.modelcontextprotocol.client.McpSyncClient client = _endpoint.sessionClient()) {
			client.initialize();
			try {
				client.readResource(new io.modelcontextprotocol.spec.McpSchema.ReadResourceRequest(DELETING_URI));
				fail("A skill that is not offered cannot be read.");
			} catch (RuntimeException ex) {
				// Expected: the session server knows no such resource.
			}
		}

		assertFalse(_endpoint.withClient(null, McpSyncClient::discover).instructions().contains(DELETING_URI));
	}

	/**
	 * The instructions name every offered skill with the URI of its file and its description, after
	 * the configured instructions, on both transports.
	 */
	public void testTheInstructionsNameTheSkills() {
		String instructions = _endpoint.withClient(null, McpSyncClient::discover).instructions();

		assertTrue(instructions, instructions.startsWith(INSTRUCTIONS + "\n\n"));
		assertTrue(instructions, instructions.contains("resources/read"));
		assertTrue(instructions, instructions.contains(
			"- " + LISTING_URI + ": " + LISTING_DESCRIPTION.replace('\n', ' ')));

		try (io.modelcontextprotocol.client.McpSyncClient client = _endpoint.sessionClient()) {
			assertEquals(instructions, client.initialize().instructions());
		}
	}

	/** A skill is resolved for every request, so a change is served without a restart. */
	public void testAChangedSkillIsServedWithoutRestart() throws Exception {
		String changedContent = "Call listThings twice.";
		_skills.put(LISTING_SKILL, skill(LISTING_SKILL, "Lists things.", changedContent, LIST_TOOL));

		Map<String, Object> entry = asMap(result(_endpoint.statelessRequest(McpSkillsFeature.METHOD_GET,
			Map.of(McpSkillsFeature.URI, LISTING_URI))).get(McpSkillsFeature.SKILL));
		assertEquals("Lists things.", asMap(entry.get(McpSkillsFeature.FRONTMATTER)).get(McpSkill.FRONTMATTER_DESCRIPTION));
		String text = assertManifestMatches(entry);
		assertTrue(text, text.contains(changedContent));

		// The skill now needs a tool the endpoint does not publish: it is withdrawn.
		_skills.put(LISTING_SKILL, skill(LISTING_SKILL, "Lists things.", changedContent, LIST_TOOL, DELETE_TOOL));
		Map<String, Object> list = result(_endpoint.statelessRequest(McpSkillsFeature.METHOD_LIST, Map.of()));
		assertEquals(List.of(), list.get(McpSkillsFeature.SKILLS));
	}

	/** A skill the application does not have stops the start of the endpoint. */
	public void testAnUnknownSkillIsAConfigurationError() {
		try {
			McpSkillExposure.resolve(List.of(exposed("TL_missing")), _published, lookup());
			fail("An unknown skill must be refused.");
		} catch (IllegalArgumentException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains("TL_missing"));
		}
	}

	private void assertListingEntry(Map<String, Object> entry) throws Exception {
		assertEquals(LISTING_URI, entry.get(McpSkillsFeature.URI));
		Map<String, Object> frontmatter = new LinkedHashMap<>();
		frontmatter.put(McpSkill.FRONTMATTER_NAME, LISTING_NAME);
		frontmatter.put(McpSkill.FRONTMATTER_DESCRIPTION, LISTING_DESCRIPTION);
		assertEquals(frontmatter, entry.get(McpSkillsFeature.FRONTMATTER));
		assertManifestMatches(entry);
	}

	/**
	 * Checks that the manifest of the given entry is its file alone, with the digest and size of the
	 * bytes served.
	 *
	 * @return The served text.
	 */
	private String assertManifestMatches(Map<String, Object> entry) throws Exception {
		String uri = (String) entry.get(McpSkillsFeature.URI);
		List<Map<String, Object>> files = asList(entry.get(McpSkillsFeature.RESOURCES));
		assertEquals(1, files.size());
		Map<String, Object> file = files.get(0);
		assertEquals(uri, file.get(McpSkillsFeature.URI));

		String text = ((McpSchema.TextResourceContents) _endpoint
			.withClient(null, client -> client.resource(uri).read()).contents().get(0)).text();
		byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
		assertEquals(bytes.length, ((Number) file.get(McpSkillsFeature.SIZE)).intValue());
		assertEquals("sha256:" + HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)),
			file.get(McpSkillsFeature.DIGEST));
		return text;
	}

	private McpSkillExposure.SkillLookup lookup() {
		return new McpSkillExposure.SkillLookup() {
			@Override
			public SkillDefinition configured(String name) {
				return _skills.get(name);
			}

			@Override
			public SkillDefinition find(McpCaller caller, String name) {
				return _skills.get(name);
			}
		};
	}

	private static SkillDefinition skill(String name, String description, String content, String... tools) {
		return new SkillDefinition(name, description, content, List.of(tools), AgentSource.CONFIG);
	}

	private static ExposedSkill exposed(String skill) {
		ExposedSkill entry = TypedConfiguration.newConfigItem(ExposedSkill.class);
		entry.setSkill(skill);
		return entry;
	}

	private static Map<String, Object> result(Map<String, Object> response) {
		assertNull(String.valueOf(response.get(McpTestEndpoint.ERROR_FIELD)), response.get(McpTestEndpoint.ERROR_FIELD));
		return asMap(response.get(McpTestEndpoint.RESULT_FIELD));
	}

	private static int errorCode(Map<String, Object> response) {
		Map<String, Object> error = asMap(response.get(McpTestEndpoint.ERROR_FIELD));
		assertNotNull("An error is expected: " + response, error);
		return ((Number) error.get(McpTestEndpoint.CODE_FIELD)).intValue();
	}

	private static McpException expectMcpError(Runnable call) {
		try {
			call.run();
		} catch (RuntimeException ex) {
			for (Throwable current = ex; current != null; current = current.getCause()) {
				if (current instanceof McpException error) {
					return error;
				}
			}
			throw ex;
		}
		throw new AssertionError("The call must fail.");
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> asMap(Object value) {
		return (Map<String, Object>) value;
	}

	@SuppressWarnings("unchecked")
	private static List<Map<String, Object>> asList(Object value) {
		return (List<Map<String, Object>>) value;
	}

	private static void set(ConfigurationItem config, String property, Object value) {
		config.update(config.descriptor().getProperty(property), value);
	}
}
