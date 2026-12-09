/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.demo;

import java.io.File;
import java.nio.file.Files;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.knowledge.KBSetup;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.NamedConfigMandatory;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.BasicRuntimeModule;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.ai.core.agent.ToolRef;
import com.top_logic.ai.core.agent.AgentService;
import com.top_logic.ai.core.agent.AgentService.AgentConfig;
import com.top_logic.ai.core.agent.AgentService.SkillConfig;
import com.top_logic.ai.core.tools.authoring.FrameworkWiringPersistence;
import com.top_logic.util.autoconf.InAppServiceConfigStore;
import com.top_logic.util.model.ModelService;

/**
 * Tests for {@link FrameworkWiringPersistence}.
 */
public class TestFrameworkWiringTool extends BasicTestCase {

	private static AgentService.Config<?> configWithAgent(String agentName, String... tools) {
		AgentService.Config<?> config =
			TypedConfiguration.newConfigItem(AgentService.Config.class);
		AgentConfig agent = TypedConfiguration.newConfigItem(AgentConfig.class);
		agent.setName(agentName);
		for (String tool : tools) {
			ToolRef ref = TypedConfiguration.newConfigItem(ToolRef.class);
			ref.setName(tool);
			agent.getTools().add(ref);
		}
		config.getAgents().put(agentName, agent);
		return config;
	}

	private static AgentService.Config<?> configWithSkill(String skillName, String... tools) {
		AgentService.Config<?> config =
			TypedConfiguration.newConfigItem(AgentService.Config.class);
		SkillConfig skill = TypedConfiguration.newConfigItem(SkillConfig.class);
		skill.setName(skillName);
		for (String tool : tools) {
			ToolRef ref = TypedConfiguration.newConfigItem(ToolRef.class);
			ref.setName(tool);
			skill.getTools().add(ref);
		}
		config.getSkills().put(skillName, skill);
		return config;
	}

	private static List<String> toolNames(AgentConfig agent) {
		return agent.getTools().stream().map(NamedConfigMandatory::getName).toList();
	}

	private static List<String> skillNames(AgentConfig agent) {
		return agent.getSkills().stream().map(NamedConfigMandatory::getName).toList();
	}

	private static List<String> delegationNames(AgentConfig agent) {
		return agent.getDelegations().stream().map(NamedConfigMandatory::getName).toList();
	}

	private static List<String> skillToolNames(SkillConfig skill) {
		return skill.getTools().stream().map(NamedConfigMandatory::getName).toList();
	}

	/** */
	public void testAddToolToAgent() {
		AgentService.Config<?> overlay =
			TypedConfiguration.newConfigItem(AgentService.Config.class);

		FrameworkWiringPersistence.addToolToAgent(overlay, "TL_TestAgent", "custom.echo");

		AgentConfig agent = overlay.getAgents().get("TL_TestAgent");
		assertNotNull(agent);
		assertTrue(toolNames(agent).contains("custom.echo"));
	}

	/** */
	public void testAddToolIdempotent() {
		AgentService.Config<?> overlay = configWithAgent("TL_TestAgent", "custom.echo");

		FrameworkWiringPersistence.addToolToAgent(overlay, "TL_TestAgent", "custom.echo");

		assertEquals("should not duplicate", 1,
			overlay.getAgents().get("TL_TestAgent").getTools().size());
	}

	/** */
	public void testRemoveToolFromAgent() {
		AgentService.Config<?> overlay = configWithAgent("TL_TestAgent", "custom.echo");

		FrameworkWiringPersistence.removeToolFromAgent(overlay, "TL_TestAgent", "custom.echo");

		assertTrue(overlay.getAgents().get("TL_TestAgent").getTools().isEmpty());
	}

	/** */
	public void testRemoveNonExistentToolIdempotent() {
		AgentService.Config<?> overlay = configWithAgent("TL_TestAgent");

		// Should not throw
		FrameworkWiringPersistence.removeToolFromAgent(overlay, "TL_TestAgent", "nonexistent");
	}

	/** */
	public void testAddSkillToAgent() {
		AgentService.Config<?> overlay =
			TypedConfiguration.newConfigItem(AgentService.Config.class);

		FrameworkWiringPersistence.addSkillToAgent(overlay, "TL_TestAgent", "myAppSkill");

		assertTrue(skillNames(overlay.getAgents().get("TL_TestAgent")).contains("myAppSkill"));
	}

	/** */
	public void testAddDelegationToAgent() {
		AgentService.Config<?> overlay =
			TypedConfiguration.newConfigItem(AgentService.Config.class);

		FrameworkWiringPersistence.addDelegationToAgent(overlay, "TL_TestAgent", "TL_ModelEditor");

		assertTrue(delegationNames(overlay.getAgents().get("TL_TestAgent")).contains("TL_ModelEditor"));
	}

	/** */
	public void testAddToolToSkill() {
		AgentService.Config<?> overlay =
			TypedConfiguration.newConfigItem(AgentService.Config.class);

		FrameworkWiringPersistence.addToolToSkill(overlay, "TL_TestSkill", "custom.myTool");

		assertTrue(skillToolNames(overlay.getSkills().get("TL_TestSkill")).contains("custom.myTool"));
	}

	/** */
	public void testOverlayAccumulation() {
		AgentService.Config<?> overlay =
			TypedConfiguration.newConfigItem(AgentService.Config.class);

		FrameworkWiringPersistence.addToolToAgent(overlay, "TL_TestAgent", "custom.toolA");
		FrameworkWiringPersistence.addToolToAgent(overlay, "TL_TestAgent", "custom.toolB");
		FrameworkWiringPersistence.addSkillToAgent(overlay, "TL_TestAgent", "mySkill");

		AgentConfig agent = overlay.getAgents().get("TL_TestAgent");
		assertEquals(2, agent.getTools().size());
		assertEquals(1, agent.getSkills().size());
	}

	/**
	 * Wiring changes stored one after the other are all in effect, also the removal of a shipped
	 * tool and its return, and the stored file holds only what differs from the shipped
	 * configuration.
	 */
	public void testStoredChangesAccumulate() throws Exception {
		File file = File.createTempFile("agent-service", ".config.xml");
		assertTrue(file.delete());
		try {
			AgentService.Config<?> first = effective(file);
			AgentConfig shipped = first.getAgents().values().stream()
				.filter(agent -> !agent.getTools().isEmpty()).findFirst().orElseThrow();
			String agentName = shipped.getName();
			String tool = shipped.getTools().get(0).getName();
			String prompt = shipped.getSystemPrompt();
			FrameworkWiringPersistence.addSkillToAgent(first, agentName, "mySkill");
			InAppServiceConfigStore.store(file, AgentService.class, first);

			AgentService.Config<?> second = effective(file);
			FrameworkWiringPersistence.removeToolFromAgent(second, agentName, tool);
			InAppServiceConfigStore.store(file, AgentService.class, second);

			AgentConfig stored = effective(file).getAgents().get(agentName);
			assertTrue("The skill added first is still there.", skillNames(stored).contains("mySkill"));
			assertFalse("The tool removed second is gone.", toolNames(stored).contains(tool));
			assertEquals("Nothing else of the agent changed.", prompt, stored.getSystemPrompt());
			assertFalse("The stored file holds only the difference.",
				Files.readString(file.toPath()).contains(AgentConfig.SYSTEM_PROMPT));

			AgentService.Config<?> third = effective(file);
			FrameworkWiringPersistence.addToolToAgent(third, agentName, tool);
			InAppServiceConfigStore.store(file, AgentService.class, third);

			assertTrue("The tool added again is back.",
				toolNames(effective(file).getAgents().get(agentName)).contains(tool));
		} finally {
			file.delete();
		}
	}

	/**
	 * The configuration of {@link AgentService} in effect when the given file is the stored file of
	 * the service.
	 */
	private static AgentService.Config<?> effective(File stored) throws ConfigurationException {
		ApplicationConfig.Config config =
			InAppServiceConfigStore.readOnto(InAppServiceConfigStore.readBase(stored), stored);
		return (AgentService.Config<?>) config.getServices().get(AgentService.class).getInstance();
	}

	/** */
	public static Test suite() {
		BasicRuntimeModule<?>[] modules = {
			ModelService.Module.INSTANCE,
			LabelProviderService.Module.INSTANCE,
		};
		return KBSetup.getSingleKBTest(
			ServiceTestSetup.createSetup(new TestSuite(TestFrameworkWiringTool.class), modules));
	}
}
