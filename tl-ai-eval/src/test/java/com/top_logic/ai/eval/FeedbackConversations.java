/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.eval;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentApplicationService;
import com.top_logic.ai.core.agent.AgentPolicyService;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.agent.TopLogicAgentDefinitions;
import com.top_logic.ai.core.execution.AgentExecutionStore;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.ai.core.tools.web.WebToolsService;
import com.top_logic.ai.feedback.FeedbackService;
import com.top_logic.ai.tool.api.registry.ToolRegistryService;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.io.binary.ClassRelativeBinaryContent;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.layout.provider.LabelProviderService;
import com.top_logic.tracker.TrackerService;
import com.top_logic.util.model.ModelService;

/**
 * Runs the conversations of {@code feedback-scenarios.config.xml}, with and without an issue tracker.
 */
final class FeedbackConversations {

	/** The conversation in an application without an issue tracker. */
	static final String NO_TRACKER = "no-tracker";

	private final ConfigLayers _layers = new ConfigLayers();

	/** The conversations, as shipped. */
	static EvalConfig scenarios() throws Exception {
		return EvalConfigs.load(
			new ClassRelativeBinaryContent(FeedbackConversations.class, "feedback-scenarios.config.xml"));
	}

	/** Runs the conversations on the given arm. */
	List<RunRecord> run(EvalConfig config, EvalConfig.Arm arm) throws Exception {
		List<RunRecord> result = new ArrayList<>();
		for (EvalScenario scenario : config.getScenarios()) {
			configure(arm, !NO_TRACKER.equals(scenario.getId()));
			EvalConfig single = TypedConfiguration.copy(config);
			single.getScenarios().removeIf(other -> !other.getId().equals(scenario.getId()));
			single.getArms().clear();
			single.getArms().put(arm.getName(), TypedConfiguration.copy(arm));
			result.addAll(EvalMatrix.run(single, PersonManager.getManager().getRoot(), FeedbackFixture::reset));
		}
		return result;
	}

	/** Makes the model of the arm the default one, and sets the issue tracker of the application. */
	private void configure(EvalConfig.Arm arm, boolean withTracker) throws Exception {
		_layers.replace("""
			<config service-class="com.top_logic.ai.core.agent.AgentRuntimeService">
				<instance class="com.top_logic.ai.core.agent.AgentRuntimeService" default-model="%s"/>
			</config>
			<config service-class="com.top_logic.ai.feedback.FeedbackService">
				<instance class="com.top_logic.ai.feedback.FeedbackService"
					place="%s"
					tracker="%s"
					url="https://issues.test/"
				/>
			</config>
			""".formatted(arm.getModel(), FeedbackFixture.PLACE, withTracker ? "memory" : ""));
		restart();
	}

	/** Restores the configuration of the test application. */
	void clear() throws Exception {
		_layers.clear();
		restart();
	}

	private static void restart() throws Exception {
		ModuleUtil.INSTANCE.restart(AgentRuntimeService.Module.INSTANCE, null);
		ModuleUtil.INSTANCE.restart(FeedbackService.Module.INSTANCE, null);
	}

	/** The suite of the given test, on the services a conversation passes through. */
	static Test suite(Class<? extends TestCase> test) {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(
				new TestSuite(test),
				ModelService.Module.INSTANCE,
				LabelProviderService.Module.INSTANCE,
				AgentExecutionStore.Module.INSTANCE,
				ToolRegistryService.Module.INSTANCE,
				TopLogicAgentDefinitions.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				WebToolsService.Module.INSTANCE,
				LLMProviderService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE,
				AgentApplicationService.Module.INSTANCE,
				AgentPolicyService.Module.INSTANCE,
				TrackerService.Module.INSTANCE,
				FeedbackService.Module.INSTANCE));
	}

}
