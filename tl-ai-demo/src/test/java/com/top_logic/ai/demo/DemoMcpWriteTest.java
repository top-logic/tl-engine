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
import java.util.function.UnaryOperator;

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
import com.top_logic.ai.core.security.PolicyItems;
import com.top_logic.ai.core.security.ToolAccessPolicy;
import com.top_logic.ai.core.security.ToolAccessPolicy.BackgroundAllowlist;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolPermissions;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpToolDefinition;
import com.top_logic.ai.mcp.server.publication.McpToolResult;
import com.top_logic.ai.mcp.server.tools.ExposedTool;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.ai.mcp.server.tools.McpToolAdapter;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.SimpleInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.Content;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.model.TLObject;

/**
 * Writing over the MCP endpoint under the tool access policy of the demo's regular configuration.
 *
 * <p>
 * The tests of this module boot with the security test bed ({@code secdemo.config.xml}), whose
 * policy replaces the demo's own permissions of all users and background allowlist and withholds {@code data.write}
 * from unattended runs. This test puts the policy of the regular configuration in place for its
 * duration: the {@code <all-users>} and {@code <background-allowlist>} as the engine and
 * {@code WEB-INF/conf/tl-ai-demo.conf.config.xml} declare them, and no role entries, because the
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

	/** The configuration file of the engine that delivers the policy the demo adds to. */
	private static final String ENGINE_CONFIG = "/WEB-INF/conf/tl-ai-core.conf.config.xml";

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
		ToolPermissions allUsers = copy(live.getAllUsers());
		BackgroundAllowlist allowlist = copy(live.getBackgroundAllowlist());

		ToolAccessPolicy regular = regularPolicy();
		live.getToolAccess().clear();
		setAllUsers(live, copy(regular.getAllUsers()));
		live.setBackgroundAllowlist(copy(regular.getBackgroundAllowlist()));
		ModuleUtil.INSTANCE.restart(AiToolAccessService.Module.INSTANCE, null);

		return () -> {
			ToolAccessPolicy current = AiToolAccessService.savedPolicy();
			current.getToolAccess().clear();
			current.getToolAccess().putAll(toolAccess);
			setAllUsers(current, allUsers);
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
			McpToolResult result = callChangeData(ANNA, CREATE_TICKET);

			assertFalse("The change must be made, not refused: " + text(result),
				Boolean.TRUE.equals(result.isError()));
			assertEquals("The created ticket is in the database: " + text(result),
				seeded.size() + 1, tickets().size());
		} finally {
			deleteTicketsBeyond(seeded);
		}
	}

	/**
	 * The regular policy lets every account report a problem from the chat, but no unattended run.
	 */
	public void testAnAccountWithoutToolRolesReportsProblems() {
		for (String name : List.of("feedback.searchIssues", "feedback.createIssue", "feedback.commentIssue")) {
			assertAllowed(ANNA, name);
			assertNotNull(name + " in the background", securityFor(ANNA, true).toolDenialReason(tool(name)));
		}
	}

	private static McpToolResult callChangeData(String login, String script) {
		return callChangeData(account(login), script);
	}

	/**
	 * Calls {@link #SCRIPT_TOOL} as published to MCP under the name {@link #CHANGE_DATA}, as the
	 * given account, the way the MCP endpoint does for an authenticated request.
	 */
	static McpToolResult callChangeData(Person account, String script) {
		ExposedTool entry = TypedConfiguration.newConfigItem(ExposedTool.class);
		entry.setTool(SCRIPT_TOOL);
		entry.setName(CHANGE_DATA);
		List<McpExposure.Published> published = McpExposure.resolve(List.of(entry));
		assertEquals("The live registry publishes " + SCRIPT_TOOL, 1, published.size());
		McpToolDefinition definition = McpToolAdapter.define(published.get(0));

		Map<String, Object> arguments = new HashMap<>();
		arguments.put(SCRIPT_ARGUMENT, script);
		// What the endpoint hands the handler for a request: the account itself with the tool groups
		// of its token, and the account as the person of the thread's context.
		actAs(account);
		return definition.handler().call(new McpCaller(account, Set.of(ToolGroups.SCRIPT, ToolGroups.DATA_WRITE)),
			arguments);
	}

	/**
	 * The tool access policy as the demo's regular configuration file declares it, on top of the
	 * service declaration of {@code tl-ai-core}.
	 */
	private static ToolAccessPolicy regularPolicy() throws Exception {
		return (ToolAccessPolicy) serviceConfig(List.of(ENGINE_CONFIG, DEMO_CONFIG), AiToolAccessService.class,
			UnaryOperator.identity());
	}

	/**
	 * The configuration of the given service as the given configuration file of the demo declares it,
	 * on top of an empty declaration of the service.
	 *
	 * <p>
	 * Only the element of the service is read: the other service entries of the file extend
	 * declarations of other modules and cannot be read on their own.
	 * </p>
	 *
	 * @param resource
	 *        The configuration file, e.g. {@link #DEMO_CONFIG}.
	 * @param service
	 *        The service whose configuration is read.
	 * @param edit
	 *        Changes the element of the service, as XML text, before it is read, e.g. to replace an
	 *        alias the test defines no value for.
	 */
	static ConfigurationItem serviceConfig(String resource, Class<?> service, UnaryOperator<String> edit)
			throws Exception {
		return serviceConfig(List.of(resource), service, edit);
	}

	/**
	 * Like {@link #serviceConfig(String, Class, UnaryOperator)}, for a service several files configure,
	 * each on top of the ones before it.
	 */
	private static ConfigurationItem serviceConfig(List<String> resources, Class<?> service,
			UnaryOperator<String> edit) throws Exception {
		String base = application("<config service-class=\"" + service.getName() + "\">"
			+ "<instance class=\"" + service.getName() + "\"/></config>");
		List<Content> sources = new ArrayList<>(List.of(CharacterContents.newContent(base)));
		for (String resource : resources) {
			sources.add(CharacterContents.newContent(application(edit.apply(serviceElement(resource, service)))));
		}
		ConfigurationReader reader = new ConfigurationReader(
			SimpleInstantiationContext.CREATE_ALWAYS_FAIL_IMMEDIATELY,
			Collections.singletonMap("application",
				TypedConfiguration.getConfigurationDescriptor(ApplicationConfig.Config.class)));
		reader.setSources(sources);
		ApplicationConfig.Config application = (ApplicationConfig.Config) reader.read();
		return application.getServices().get(service).getInstance();
	}

	/** The element of the given service in the given configuration file, as XML text. */
	private static String serviceElement(String resource, Class<?> service) throws Exception {
		Document document;
		try (InputStream in = FileManager.getInstance().getData(resource).getStream()) {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			factory.setNamespaceAware(true);
			document = factory.newDocumentBuilder().parse(in);
		}
		NodeList configs = document.getElementsByTagName("config");
		for (int n = 0; n < configs.getLength(); n++) {
			Element config = (Element) configs.item(n);
			if (service.getName().equals(config.getAttribute("service-class"))) {
				StringWriter out = new StringWriter();
				Transformer transformer = TransformerFactory.newInstance().newTransformer();
				transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
				transformer.transform(new DOMSource(config), new StreamResult(out));
				return out.toString();
			}
		}
		throw new AssertionError(resource + " declares no " + service.getName() + ".");
	}

	private static String application(String services) {
		return "<application xmlns:config=\"http://www.top-logic.com/ns/config/6.0\"><services>" + services
			+ "</services></application>";
	}

	private static void setAllUsers(ToolAccessPolicy policy, ToolPermissions permissions) {
		ToolPermissions allUsers = policy.getAllUsers();
		allUsers.getGroups().clear();
		allUsers.getTools().clear();
		PolicyItems.add(allUsers, permissions);
	}

	private static <T extends ConfigurationItem> T copy(T item) {
		return item == null ? null : TypedConfiguration.copy(item);
	}

	/** The text contents of the given tool result. */
	static String text(McpToolResult result) {
		return result.text();
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return suite(DemoMcpWriteTest.class);
	}
}
