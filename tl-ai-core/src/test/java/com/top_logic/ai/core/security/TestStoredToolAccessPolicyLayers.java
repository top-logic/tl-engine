/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.security.ToolAccessPolicy.PolicyServerRef;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.core.security.ToolAccessPolicy.ToolGroupRef;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.copy.ConfigCopier;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResKeyUtil;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.knowledge.service.KnowledgeBase;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.tool.boundsec.wrap.BoundedRole;
import com.top_logic.util.model.ModelService;

/**
 * Tests the interplay of a policy delivered in configuration files with the changes stored in the
 * application, through restarts of {@link AiToolAccessService}.
 *
 * <p>
 * The folder with the configuration of the application is redirected to a temporary directory. A file
 * read before the stored one plays the part of the delivered configuration.
 * </p>
 */
public class TestStoredToolAccessPolicyLayers extends BasicTestCase {

	private static final String ROLE = "layeredPolicyRole";

	/** Sorted, and therefore read, before the stored file of the service. */
	private static final String DELIVERED_FILE = "a-delivered.config.xml";

	private static final AiToolAccessService.Module MODULE = AiToolAccessService.Module.INSTANCE;

	private File _autoconf;

	private String _formerAutoconf;

	/**
	 * A knowledge base holding the roles, and the access service with its dependencies.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestStoredToolAccessPolicyLayers.class),
				ModelService.Module.INSTANCE, MODULE));
	}

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		KnowledgeBase kb = PersistencyLayer.getKnowledgeBase();
		if (BoundedRole.getRoleByName(kb, ROLE) == null) {
			try (Transaction tx = kb.beginTransaction()) {
				BoundedRole.createBoundedRole(ROLE);
				tx.commit();
			}
		}
		_autoconf = BasicTestCase.createNamedTestFile("policy-autoconf");
		FileUtilities.deleteR(_autoconf);
		FileUtilities.enforceDirectory(_autoconf);
		_formerAutoconf = System.getProperty(XMLProperties.Setting.AUTO_CONF);
		System.setProperty(XMLProperties.Setting.AUTO_CONF, _autoconf.getAbsolutePath());
		TLServiceUtils.reloadConfigurations();
		assertEquals("Autoconf folder not redirected, the test would write to the application.",
			_autoconf.getAbsoluteFile(), XMLProperties.Setting.resolveAutoconfFolder().getAbsoluteFile());
	}

	@Override
	protected void tearDown() throws Exception {
		FileUtilities.deleteR(_autoconf);
		if (_formerAutoconf == null) {
			System.clearProperty(XMLProperties.Setting.AUTO_CONF);
		} else {
			System.setProperty(XMLProperties.Setting.AUTO_CONF, _formerAutoconf);
		}
		TLServiceUtils.reloadConfigurations();
		if (!MODULE.isActive()) {
			ModuleUtil.INSTANCE.startUp(MODULE);
		} else {
			ModuleUtil.INSTANCE.restart(MODULE, null);
		}
		super.tearDown();
	}

	/** A changed delivery arrives below the stored changes, and a removed grant stays removed. */
	public void testDeliveryChangesBelowStoredChanges() throws Exception {
		deliver(groups("data.read", "script"), servers("a"));

		AiToolAccessService.Config<?> edited = edit();
		grants(edited).getGroups().removeIf(entry -> ToolGroups.SCRIPT.equals(entry.getName()));
		edited.getMcpAccess().getRoles().get(ROLE).getGrants()
			.addAll(PolicyItems.refs(PolicyServerRef.class, List.of("own")));
		TLServiceUtils.storeServiceConfiguration(MODULE, edited);
		restart();
		assertEffective(List.of("data.read"), List.of("a", "own"));

		// The next version delivers one more group and one more server, and still the removed group.
		deliver(groups("data.read", "script", "workspace"), servers("a", "b"));
		assertEffective(List.of("data.read", "workspace"), List.of("a", "b", "own"));

		restart();
		assertEffective(List.of("data.read", "workspace"), List.of("a", "b", "own"));
	}

	/** The next version no longer delivers what the application has removed itself. */
	public void testDeliveryDropsStoredRemoval() throws Exception {
		deliver(groups("data.read", "script"), servers("a"));
		AiToolAccessService.Config<?> edited = edit();
		grants(edited).getGroups().removeIf(entry -> ToolGroups.SCRIPT.equals(entry.getName()));
		TLServiceUtils.storeServiceConfiguration(MODULE, edited);

		deliver(groups("data.read"), servers("a"));

		assertEffective(List.of("data.read"), List.of("a"));
	}

	/**
	 * The next version delivers what the application has added itself: the start works, and every entry
	 * exists once.
	 */
	public void testDeliveryCatchesUpWithStoredAddition() throws Exception {
		deliver(groups("data.read"), servers("a"));
		AiToolAccessService.Config<?> edited = edit();
		grants(edited).getGroups().addAll(PolicyItems.refs(ToolGroupRef.class, List.of("workspace")));
		edited.getMcpAccess().getRoles().get(ROLE).getGrants()
			.addAll(PolicyItems.refs(PolicyServerRef.class, List.of("b")));
		TLServiceUtils.storeServiceConfiguration(MODULE, edited);
		assertEffective(List.of("data.read", "workspace"), List.of("a", "b"));

		deliver(groups("workspace", "data.read"), servers("a", "b"));

		assertEffective(List.of("data.read", "workspace"), List.of("a", "b"));
	}

	/** An administrator takes back what the delivery grants all users: it stays so after a restart. */
	public void testDeliveredDefaultOfAllUsersIsTakenBack() throws Exception {
		deliver(groups("data.read"), servers("a"));
		restart();
		assertEquals(List.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ), baselineGroups());

		AiToolAccessService.Config<?> edited = edit();
		edited.getAllUsers().getGroups().clear();
		TLServiceUtils.storeServiceConfiguration(MODULE, edited);
		restart();
		assertEquals(List.of(), baselineGroups());

		edited = edit();
		edited.getAllUsers().getGroups().addAll(PolicyItems.refs(ToolGroupRef.class, List.of("workspace")));
		TLServiceUtils.storeServiceConfiguration(MODULE, edited);
		restart();
		assertEquals(List.of(ToolGroups.WORKSPACE), baselineGroups());
	}

	/** The start warns about a tool two groups list, and names the groups and the one that applies. */
	public void testStartWarnsAboutAmbiguousAssignment() throws Exception {
		deliver(groups("data.read"), servers("a"), """
			<tool-groups>
				<group name="egress"><tools><tool name="mcp__a__one"/></tools></group>
				<group name="my.group"><tools><tool name="mcp__a__one"/></tools></group>
			</tool-groups>
			""");

		CollectingLogListener log = new CollectingLogListener(Set.of(Level.WARN), true);
		try {
			restart();
		} finally {
			log.deactivate();
		}

		String warning = ResKeyUtil.getTranslation(I18NConstants.WARN_TOOL_IN_SEVERAL_GROUPS__TOOL_GROUPS_EFFECTIVE
			.fill("mcp__a__one", "egress, my.group", "my.group"), ResourcesModule.getLogLocale());
		assertEquals(1,
			log.getLogEntries().stream().filter(entry -> entry.getMessage().contains(warning)).count());
		assertEquals("The tool is in the group the warning names.", "my.group",
			AiToolAccessService.getInstance().getAccess().groupOf("mcp__a__one"));
	}

	/** A file in an unknown format that appears at runtime changes nothing, the former policy stays. */
	public void testUnknownFormatAtRuntimeKeepsThePolicy() throws Exception {
		deliver(groups("data.read"), servers("a"));

		Files.writeString(new File(_autoconf, DELIVERED_FILE).toPath(), policyFile("""
			<tool-access>
				<role name="%s"><grants><groups><group name="script"/></groups><grant group="egress"/></grants></role>
			</tool-access>
			<background-allowlist/>
			""".formatted(ROLE)));
		TLServiceUtils.reloadConfigurations();

		assertEffective(List.of("data.read"), List.of("a"));
	}

	private void assertEffective(List<String> groups, List<String> servers) throws Exception {
		restart();
		ToolAccessPolicy policy = AiToolAccessService.policy();
		RoleAccess role = policy.getToolAccess().get(ROLE);
		assertEquals(groups, sorted(TopLogicAgentDefinitions.toNames(role.getGrants().getGroups())));
		assertEquals(servers,
			sorted(TopLogicAgentDefinitions.toNames(policy.getMcpAccess().getRoles().get(ROLE).getGrants())));
	}

	private static List<String> baselineGroups() {
		return AiToolAccessService.getInstance().getAccess().baselineGroups();
	}

	private static List<String> sorted(List<String> names) {
		return names.stream().sorted().toList();
	}

	private static ToolAccessPolicy.ToolPermissions grants(ToolAccessPolicy policy) {
		return policy.getToolAccess().get(ROLE).getGrants();
	}

	private static AiToolAccessService.Config<?> edit() {
		return (AiToolAccessService.Config<?>) ConfigCopier.copy(TLServiceUtils.getServiceConfiguration(MODULE));
	}

	private static void restart() throws Exception {
		ModuleUtil.INSTANCE.restart(MODULE, null);
	}

	private void deliver(String groups, String servers) throws IOException {
		deliver(groups, servers, "");
	}

	private void deliver(String groups, String servers, String furtherSettings) throws IOException {
		Files.writeString(new File(_autoconf, DELIVERED_FILE).toPath(), policyFile("""
			<tool-access>
				<role name="%1$s"><grants><groups>%2$s</groups></grants></role>
			</tool-access>
			<background-allowlist/>
			<mcp-access>
				<role name="%1$s"><grants>%3$s</grants></role>
			</mcp-access>
			%4$s
			""".formatted(ROLE, groups, servers, furtherSettings)));
		XMLProperties.Module.INSTANCE.config().resolve();
		BufferingProtocol log = new BufferingProtocol();
		ApplicationConfig.getInstance().reloadConfiguration(log);
		assertEquals("The stored policy must fit the delivered one.", List.of(), log.getErrors());
	}

	private static String groups(String... names) {
		return entries("group", names);
	}

	private static String servers(String... names) {
		return entries("server", names);
	}

	private static String entries(String tag, String... names) {
		StringBuilder result = new StringBuilder();
		for (String name : names) {
			result.append('<').append(tag).append(" name=\"").append(name).append("\"/>");
		}
		return result.toString();
	}

	/** An application configuration that contains the given policy. */
	static String policyFile(String policy) {
		return """
			<application xmlns:config="http://www.top-logic.com/ns/config/6.0">
				<services>
					<config service-class="%s">
						<instance>
							%s
						</instance>
					</config>
				</services>
			</application>
			""".formatted(AiToolAccessService.class.getName(), policy);
	}

}
