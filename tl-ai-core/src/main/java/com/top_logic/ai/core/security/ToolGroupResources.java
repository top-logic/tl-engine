/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.security;

import com.top_logic.ai.core.security.ToolAccessPolicy.GroupMembership;
import com.top_logic.ai.core.tools.registry.ToolDescriptions;
import com.top_logic.ai.tool.api.ToolGroups;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.AbstractResourceProvider;
import com.top_logic.util.Resources;

/**
 * How a {@link ToolGroups tool group} presents itself to a human.
 *
 * <p>
 * Label and description of a group are configuration: the {@link GroupMembership#getLabel()} and
 * {@link GroupMembership#getDescription()} of its entry in the
 * {@link ToolAccessPolicy#getToolGroups() tool groups} of the policy in effect. {@code tl-ai-core}
 * declares an entry for each of its own groups, an application overrides them or adds its own. A
 * group without an entry, or without a label, keeps its technical name, which is the most honest
 * thing to show for a name nobody documented.
 * </p>
 *
 * <p>
 * Used as the option renderer of the group properties of a {@link ToolAccessPolicy}: the label is
 * what an administrator picks from the list, and {@link #getTooltip(Object)} is the sentence that
 * says what granting it lets an agent do. The stored value is unaffected: what is written to the
 * configuration file is always the technical group name.
 * </p>
 */
public class ToolGroupResources extends AbstractResourceProvider {

	@Override
	public String getLabel(Object object) {
		String group = groupName(object);
		if (group == null) {
			return null;
		}
		ResKey label = labelKey(group);
		return label == null ? group : Resources.getInstance().getString(label) + " (" + group + ")";
	}

	@Override
	public String getTooltip(Object object) {
		ResKey description = descriptionKey(groupName(object));
		return description == null ? null : Resources.getInstance().getString(description);
	}

	/**
	 * The display name of the named group in the policy in effect.
	 *
	 * @param group
	 *        The technical group name, may be <code>null</code>.
	 * @return The label, or <code>null</code> for a group the policy gives none, and while the
	 *         {@link AiToolAccessService} is not running.
	 */
	public static ResKey labelKey(String group) {
		return labelKey(AiToolAccessService.policy(), group);
	}

	/**
	 * The display name the given policy gives the named group.
	 *
	 * @param policy
	 *        The policy to look the group up in, may be <code>null</code>.
	 * @param group
	 *        The technical group name, may be <code>null</code>.
	 * @return The label, or <code>null</code> for a group the policy gives none.
	 */
	public static ResKey labelKey(ToolAccessPolicy policy, String group) {
		GroupMembership entry = entry(policy, group);
		return entry == null ? null : entry.getLabel();
	}

	/**
	 * The sentence saying what the named group covers, in the policy in effect.
	 *
	 * @param group
	 *        The technical group name, may be <code>null</code>.
	 * @return The description, or <code>null</code> for a group the policy describes not, and while
	 *         the {@link AiToolAccessService} is not running.
	 */
	public static ResKey descriptionKey(String group) {
		return descriptionKey(AiToolAccessService.policy(), group);
	}

	/**
	 * The sentence the given policy uses to say what the named group covers.
	 *
	 * @param policy
	 *        The policy to look the group up in, may be <code>null</code>.
	 * @param group
	 *        The technical group name, may be <code>null</code>.
	 * @return The description, or <code>null</code> for a group the policy describes not.
	 */
	public static ResKey descriptionKey(ToolAccessPolicy policy, String group) {
		GroupMembership entry = entry(policy, group);
		return entry == null ? null : entry.getDescription();
	}

	/**
	 * The one sentence saying what the named group covers, in English.
	 *
	 * <p>
	 * For the capability notice an agent is given: that text is part of a system prompt, which is
	 * English throughout, so it does not follow the acting user's language the way
	 * {@link #getTooltip(Object)} does.
	 * </p>
	 *
	 * @param group
	 *        The technical group name, may be <code>null</code>.
	 * @return The explanation, or <code>null</code> for a group no entry describes and for a runtime
	 *         with no resources - a group named without its sentence is a smaller loss than a prompt
	 *         that cannot be assembled.
	 */
	public static String englishDescription(String group) {
		ResKey description = descriptionKey(group);
		if (description == null || !ResourcesModule.Module.INSTANCE.isActive()) {
			return null;
		}
		return StringServices.nonEmpty(ToolDescriptions.englishPlainText(description));
	}

	private static GroupMembership entry(ToolAccessPolicy policy, String group) {
		if (policy == null || group == null) {
			return null;
		}
		return policy.getToolGroups().get(group);
	}

	private static String groupName(Object object) {
		return object instanceof String name ? name : null;
	}

}
