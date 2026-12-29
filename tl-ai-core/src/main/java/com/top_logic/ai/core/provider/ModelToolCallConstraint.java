/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.basic.config.constraint.algorithm.GenericValueDependency;
import com.top_logic.basic.util.ResKey;
import com.top_logic.ai.core.agent.AgentDefinition;
import com.top_logic.ai.core.agent.AgentDefinitionQuery;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.security.ModelSecurity;

/**
 * Constraint that warns when a model does not support tool calls but the agent has tools assigned.
 */
public class ModelToolCallConstraint extends GenericValueDependency<ModelRef, String> {

	/** */
	@SuppressWarnings("unused")
	public ModelToolCallConstraint() {
		super(ModelRef.class, String.class);
	}

	@Override
	protected void checkValue(PropertyModel<ModelRef> modelProperty, PropertyModel<String> nameProperty) {
		ModelRef ref = modelProperty.getValue();
		String agentName = nameProperty.getValue();

		if (ref == null || agentName == null || agentName.isBlank()) {
			return;
		}

		LLMProviderService registry = LLMProviderService.getInstance();
		if (registry == null) {
			return;
		}

		ModelRef target = registry.tryResolve(ref);
		if (target == null) {
			// Reported by the ModelRefConstraint.
			return;
		}
		String model = target.model();
		ModelInfo info = registry.getModel(target);
		if (info == null) {
			return;
		}

		if (info.capabilities().toolCall()) {
			return;
		}

		// A check of the configuration, which holds for every account.
		AgentDefinition agent = AgentDefinitionQuery.getInstance().findAgentByName(agentName, ModelSecurity.UNCHECKED);
		if (agent == null || agent.tools().isEmpty()) {
			return;
		}

		modelProperty.setProblemDescription(
			ResKey.text("Model '" + model + "' does not support tool calls, "
				+ "but agent '" + agentName + "' has tools assigned."));
	}
}
