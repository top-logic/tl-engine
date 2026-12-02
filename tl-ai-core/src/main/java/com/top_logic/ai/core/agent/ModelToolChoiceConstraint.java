/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.agent;

import java.util.List;
import java.util.Set;

import com.top_logic.basic.config.constraint.algorithm.GenericValueDependency;
import com.top_logic.basic.config.constraint.algorithm.PropertyModel;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.ModelRef;
import com.top_logic.ai.core.provider.ToolChoice;

/**
 * Constraint on the tool choice of an agent that reports a forced tool call
 * ({@link ToolChoice#REQUIRED}) the provider of the agent's model does not
 * {@link LLMProviderConfig#getToolChoices(String) accept}.
 *
 * <p>
 * The argument is the {@link ModelRef model reference} of the agent. Without one, the agent runs
 * the default model of the {@link AgentRuntimeService}.
 * </p>
 */
public class ModelToolChoiceConstraint extends GenericValueDependency<String, ModelRef> {

	/** */
	@SuppressWarnings("unused")
	public ModelToolChoiceConstraint() {
		super(String.class, ModelRef.class);
	}

	@Override
	protected void checkValue(PropertyModel<String> toolChoiceProperty, PropertyModel<ModelRef> modelProperty) {
		if (ToolChoice.parse(toolChoiceProperty.getValue()) != ToolChoice.REQUIRED) {
			return;
		}
		LLMProviderService registry = LLMProviderService.getInstance();
		if (registry == null) {
			return;
		}
		ModelRef model = modelProperty.getValue();
		if (model == null) {
			AgentRuntimeService runtime = AgentRuntimeService.getInstance();
			if (runtime == null) {
				return;
			}
			model = runtime.getDefaultModel();
		}
		if (model == null) {
			return;
		}
		Set<ToolChoice> accepted = registry.getToolChoices(model);
		if (accepted.contains(ToolChoice.REQUIRED)) {
			return;
		}
		toolChoiceProperty.setProblemDescription(I18NConstants.WARNING_TOOL_CHOICE_NOT_ACCEPTED__MODEL_CHOICES
			.fill(model.toString(), ToolChoice.ListFormat.INSTANCE.getSpecification(List.copyOf(accepted))));
	}
}
