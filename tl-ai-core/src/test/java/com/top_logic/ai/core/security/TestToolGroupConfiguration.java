/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationReader;
import com.top_logic.basic.config.DefaultInstantiationContext;
import com.top_logic.basic.io.character.CharacterContents;
import com.top_logic.util.Resources;
import com.top_logic.util.model.ModelService;

/**
 * How a tool group presents itself to a person: label, description and preselection from the
 * {@code <tool-groups>} entries of the shipped configuration and of an application.
 *
 * <p>
 * A group added to {@link ToolGroups#ALL} without an entry in the shipped configuration would show
 * up in the policy editor and on the connection dialogs as a bare technical name with nothing
 * explaining it.
 * </p>
 */
public class TestToolGroupConfiguration extends TestCase {

	/** Every group the framework ships is described - a new one cannot be forgotten silently. */
	public void testEveryFrameworkGroupIsDescribed() {
		for (String group : ToolGroups.ALL) {
			assertNotNull("The tool group '" + group + "' has no label. Add a <group> entry to the"
				+ " <tool-groups> of AiToolAccessService in tl-ai-core.conf.config.xml.",
				ToolGroupResources.labelKey(group));
			assertNotNull("The tool group '" + group + "' has no description.",
				ToolGroupResources.descriptionKey(group));
		}
	}

	/** The shipped configuration preselects the reading groups and nothing else. */
	public void testShippedPreselection() {
		Set<String> preselected = new TreeSet<>();
		for (GroupMembership entry : AiToolAccessService.policy().getToolGroups().values()) {
			if (entry.isPreselected()) {
				preselected.add(entry.getName());
			}
		}

		assertEquals(Set.of(ToolGroups.MODEL_READ, ToolGroups.DATA_READ), preselected);
	}

	/**
	 * An application overrides the label of a shipped group, keeps its description, and adds a group
	 * of its own.
	 */
	public void testApplicationOverridesAndAddsGroups() throws ConfigurationException {
		ToolAccessPolicy shipped = AiToolAccessService.policy();
		ToolAccessPolicy policy = readOnTop(shipped,
			"<policy>"
				+ "<tool-groups>"
				+ "<group name='data.read'>"
				+ "<tools><tool name='mcp__docs__search'/></tools>"
				+ "<label><en>Read the records</en><de>Datensätze lesen</de></label>"
				+ "</group>"
				+ "<group name='my.records' preselected='true'>"
				+ "<label><en>Records</en><de>Datensätze</de></label>"
				+ "<description><en>Read the records of the application.</en>"
				+ "<de>Die Datensätze der Anwendung lesen.</de></description>"
				+ "</group>"
				+ "</tool-groups>"
				+ "</policy>");

		Resources english = Resources.getInstance(Locale.ENGLISH);
		assertEquals("Read the records",
			english.getString(ToolGroupResources.labelKey(policy, ToolGroups.DATA_READ)));
		assertEquals("The description of the shipped entry survives an override of its label.",
			english.getString(ToolGroupResources.descriptionKey(shipped, ToolGroups.DATA_READ)),
			english.getString(ToolGroupResources.descriptionKey(policy, ToolGroups.DATA_READ)));
		assertTrue(policy.getToolGroups().get(ToolGroups.DATA_READ).isPreselected());
		List<String> tools =
			new ArrayList<>(TopLogicAgentDefinitions.toNames(shipped.getToolGroups().get(ToolGroups.DATA_READ).getTools()));
		tools.add("mcp__docs__search");
		assertEquals("The tools add up.", tools,
			TopLogicAgentDefinitions.toNames(policy.getToolGroups().get(ToolGroups.DATA_READ).getTools()));

		assertEquals("Records", english.getString(ToolGroupResources.labelKey(policy, "my.records")));
		assertEquals("Read the records of the application.",
			english.getString(ToolGroupResources.descriptionKey(policy, "my.records")));
		assertTrue(policy.getToolGroups().get("my.records").isPreselected());

		assertEquals("The shipped entries the application did not touch stay.",
			english.getString(ToolGroupResources.labelKey(shipped, ToolGroups.SCRIPT)),
			english.getString(ToolGroupResources.labelKey(policy, ToolGroups.SCRIPT)));
	}

	private static ToolAccessPolicy readOnTop(ToolAccessPolicy base, String xml) throws ConfigurationException {
		DefaultInstantiationContext context = new DefaultInstantiationContext(TestToolGroupConfiguration.class);
		ConfigurationItem result = new ConfigurationReader(context, Collections.singletonMap("policy", base.descriptor()))
			.setBaseConfig(base)
			.setSources(CharacterContents.newContent(xml))
			.read();
		context.checkErrors();
		return (ToolAccessPolicy) result;
	}

	/**
	 * Every group resolves to a label and to a sentence, in the language of the session.
	 *
	 * <p>
	 * An entry whose label lacks the language of the session would show up here as an unresolved key.
	 * </p>
	 */
	public void testEveryFrameworkGroupResolvesToTextAndASentence() {
		ToolGroupResources resources = new ToolGroupResources();

		for (String group : ToolGroups.ALL) {
			String label = resources.getLabel(group);
			assertNotNull(group, label);
			assertFalse("Unresolved label resource for '" + group + "': " + label,
				label.contains("["));
			assertTrue("The label must carry the technical name an operator reads in the log and in"
				+ " a denial message: " + label, label.contains(group));

			String tooltip = resources.getTooltip(group);
			assertNotNull("The group '" + group + "' must explain itself.", tooltip);
			assertFalse("Unresolved tooltip resource for '" + group + "': " + tooltip,
				tooltip.contains("["));
		}
	}

	/** A group nobody documented shows its technical name and explains nothing it cannot. */
	public void testUndocumentedGroupKeepsItsTechnicalName() {
		ToolGroupResources resources = new ToolGroupResources();

		assertEquals("mcp.jira", resources.getLabel("mcp.jira"));
		assertNull(resources.getTooltip("mcp.jira"));
		assertNull(ToolGroupResources.englishDescription("mcp.jira"));
	}

	/**
	 * The sentence the capability notice embeds is the same one, in the prompt's language.
	 *
	 * @see com.top_logic.ai.core.agent.AgentCapabilities#notice
	 */
	public void testCapabilityNoticeGetsAnEnglishSentencePerGroup() {
		for (String group : ToolGroups.ALL) {
			String description = ToolGroupResources.englishDescription(group);

			assertNotNull("The notice must be able to say what '" + group + "' covers.", description);
			assertFalse("Unresolved resource for '" + group + "': " + description,
				description.contains("["));
		}
		assertTrue("agent.authoring is about authoring agents, not the data model.",
			ToolGroupResources.englishDescription(ToolGroups.AGENT_AUTHORING)
				.contains("agents, skills and TL-Script tools"));
	}

	/** A group nobody documented has no resource, rather than a made-up one. */
	public void testUnknownGroupHasNoResource() {
		assertNull(ToolGroupResources.labelKey("mcp.something.an.application.invented"));
		assertNull(ToolGroupResources.descriptionKey("mcp.something.an.application.invented"));
		assertNull(ToolGroupResources.labelKey(null));
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestToolGroupConfiguration.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE));
	}

}
