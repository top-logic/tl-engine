/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collection;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.NameRef;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.security.RoleToolAccess.DeclaredGroups;
import com.top_logic.ai.core.security.RoleToolAccess.Decision;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.core.security.ToolAccessPolicy.RoleAccess;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.BufferingProtocol;
import com.top_logic.basic.XMLProperties;
import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.basic.io.Content;
import com.top_logic.basic.io.FileUtilities;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.util.autoconf.InAppServiceConfigStore;

/**
 * Tests that the {@link ToolAccessPolicy} is composed of the entries of several configuration files,
 * and that a file with an entry the policy does not know is an error.
 */
public class TestToolAccessPolicyFiles extends TestCase {

	private static final String FIRST = policy("""
		<tool-groups>
			<group name="egress">
				<tools><tool name="mcp__a__one"/></tools>
				<servers><server name="a"/></servers>
			</group>
		</tool-groups>
		<all-users>
			<groups><group name="model.read"/></groups>
		</all-users>
		<tool-access>
			<role name="Clerk">
				<grants>
					<groups><group name="data.read"/></groups>
					<tools><tool name="x.one"/></tools>
				</grants>
				<denies>
					<groups><group name="script"/></groups>
				</denies>
			</role>
		</tool-access>
		<background-allowlist>
			<groups><group name="data.read"/></groups>
		</background-allowlist>
		<mcp-access default="none">
			<role name="Clerk"><grants><server name="a"/></grants></role>
		</mcp-access>
		""");

	private static final String SECOND = policy("""
		<tool-groups>
			<group name="egress">
				<tools><tool name="mcp__b__one"/></tools>
				<servers><server name="b"/></servers>
			</group>
		</tool-groups>
		<all-users>
			<groups><group name="data.read"/></groups>
		</all-users>
		<tool-access>
			<role name="Clerk">
				<grants>
					<groups><group name="egress"/></groups>
					<tools><tool name="x.two"/></tools>
				</grants>
				<denies>
					<tools><tool name="mcp__b__one"/></tools>
				</denies>
			</role>
		</tool-access>
		<background-allowlist>
			<groups><group name="egress"/></groups>
		</background-allowlist>
		<mcp-access>
			<role name="Clerk"><grants><server name="b"/></grants></role>
		</mcp-access>
		""");

	/** Creates the test suite. */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.withThreadContext(new TestSuite(TestToolAccessPolicyFiles.class)));
	}

	/** The entries of two files add up in every list. */
	public void testFilesAddUp() throws Exception {
		ToolAccessPolicy policy = read(FIRST, SECOND);

		GroupMembership egress = policy.getToolGroups().get(ToolGroups.EGRESS);
		assertNames(egress.getTools(), "mcp__a__one", "mcp__b__one");
		assertNames(egress.getServers(), "a", "b");
		assertNames(policy.getAllUsers().getGroups(), ToolGroups.MODEL_READ, ToolGroups.DATA_READ);
		RoleAccess clerk = policy.getToolAccess().get("Clerk");
		assertNames(clerk.getGrants().getGroups(), ToolGroups.DATA_READ, ToolGroups.EGRESS);
		assertNames(clerk.getGrants().getTools(), "x.one", "x.two");
		assertNames(clerk.getDenies().getGroups(), ToolGroups.SCRIPT);
		assertNames(clerk.getDenies().getTools(), "mcp__b__one");
		assertNames(policy.getBackgroundAllowlist().getGroups(), ToolGroups.DATA_READ, ToolGroups.EGRESS);
		assertNames(policy.getMcpAccess().getRoles().get("Clerk").getGrants(), "a", "b");
		assertEquals("The second file says nothing about the default.",
			ToolAccessPolicy.McpDefault.NONE, policy.getMcpAccess().getDefault());

		RoleToolAccess access = new RoleToolAccess(policy, DeclaredGroups.NONE);
		assertTrue("The role grants the group, both files classify.",
			access.check(Set.of("Clerk"), "mcp__a__one") instanceof Decision.Granted);
		assertTrue("A refusal wins over the grant of the group.",
			access.check(Set.of("Clerk"), "mcp__b__one") instanceof Decision.Denied);
	}

	/** The result does not depend on the order of the files, only the order of the entries does. */
	public void testOrderOfTheFiles() throws Exception {
		ToolAccessPolicy policy = read(SECOND, FIRST);

		GroupMembership egress = policy.getToolGroups().get(ToolGroups.EGRESS);
		assertNames(egress.getTools(), "mcp__b__one", "mcp__a__one");
		RoleToolAccess access = new RoleToolAccess(policy, DeclaredGroups.NONE);
		assertTrue(access.check(Set.of("Clerk"), "mcp__a__one") instanceof Decision.Granted);
		assertTrue(access.check(Set.of("Clerk"), "mcp__b__one") instanceof Decision.Denied);
	}

	/** An entry two files contain is one entry. */
	public void testSameEntryInSeveralFiles() throws Exception {
		ToolAccessPolicy policy = read(FIRST, FIRST);

		assertNames(policy.getToolGroups().get(ToolGroups.EGRESS).getServers(), "a");
		assertNames(policy.getToolAccess().get("Clerk").getGrants().getGroups(), ToolGroups.DATA_READ);
	}

	/** A file takes back a single entry of another one, and the others stay. */
	public void testRemoveSingleEntry() throws Exception {
		ToolAccessPolicy policy = read(FIRST, SECOND, policy("""
			<tool-groups>
				<group name="egress">
					<tools><tool name="mcp__a__one" config:operation="remove"/></tools>
				</group>
			</tool-groups>
			<tool-access>
				<role name="Clerk">
					<grants>
						<groups><group name="egress" config:operation="remove"/></groups>
					</grants>
				</role>
			</tool-access>
			<mcp-access>
				<role name="Clerk"><grants><server name="a" config:operation="remove"/></grants></role>
			</mcp-access>
			"""));

		assertNames(policy.getToolGroups().get(ToolGroups.EGRESS).getTools(), "mcp__b__one");
		assertNames(policy.getToolAccess().get("Clerk").getGrants().getGroups(), ToolGroups.DATA_READ);
		assertNames(policy.getToolAccess().get("Clerk").getGrants().getTools(), "x.one", "x.two");
		assertNames(policy.getMcpAccess().getRoles().get("Clerk").getGrants(), "b");
		assertTrue("Without the grant of its group, the tool is denied.",
			new RoleToolAccess(policy, DeclaredGroups.NONE)
				.check(Set.of("Clerk"), "mcp__a__one") instanceof Decision.Denied);
	}

	/** An entry removed by one file and added by a later one is there again. */
	public void testRemoveAndAddAgain() throws Exception {
		String removal = role("<grants><groups><group name=\"data.read\" config:operation=\"remove\"/></groups></grants>");
		String addition = role("<grants><groups><group name=\"data.read\"/></groups></grants>");

		assertNames(read(FIRST, removal).getToolAccess().get("Clerk").getGrants().getGroups());
		assertNames(read(FIRST, removal, addition).getToolAccess().get("Clerk").getGrants().getGroups(),
			ToolGroups.DATA_READ);
		assertNames(read(FIRST, addition, removal).getToolAccess().get("Clerk").getGrants().getGroups());
	}

	/** Overriding an inner list replaces this list only. */
	public void testOverrideInnerList() throws Exception {
		ToolAccessPolicy policy = read(FIRST, SECOND,
			role("<grants><groups config:override=\"true\"><group name=\"workspace\"/></groups></grants>"));

		RoleAccess clerk = policy.getToolAccess().get("Clerk");
		assertNames(clerk.getGrants().getGroups(), ToolGroups.WORKSPACE);
		assertNames("The list of the tools is another one.", clerk.getGrants().getTools(), "x.one", "x.two");
		assertNames(clerk.getDenies().getGroups(), ToolGroups.SCRIPT);
	}

	/** Overriding the permissions replaces their groups and their tools, not the refusals. */
	public void testOverrideOuterItem() throws Exception {
		ToolAccessPolicy policy = read(FIRST, SECOND,
			role("<grants config:override=\"true\"><groups><group name=\"workspace\"/></groups></grants>"));

		RoleAccess clerk = policy.getToolAccess().get("Clerk");
		assertNames(clerk.getGrants().getGroups(), ToolGroups.WORKSPACE);
		assertNames(clerk.getGrants().getTools());
		assertNames(clerk.getDenies().getGroups(), ToolGroups.SCRIPT);
		assertNames(clerk.getDenies().getTools(), "mcp__b__one");
	}

	/** An overriding empty element grants nothing to all users. */
	public void testOverrideAllUsers() throws Exception {
		ToolAccessPolicy policy = read(FIRST, SECOND, policy("<all-users config:override=\"true\"/>"));

		assertNames(policy.getAllUsers().getGroups());
		assertNames(policy.getAllUsers().getTools());
	}

	/** Overriding the roles drops the roles of the other files. */
	public void testOverrideRoles() throws Exception {
		ToolAccessPolicy policy = read(FIRST, SECOND,
			policy("<tool-access config:override=\"true\"><role name=\"Viewer\"/></tool-access>"));

		assertEquals(Set.of("Viewer"), policy.getToolAccess().keySet());
	}

	/** An entry without a name does not get into the policy. */
	public void testEntryWithoutName() {
		assertUnreadable("ToolGroupRef.getName()", FIRST, role("<grants><groups><group/></groups></grants>"));
	}

	/** An entry in the format without lists is an error at every place, alone and on top of another file. */
	public void testUnknownFormatIsAnError() {
		List<String> outdated = List.of(
			"<baseline/>",
			"<baseline config:override=\"true\"/>",
			"<baseline><grant group=\"model.read\"/></baseline>",
			"<all-users><grant group=\"model.read\"/></all-users>",
			"<tool-groups><group name=\"egress\" tools=\"mcp__a__one\"/></tool-groups>",
			"<tool-groups><group name=\"egress\" tools=\"mcp__a__one, mcp__a__two\"/></tool-groups>",
			"<tool-groups><group name=\"egress\" servers=\"a\"/></tool-groups>",
			"<tool-groups><group name=\"egress\" tools=\"\"/></tool-groups>",
			"<tool-access><role name=\"Clerk\"><grants><grant group=\"data.read\"/></grants></role></tool-access>",
			"<tool-access><role name=\"Clerk\"><grants><grant tools=\"x.one\"/></grants></role></tool-access>",
			"<tool-access><role name=\"Clerk\"><denies><deny group=\"script\"/></denies></role></tool-access>",
			"<tool-access><role name=\"Clerk\"><denies><deny tools=\"x.one\"/></denies></role></tool-access>",
			"<tool-access><role name=\"Clerk\"><denies config:override=\"true\"><deny tools=\"x.one\"/></denies>"
				+ "</role></tool-access>",
			"<background-allowlist><grant group=\"data.read\"/></background-allowlist>",
			"<background-allowlist><grants><grant group=\"data.read\"/></grants></background-allowlist>",
			"<background-allowlist config:override=\"true\"><grant tools=\"x.one\"/></background-allowlist>",
			"<agent-access><role name=\"Clerk\"><grants><grant agents=\"A\"/></grants></role></agent-access>",
			"<agent-access><role name=\"Clerk\"><denies><deny agents=\"A\"/></denies></role></agent-access>",
			"<model-access><role name=\"Clerk\"><grants><grant models=\"m\"/></grants></role></model-access>",
			"<model-access><role name=\"Clerk\"><denies><deny models=\"m\"/></denies></role></model-access>",
			"<mcp-access><role name=\"Clerk\"><grants><grant servers=\"a\"/></grants></role></mcp-access>",
			"<mcp-access><role name=\"Clerk\"><denies><deny servers=\"a\"/></denies></role></mcp-access>");
		for (String entry : outdated) {
			String part = unknownPart(entry);
			assertUnreadable(part, policy(entry));
			assertUnreadable(part, FIRST, policy(entry));
		}
	}

	/** The quoted name of the first part of the given entry that the policy does not know. */
	private static String unknownPart(String entry) {
		if (entry.contains("<baseline")) {
			return "'baseline'";
		} else if (entry.contains("<background-allowlist><grants>")) {
			return "'grants'";
		} else if (entry.contains("<deny ")) {
			return "'deny'";
		} else if (entry.contains("<grant ")) {
			return "'grant'";
		} else {
			return entry.contains("servers=") ? "'servers'" : "'tools'";
		}
	}

	/** A delivered file in an unknown format stops the start of the application. */
	public void testUnknownFormatInDeliveredFileStopsTheStart() throws Exception {
		assertStartRefused("a-delivered.config.xml");
	}

	/** So does a policy stored in the application. */
	public void testUnknownFormatInStoredPolicyStopsTheStart() throws Exception {
		assertStartRefused(InAppServiceConfigStore.fileName(AiToolAccessService.Module.INSTANCE));
	}

	/**
	 * Starts the application configuration with the given file in the folder of the configuration changed
	 * in the application. Without the application configuration, no service starts, hence nothing of the
	 * policy is applied.
	 */
	private static void assertStartRefused(String fileName) throws Exception {
		File autoconf = BasicTestCase.createNamedTestFile("policy-files-autoconf");
		FileUtilities.deleteR(autoconf);
		FileUtilities.enforceDirectory(autoconf);
		Path file = new File(autoconf, fileName).toPath();
		String formerAutoconf = System.getProperty(XMLProperties.Setting.AUTO_CONF);
		System.setProperty(XMLProperties.Setting.AUTO_CONF, autoconf.getAbsolutePath());
		try {
			Files.writeString(file, startedPolicy("<groups><group name=\"data.write\"/></groups>"));
			XMLProperties.Module.INSTANCE.config().resolve();
			ModuleUtil.INSTANCE.restart(ApplicationConfig.Module.INSTANCE, null);
			AiToolAccessService.Config<?> policy = (AiToolAccessService.Config<?>) ApplicationConfig.getInstance()
				.getServiceConfiguration(AiToolAccessService.class);
			assertNames(policy.getToolAccess().get("Clerk").getDenies().getGroups(), ToolGroups.DATA_WRITE);

			Files.writeString(file, startedPolicy("<deny group=\"data.write\"/>"));
			XMLProperties.Module.INSTANCE.config().resolve();
			try {
				ModuleUtil.INSTANCE.restart(ApplicationConfig.Module.INSTANCE, null);
				fail("The start must fail.");
			} catch (Exception expected) {
				StringBuilder messages = new StringBuilder();
				for (Throwable ex = expected; ex != null; ex = ex.getCause()) {
					messages.append(ex.getMessage()).append('\n');
				}
				assertTrue(messages.toString(), messages.toString().contains("'deny'"));
				assertTrue("The message names the file.", messages.toString().contains(fileName));
			}
			assertFalse(ApplicationConfig.Module.INSTANCE.isActive());
			assertFalse(AiToolAccessService.Module.INSTANCE.isActive());
		} finally {
			FileUtilities.deleteR(autoconf);
			if (formerAutoconf == null) {
				System.clearProperty(XMLProperties.Setting.AUTO_CONF);
			} else {
				System.setProperty(XMLProperties.Setting.AUTO_CONF, formerAutoconf);
			}
			XMLProperties.Module.INSTANCE.config().resolve();
			ModuleUtil.INSTANCE.startUpWithInterruptedDependents(ApplicationConfig.Module.INSTANCE);
		}
	}

	private static String startedPolicy(String denies) {
		return TestStoredToolAccessPolicyLayers.policyFile("""
			<tool-access>
				<role name="Clerk">
					<grants><groups><group name="script"/></groups></grants>
					<denies>%s</denies>
				</role>
			</tool-access>
			<background-allowlist/>
			""".formatted(denies));
	}

	/** Reading the given files reports an error that names the given part. */
	private static void assertUnreadable(String part, String... files) {
		String file = files[files.length - 1];
		BufferingProtocol log = new BufferingProtocol();
		String message;
		try {
			read(log, files);
			message = String.join("\n", log.getErrors());
		} catch (ConfigurationException | RuntimeException ex) {
			message = String.valueOf(ex.getMessage());
		}
		assertFalse("Must be an error: " + file, message.isEmpty());
		assertTrue("The message must name '" + part + "': " + message + " in " + file,
			message.contains(part));
	}

	private static void assertNames(Collection<? extends NameRef> entries, String... expected) {
		assertNames(null, entries, expected);
	}

	private static void assertNames(String message, Collection<? extends NameRef> entries, String... expected) {
		assertEquals(message, List.of(expected), TopLogicAgentDefinitions.toNames(entries));
	}

	private static String role(String content) {
		return policy("<tool-access><role name=\"Clerk\">" + content + "</role></tool-access>");
	}

	private static String policy(String content) {
		return "<policy xmlns:config=\"http://www.top-logic.com/ns/config/6.0\">" + content + "</policy>";
	}

	/** Reads the given files on top of each other, as the application configuration is read. */
	private static ToolAccessPolicy read(String... files) throws ConfigurationException {
		BufferingProtocol log = new BufferingProtocol();
		ToolAccessPolicy result = read(log, files);
		assertEquals(List.of(), new ArrayList<>(log.getErrors()));
		return result;
	}

	private static ToolAccessPolicy read(BufferingProtocol log, String... files) throws ConfigurationException {
		List<Content> sources = new ArrayList<>();
		for (int n = 0; n < files.length; n++) {
			sources.add(CharacterContents.newContent(files[n], "file" + n));
		}
		ConfigurationItem result = new ConfigurationReader(new DefaultInstantiationContext(log),
			Collections.singletonMap("policy", TypedConfiguration.getConfigurationDescriptor(ToolAccessPolicy.class)))
				.setSources(sources)
				.read();
		return (ToolAccessPolicy) result;
	}

}
