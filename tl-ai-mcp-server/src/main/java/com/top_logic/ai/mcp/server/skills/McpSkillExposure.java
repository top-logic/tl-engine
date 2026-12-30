/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.skills;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.agent.SkillDefinition;
import com.top_logic.ai.core.security.ModelSecurity;
import com.top_logic.ai.core.tools.script.QueryLanguage;
import com.top_logic.ai.mcp.server.authentication.McpCaller;
import com.top_logic.ai.mcp.server.publication.McpSkill;
import com.top_logic.ai.mcp.server.publication.McpSkillSource;
import com.top_logic.ai.mcp.server.tools.McpExposure;
import com.top_logic.basic.Logger;
import com.top_logic.basic.StringServices;
import com.top_logic.knowledge.wrap.person.Person;

/**
 * Which skills of the application the MCP server publishes, and how.
 *
 * <p>
 * Nothing is published that the configuration does not name. A configured skill is checked when
 * the server starts: a name the application has no skill for, or a name an MCP client cannot take,
 * is a configuration error and stops the start.
 * </p>
 *
 * <p>
 * The skills themselves are read for every request, so a skill changed in the application is served
 * as it is now. A skill that uses a tool the endpoint does not publish is not offered: it is not
 * listed, and reading it is answered as for an unknown skill, because a client must not get
 * instructions for a tool it does not have. The same holds for a skill whose
 * {@link SkillDefinition#condition() condition} is not met for the caller. This is logged once per
 * skill and reason.
 * </p>
 *
 * <p>
 * The instructions of a skill name its tools by their names in the application. The file of a
 * published skill therefore ends with the section {@link #TOOLS_HEADING} that maps each of them to
 * the name an MCP client calls it by.
 * </p>
 *
 * @see ExposedSkill
 */
public final class McpSkillExposure {

	/**
	 * The heading of the section that names the tools of a skill as an MCP client calls them.
	 */
	public static final String TOOLS_HEADING = "## Tools of this skill on this MCP server";

	/**
	 * The line under {@link #TOOLS_HEADING}.
	 */
	static final String TOOLS_INTRODUCTION =
		"The instructions above name the tools by their names in the application. Call them by these names:";

	/**
	 * Where the skills of the application come from.
	 */
	public interface SkillLookup {

		/**
		 * The skill of the given name, for a check of the configuration.
		 *
		 * @return The skill, <code>null</code> if the application has none of this name.
		 */
		SkillDefinition configured(String name);

		/**
		 * The skill of the given name as the given caller knows it.
		 *
		 * @param caller
		 *        The caller of the request; <code>null</code> if none was found, which is refused.
		 * @return The skill, <code>null</code> if the caller knows none of this name.
		 */
		SkillDefinition find(McpCaller caller, String name);
	}

	/**
	 * The skills of the running application: the configured ones and the ones stored in the
	 * application, as {@link AgentDefinitionQuery} merges them. A request sees a stored skill only if
	 * the model rights of its caller allow to read it.
	 */
	public static final SkillLookup DEPLOYED = new SkillLookup() {
		@Override
		public SkillDefinition configured(String name) {
			// A check of the configuration sees every skill.
			return AgentDefinitionQuery.getInstance().findSkillByName(name, ModelSecurity.UNCHECKED);
		}

		@Override
		public SkillDefinition find(McpCaller caller, String name) {
			Person account = McpCaller.require(caller).account();
			return AgentDefinitionQuery.getInstance().findSkillByName(name, ModelSecurity.forAccount(account));
		}
	};

	/**
	 * The skills the given configuration publishes from the running application.
	 *
	 * @see #resolve(List, List, SkillLookup)
	 */
	public static McpSkillSource resolve(List<? extends ExposedSkill> entries, List<McpExposure.Published> tools) {
		return resolve(entries, tools, DEPLOYED);
	}

	/**
	 * The skills the given configuration publishes.
	 *
	 * @param entries
	 *        The configured {@code <exposed-skills>}.
	 * @param tools
	 *        The tools the endpoint publishes.
	 * @param lookup
	 *        Where the skills come from.
	 * @return The published skills.
	 * @throws IllegalArgumentException
	 *         If an entry names no skill, a skill the application does not have, or a skill named by
	 *         another entry; if a name is not a valid skill name; if two skills would be published
	 *         under the same name; or if a configured description is too long.
	 */
	public static McpSkillSource resolve(List<? extends ExposedSkill> entries, List<McpExposure.Published> tools,
			SkillLookup lookup) {
		Map<String, Entry> byName = new LinkedHashMap<>();
		Set<String> skills = new HashSet<>();
		for (ExposedSkill config : entries) {
			String skill = StringServices.nonEmpty(config.getSkill());
			if (skill == null) {
				throw new IllegalArgumentException("An <exposed-skill> names no skill.");
			}
			if (!skills.add(skill)) {
				throw new IllegalArgumentException("The skill '" + skill + "' is listed twice in <exposed-skills>.");
			}
			if (lookup.configured(skill) == null) {
				throw new IllegalArgumentException("The MCP server cannot publish the skill '" + skill
					+ "' named in <exposed-skills>: the application has no such skill.");
			}

			String name = StringServices.nonEmpty(config.getName());
			if (name == null) {
				name = skillName(skill);
			}
			if (!McpSkill.isValidName(name)) {
				throw new IllegalArgumentException("The skill '" + skill + "' cannot be published as '" + name
					+ "': a skill name has at most " + McpSkill.MAX_NAME_LENGTH + " characters out of lower-case"
					+ " letters, digits and single hyphens, neither first nor last. Set a name for it in"
					+ " <exposed-skills>.");
			}

			String description = StringServices.nonEmpty(StringServices.nonNull(config.getDescription()).strip());
			if (description != null) {
				if (description.length() > McpSkill.MAX_DESCRIPTION_LENGTH) {
					throw new IllegalArgumentException("The description of the skill '" + skill
						+ "' in <exposed-skills> has more than " + McpSkill.MAX_DESCRIPTION_LENGTH + " characters.");
				}
			}

			Entry previous = byName.get(name);
			if (previous != null) {
				throw new IllegalArgumentException("The skills '" + previous.skill() + "' and '" + skill
					+ "' would both be published as '" + name + "'. Give one of them its own name in"
					+ " <exposed-skills>.");
			}
			byName.put(name, new Entry(skill, name, description));
		}

		Map<String, McpExposure.Published> toolsByConfigName = new LinkedHashMap<>();
		for (McpExposure.Published tool : tools) {
			toolsByConfigName.put(tool.configName(), tool);
		}
		return new Source(List.copyOf(byName.values()), toolsByConfigName, lookup);
	}

	/**
	 * The default name an MCP client knows a skill by, derived from its name in the application.
	 *
	 * <p>
	 * The words of the name, split at camel-case humps and at every character that is neither letter
	 * nor digit, in lower case and joined by hyphens: {@code myReport} becomes
	 * {@code my-report}.
	 * </p>
	 */
	static String skillName(String skill) {
		String[] words = skill.split("(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])|[^A-Za-z0-9]+");
		StringBuilder result = new StringBuilder();
		for (String word : words) {
			if (word.isEmpty()) {
				continue;
			}
			if (result.length() > 0) {
				result.append('-');
			}
			result.append(word.toLowerCase(Locale.ROOT));
		}
		return result.toString();
	}

	/**
	 * A configured skill.
	 *
	 * @param skill
	 *        The name of the skill in the application.
	 * @param name
	 *        The name it is published under.
	 * @param description
	 *        The configured description, <code>null</code> for the skill's own.
	 */
	private record Entry(String skill, String name, String description) {
		// Pure value.
	}

	/**
	 * The {@link McpSkillSource} of the configured skills.
	 */
	private static final class Source implements McpSkillSource {

		private final List<Entry> _entries;

		private final Map<String, Entry> _byName = new LinkedHashMap<>();

		private final Map<String, McpExposure.Published> _tools;

		private final SkillLookup _lookup;

		/**
		 * What has been reported about a skill, so that a request that finds the same problem again
		 * does not log it again.
		 */
		private final Set<String> _reported = ConcurrentHashMap.newKeySet();

		Source(List<Entry> entries, Map<String, McpExposure.Published> tools, SkillLookup lookup) {
			_entries = entries;
			for (Entry entry : entries) {
				_byName.put(entry.name(), entry);
			}
			_tools = tools;
			_lookup = lookup;
		}

		@Override
		public List<McpSkill> announced() {
			List<McpSkill> result = new ArrayList<>();
			for (Entry entry : _entries) {
				add(result, publish(entry, _lookup.configured(entry.skill())));
			}
			return Collections.unmodifiableList(result);
		}

		@Override
		public List<McpSkill> skills(McpCaller caller) {
			List<McpSkill> result = new ArrayList<>();
			for (Entry entry : _entries) {
				add(result, offer(caller, entry));
			}
			return Collections.unmodifiableList(result);
		}

		@Override
		public McpSkill skill(McpCaller caller, String name) {
			Entry entry = _byName.get(name);
			if (entry == null) {
				return null;
			}
			return offer(caller, entry);
		}

		/**
		 * The skill of the given entry as it is published for the given caller.
		 *
		 * @return The skill, <code>null</code> if it is not offered to the caller.
		 */
		private McpSkill offer(McpCaller caller, Entry entry) {
			SkillDefinition skill = _lookup.find(caller, entry.skill());
			if (skill != null && skill.condition() != null) {
				String withheld = McpCaller.require(caller).inContext(skill::withheldReason);
				if (withheld != null) {
					report(entry, "its condition is not met. " + withheld);
					return null;
				}
			}
			return publish(entry, skill);
		}

		private static void add(List<McpSkill> result, McpSkill skill) {
			if (skill != null) {
				result.add(skill);
			}
		}

		/**
		 * The given skill as it is published under the given entry.
		 *
		 * @return The skill, <code>null</code> if it is not offered.
		 */
		private McpSkill publish(Entry entry, SkillDefinition skill) {
			if (skill == null) {
				report(entry, "the application has no such skill, or the caller may not read it");
				return null;
			}

			String description = entry.description();
			if (description == null) {
				description = StringServices.nonNull(skill.description()).strip();
				if (description.isEmpty()) {
					report(entry, "it has no description. Set one in <exposed-skills>");
					return null;
				}
				if (description.length() > McpSkill.MAX_DESCRIPTION_LENGTH) {
					report(entry, "its description has more than " + McpSkill.MAX_DESCRIPTION_LENGTH
						+ " characters. Set a shorter one in <exposed-skills>");
					return null;
				}
			}

			List<McpExposure.Published> tools = new ArrayList<>();
			List<String> unpublished = new ArrayList<>();
			for (String tool : skill.tools()) {
				McpExposure.Published published = _tools.get(tool);
				if (published == null) {
					unpublished.add(tool);
				} else {
					tools.add(published);
				}
			}
			if (!unpublished.isEmpty()) {
				report(entry, "it uses the tools " + unpublished + ", which the endpoint does not publish."
					+ " Add them to <exposed-tools>, or remove the skill from <exposed-skills>");
				return null;
			}

			return new McpSkill(entry.name(), description, body(QueryLanguage.expand(skill.content()), tools));
		}

		private void report(Entry entry, String reason) {
			if (_reported.add(entry.skill() + '\n' + reason)) {
				Logger.warn("The MCP server does not offer the skill '" + entry.skill() + "' named in"
					+ " <exposed-skills>: " + reason + ".", McpSkillExposure.class);
			}
		}
	}

	/**
	 * The instructions of a skill file: the content of the skill, and the section
	 * {@link #TOOLS_HEADING} if the skill has tools.
	 */
	static String body(String content, List<McpExposure.Published> tools) {
		StringBuilder result = new StringBuilder(StringServices.nonNull(content).strip());
		if (!tools.isEmpty()) {
			if (result.length() > 0) {
				result.append("\n\n");
			}
			result.append(TOOLS_HEADING).append("\n\n");
			result.append(TOOLS_INTRODUCTION).append("\n\n");
			for (McpExposure.Published tool : tools) {
				result.append("- `").append(tool.tool().name()).append("` (`").append(tool.configName())
					.append("`): call `").append(tool.name()).append('`').append('\n');
			}
		}
		if (result.length() > 0 && result.charAt(result.length() - 1) != '\n') {
			result.append('\n');
		}
		return result.toString();
	}

	private McpSkillExposure() {
		// Static utility.
	}
}
