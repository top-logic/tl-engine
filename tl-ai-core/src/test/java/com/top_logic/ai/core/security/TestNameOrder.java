/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.wrap.person.TestPerson;

import com.top_logic.ai.core.agent.AllMcpServerNamesGenerator;
import com.top_logic.ai.core.agent.AllToolNamesGenerator;
import com.top_logic.ai.core.limits.ScopedUsageLimit;
import com.top_logic.ai.core.limits.UsageLimitFixture;
import com.top_logic.ai.core.mcp.HttpMcpTransport;
import com.top_logic.ai.core.mcp.McpServerRegistry;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.report.AccessSubject;
import com.top_logic.ai.core.tools.ToolStubs;
import com.top_logic.ai.tool.api.Tool;
import com.top_logic.ai.tool.api.ToolMode;
import com.top_logic.ai.tool.api.registry.ToolFactory;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.basic.module.ManagedClass;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.element.meta.kbbased.filtergen.ListGeneratorAdaptor;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.service.signin.TokenSignIn;
import com.top_logic.util.model.ModelService;

/**
 * Tests that the names the policy editor, the agent editor and the access report list are ordered in
 * the language of the user.
 */
public class TestNameOrder extends BasicTestCase {

	/** The names in the order of the language, and not in the order of their character codes. */
	private static final List<String> NAMES = List.of("apfel", "Arzt", "Ärzte", "Zoo");

	/** The {@link #NAMES} as they are given. */
	private static final List<String> GIVEN = List.of("Zoo", "Ärzte", "apfel", "Arzt");

	/** The name of the factory of the tools of the test. */
	private static final String FACTORY = "nameOrder";

	/** The tools of the test that belong to no group. */
	private static final List<String> UNCLASSIFIED = List.of("free_apfel", "free_Bank", "free_Zoo");

	/** The group of the {@link #CLASSIFIED} tools. */
	private static final String GROUP = "Zoo";

	/** The tools of the test in the {@link #GROUP}. */
	private static final List<String> CLASSIFIED = List.of("apfel", "Bank", "Zoo");

	/** The accounts and the roles of the policy. */
	public void testAccessSubjects() {
		List<Person> accounts = new ArrayList<>();
		try {
			for (String name : GIVEN) {
				accounts.add(TestPerson.createPerson(name));
				RoleAccess role = TypedConfiguration.newConfigItem(RoleAccess.class);
				role.setName(name);
				AiToolAccessService.policy().getToolAccess().put(name, role);
			}

			List<AccessSubject> subjects = AccessSubject.all();
			assertOrdered(subjects.stream().filter(s -> s.account() != null).map(s -> s.account().getName()).toList());
			assertOrdered(subjects.stream().filter(s -> s.role() != null).map(AccessSubject::role).toList());
		} finally {
			AiToolAccessService.policy().getToolAccess().keySet().removeAll(NAMES);
			accounts.forEach(TestPerson::deletePersonAndUser);
		}
	}

	/** The options of a limit that is in effect for an agent, a model or a role. */
	public void testLimitOptions() throws Exception {
		for (String filter : List.of("agent", "model", "role")) {
			String[] limits = GIVEN.stream()
				.map(name -> "<usage-limit per='account' " + filter + "='" + name + "' window='day' tokens='1000'/>")
				.toArray(String[]::new);
			try (var config = UsageLimitFixture.limits(limits)) {
				assertOrdered(switch (filter) {
					case "agent" -> new ScopedUsageLimit.AgentOptions().apply();
					case "model" -> new ScopedUsageLimit.ModelOptions().apply();
					default -> new ScopedUsageLimit.RoleOptions().apply();
				});
			}
		}
	}

	/** The groups the tools declare, the tools of a group, and the tools without a group. */
	public void testTools() throws Exception {
		ToolRegistryService.ToolFactoryConfig factory =
			TypedConfiguration.newConfigItem(ToolRegistryService.ToolFactoryConfig.class);
		factory.update(factory.descriptor().getProperty(ToolRegistryService.ToolFactoryConfig.NAME_ATTRIBUTE), FACTORY);
		factory.setImplementation(TypedConfiguration.createConfigItemForImplementationClass(Tools.class));

		withConfig(ToolRegistryService.class, ToolRegistryService.Module.INSTANCE,
			ToolRegistryService.Config.TOOL_FACTORIES, Map.of(FACTORY, factory), () -> {
				assertOrdered(new AllToolGroups().apply());

				EffectiveToolAccess access = AiToolAccessService.effectiveAccessForRoles(List.of(), false);
				assertOrdered(access.capabilities().stream().map(EffectiveToolAccess.CapabilityAccess::group).toList());
				assertEquals(qualified(CLASSIFIED),
					access.toolsOf(GROUP).stream().map(access::qualifiedName).toList());
				assertEquals(qualified(UNCLASSIFIED),
					access.unclassifiedTools().stream().map(access::qualifiedName).toList());

				assertEquals(qualified(CLASSIFIED), generated(new AllToolNamesGenerator(null, null)).stream()
					.map(ToolRegistryService.getInstance()::getConfigName).filter(qualified(CLASSIFIED)::contains)
					.toList());
			});
	}

	/** The MCP servers offered to an agent. */
	public void testMcpServers() throws Exception {
		Map<String, McpServerRegistry.McpServerConfig> servers = new LinkedHashMap<>();
		for (String name : GIVEN) {
			servers.put(name, server(name));
		}
		withConfig(McpServerRegistry.class, McpServerRegistry.Module.INSTANCE, McpServerRegistry.Config.MCP_SERVERS,
			servers, () -> assertEquals(NAMES, generated(new AllMcpServerNamesGenerator(null, null))));
	}

	/** A server in the context of the person, which nobody connects to. */
	private static McpServerRegistry.McpServerConfig server(String name) throws Exception {
		return (McpServerRegistry.McpServerConfig) TypedConfiguration.parse(CharacterContents.newContent(
			"<server xmlns:config='http://www.top-logic.com/ns/config/6.0'"
				+ " config:interface='" + McpServerRegistry.McpServerConfig.class.getName() + "' name='" + name + "'>"
				+ "<transport class='" + HttpMcpTransport.class.getName() + "' url='http://localhost/mcp'>"
				+ "<sign-in class='" + TokenSignIn.class.getName() + "' description='A test service.'/>"
				+ "</transport></server>"));
	}

	/** Runs the check while the given service runs with the given value of its property. */
	private static void withConfig(Class<? extends ManagedClass> service,
			BasicRuntimeModule<?> module, String property, Map<String, ?> value, Check check)
			throws Exception {
		ConfigurationItem config = ApplicationConfig.getInstance().getServiceConfiguration(service);
		Map<?, ?> before = new HashMap<>((Map<?, ?>) config.value(config.descriptor().getProperty(property)));
		config.update(config.descriptor().getProperty(property), value);
		try {
			ModuleUtil.INSTANCE.restart(module);
			check.run();
		} finally {
			config.update(config.descriptor().getProperty(property), before);
			ModuleUtil.INSTANCE.restart(module);
		}
	}

	@SuppressWarnings("unchecked")
	private static List<String> generated(ListGeneratorAdaptor options) {
		return (List<String>) options.generateList(null);
	}

	private static List<String> qualified(List<String> tools) {
		return tools.stream().map(name -> FACTORY + "." + name).toList();
	}

	/** Checks the order of the {@link #NAMES} among the given ones. */
	private static void assertOrdered(Collection<String> names) {
		assertEquals(NAMES, names.stream().filter(NAMES::contains).toList());
	}

	/** Code that may fail. */
	private interface Check {
		void run() throws Exception;
	}

	/** The tools of the test: some without a group, some in one group, and one in each of the other groups. */
	public static class Tools implements ToolFactory {
		@Override
		public List<Tool> createTools() {
			List<Tool> result = new ArrayList<>();
			UNCLASSIFIED.reversed().forEach(name -> result.add(ToolStubs.tool(name, ToolMode.READ)));
			CLASSIFIED.reversed().forEach(name -> result.add(ToolStubs.inGroup(name, GROUP)));
			int count = 0;
			for (String group : GIVEN) {
				if (!group.equals(GROUP)) {
					result.add(ToolStubs.inGroup("group" + (++count), group));
				}
			}
			return result;
		}
	}

	/** Test suite requiring the policy, the registries of tools and MCP servers, and the accounts. */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestNameOrder.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				McpServerRegistry.Module.INSTANCE));
	}

}
