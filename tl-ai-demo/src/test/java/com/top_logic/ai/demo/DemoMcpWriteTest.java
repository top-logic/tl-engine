/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.InputStream;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;

import junit.framework.Test;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAccessPolicy.BackgroundAllowlist;
import com.top_logic.ai.core.security.ToolAccessPolicy.Baseline;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.mcp.server.authentication.McpCallerContext;
import com.top_logic.ai.mcp.server.tools.ExposedTool;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.ai.mcp.server.tools.McpToolAdapter;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Writing over the MCP endpoint under the tool access policy of the demo's regular configuration.
 *
 * <p>
 * The tests of this module boot with the security test bed ({@code secdemo.config.xml}), whose
 * policy replaces the demo's own baseline and background allowlist and withholds {@code data.write}
 * from unattended runs. This test puts the policy of the regular configuration in place for its
 * duration: the {@code <baseline>} and {@code <background-allowlist>} as
 * {@code WEB-INF/conf/tl-ai-demo.conf.config.xml} declares them, and no role entries, because the
 * demo grants no roles of its own. It restarts {@link AiToolAccessService} with that policy and
 * restores the test bed's afterwards.
 * </p>
 *
 * <p>
 * What it shows: an account that holds no tool access role calls {@code change_data} over the MCP
 * tool adapter, with a token for "Execute TL-Script" and "Change data", without a dry run, and the
 * object is in the database. The
 * account's model access rights still come from the test bed, which is where the right to create a
 * {@code pm:Ticket} is granted.
 * </p>
 */
public class DemoMcpWriteTest extends SecDemoPersonaTest {

	/** The demo's regular configuration file that declares its tool access policy. */
	private static final String DEMO_CONFIG = "/WEB-INF/conf/tl-ai-demo.conf.config.xml";

	/** The name the demo publishes {@link #SCRIPT_TOOL} under. */
	private static final String CHANGE_DATA = "change_data";

	/** The argument of {@link #SCRIPT_TOOL} that holds the script. */
	private static final String SCRIPT_ARGUMENT = "script";

	private AutoCloseable _regularPolicy;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_regularPolicy = useRegularPolicy();
	}

	@Override
	protected void tearDown() throws Exception {
		_regularPolicy.close();
		super.tearDown();
	}

	/**
	 * Restarts {@link AiToolAccessService} with the tool access policy of the demo's regular
	 * configuration (see {@link #regularPolicy()}) in place of the test bed's.
	 *
	 * @return What restores the policy in effect before, when closed, and restarts the service with
	 *         it.
	 */
	static AutoCloseable useRegularPolicy() throws Exception {
		ToolAccessPolicy live = AiToolAccessService.savedPolicy();
		Map<String, RoleAccess> toolAccess = new LinkedHashMap<>(live.getToolAccess());
		Baseline baseline = copy(live.getBaseline());
		BackgroundAllowlist allowlist = copy(live.getBackgroundAllowlist());

		ToolAccessPolicy regular = regularPolicy();
		live.getToolAccess().clear();
		live.setBaseline(copy(regular.getBaseline()));
		live.setBackgroundAllowlist(copy(regular.getBackgroundAllowlist()));
		ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);

		return () -> {
			ToolAccessPolicy current = AiToolAccessService.savedPolicy();
			current.getToolAccess().clear();
			current.getToolAccess().putAll(toolAccess);
			current.setBaseline(baseline);
			current.setBackgroundAllowlist(allowlist);
			ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);
		};
	}

	/**
	 * An account without any tool access role creates an object with {@code change_data} over MCP.
	 */
	public void testAnAccountWithoutToolRolesChangesDataOverMcp() {
		assertTrue("Precondition: the regular policy names no role.",
			AiToolAccessService.policy().getToolAccess().isEmpty());

		List<TLObject> seeded = tickets();
		try {
			McpSchema.CallToolResult result = callChangeData(ANNA, CREATE_TICKET);

			assertFalse("The change must be made, not refused: " + text(result),
				Boolean.TRUE.equals(result.isError()));
			assertEquals("The created ticket is in the database: " + text(result),
				seeded.size() + 1, tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	private static McpSchema.CallToolResult callChangeData(String login, String script) {
		return callChangeData(account(login), script);
	}

	/**
	 * Calls {@link #SCRIPT_TOOL} as published to MCP under the name {@link #CHANGE_DATA}, as the
	 * given account, the way the MCP endpoint does for an authenticated request.
	 */
	static McpSchema.CallToolResult callChangeData(Person account, String script) {
		ExposedTool entry = TypedConfiguration.newConfigItem(ExposedTool.class);
		entry.setTool(SCRIPT_TOOL);
		entry.setName(CHANGE_DATA);
		List<McpExposure.Published> published = McpExposure.resolve(List.of(entry));
		assertEquals("The live registry publishes " + SCRIPT_TOOL, 1, published.size());
		McpServerFeatures.SyncToolSpecification specification = McpToolAdapter.adapt(published.get(0));

		Map<String, Object> arguments = new HashMap<>();
		arguments.put(SCRIPT_ARGUMENT, script);
		// What the authentication filter binds for a request: the account itself with the tool
		// groups of its token, and the account as the person of the thread's context.
		actAs(account);
		return McpCallerContext.withCaller(account, Set.of(ToolGroups.SCRIPT, ToolGroups.DATA_WRITE),
			() -> specification.callHandler().apply(null,
				McpSchema.CallToolRequest.builder(CHANGE_DATA).arguments(arguments).build()));
	}

	/**
	 * The tool access policy as the demo's regular configuration file declares it, on top of the
	 * service declaration of {@code tl-ai-core}.
	 *
	 * <p>
	 * Only the {@link AiToolAccessService} element of the file is read: its other service entries
	 * extend declarations of other modules and cannot be read on their own.
	 * </p>
	 */
	private static ToolAccessPolicy regularPolicy() throws Exception {
		String base = application("<config service-class=\"" + AiToolAccessService.class.getName() + "\">"
			+ "<instance class=\"" + AiToolAccessService.class.getName() + "\"/></config>");
		String demo = application(policyElement());
		ConfigurationReader reader = new ConfigurationReader(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap("application",
				TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class)));
		reader.setSources(new ArrayList<>(List.of(CharacterContents.newContent(base),
			CharacterContents.newContent(demo))));
		ApplicationConfig.Config application = (ApplicationConfig.Config) reader.read();
		return (ToolAccessPolicy) application.getServices().get(AiToolAccessService.class).getInstance();
	}

	/** The {@link AiToolAccessService} element of {@link #DEMO_CONFIG}, as XML text. */
	private static String policyElement() throws Exception {
		Document document;
		try (InputStream in = FileManager.getInstance().getData(DEMO_CONFIG).getStream()) {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setNamespaceAware(true);
			document = factory.newDocumentBuilder().parse(in);
		}
		NodeList configs = document.getElementsByTagName("config");
		for (int n = 0; n < configs.getLength(); n++) {
			Element config = (Element) configs.item(n);
			if (AiToolAccessService.class.getName().equals(config.getAttribute("service-class"))) {
				StringWriter out = new StringWriter();
				Transformer transformer = TransformerFactory.newInstance().newTransformer();
				transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
				transformer.transform(new DOMSource(config), new StreamResult(out));
				return out.toString();
			}
		}
		throw new AssertionError(DEMO_CONFIG + " declares no " + AiToolAccessService.class.getName() + ".");
	}

	private static String application(String services) {
		return "<application xmlns:config=\"http://www.top-logic.com/ns/config/6.0\"><services>" + services
			+ "</services></application>";
	}

	private static <T extends ConfigurationItem> T copy(T item) {
		return item == null ? null : TypedConfiguration.copy(item);
	}

	/** The text contents of the given tool result. */
	static String text(McpSchema.CallToolResult result) {
		StringBuilder buffer = new StringBuilder();
		for (McpSchema.Content content : result.content()) {
			if (content instanceof McpSchema.TextContent textContent) {
				buffer.append(textContent.text());
			}
		}
		return buffer.toString();
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(DemoMcpWriteTest.class);
	}
}
