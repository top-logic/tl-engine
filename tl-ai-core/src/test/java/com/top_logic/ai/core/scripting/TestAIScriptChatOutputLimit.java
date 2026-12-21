/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.lang.reflect.Method;
import java.lang.reflect.Parameter;
import java.util.Collection;
import java.util.List;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.PersonManagerSetup;
import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.OutputLimit;
import com.top_logic.ai.core.provider.ProviderRequest;
import com.top_logic.ai.core.provider.ScriptedModel.Reply;
import com.top_logic.ai.core.provider.ScriptedProvider;
import com.top_logic.ai.core.provider.ScriptedProviderOverride;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry;
import com.top_logic.ai.core.security.AiToolAccessService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.wrap.person.PersonManager;
import com.top_logic.model.search.expr.config.ExprFormat;
import com.top_logic.model.search.expr.query.Args;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.TLContextManager;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.util.model.ModelService;

/**
 * The output limit of a TL-Script call of {@code aiChat}: the one of the model catalog, or the
 * argument {@value AIScriptFunctions#MAX_TOKENS_ARGUMENT}, which cannot ask for more than the model
 * allows.
 */
public class TestAIScriptChatOutputLimit extends BasicTestCase {

	/** A model whose output limit {@link #MODEL_MAX_OUTPUT} is known from {@code <model-overrides>}. */
	private static final String KNOWN_MODEL = "test-known-model";

	/** A model the catalog does not describe. */
	private static final String UNKNOWN_MODEL = "test-unknown-model";

	private static final int MODEL_MAX_OUTPUT = 2000;

	private static final String ANSWER = "The scripted answer.";

	private ScriptedProviderOverride _providers;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		LLMProviderService.ModelCatalogConfig catalog =
			TypedConfiguration.newConfigItem(LLMProviderService.ModelCatalogConfig.class);
		set(catalog, LLMProviderService.ModelCatalogConfig.FETCH_REMOTE_CATALOG, Boolean.FALSE);
		ModelCatalogEntry.OverrideConfig override =
			TypedConfiguration.newConfigItem(ModelCatalogEntry.OverrideConfig.class);
		set(override, ModelCatalogEntry.OverrideConfig.NAME_ATTRIBUTE, KNOWN_MODEL);
		set(override, ModelCatalogEntry.OverrideConfig.MAX_OUTPUT, Integer.valueOf(MODEL_MAX_OUTPUT));
		catalog.getModelOverrides().put(KNOWN_MODEL, override);

		_providers = ScriptedProviderOverride.install(KNOWN_MODEL,
			List.of(ScriptedProviderOverride.scriptedProvider(List.of(KNOWN_MODEL, UNKNOWN_MODEL))), null,
			catalog);
		ScriptedProvider.install((request, turn) -> Reply.text(ANSWER));
	}

	@Override
	protected void tearDown() throws Exception {
		if (_providers != null) {
			_providers.restore();
			_providers = null;
		}
		super.tearDown();
	}

	/** Without the argument, the call asks for the output limit of the model. */
	public void testCatalogLimit() {
		assertEquals(ANSWER, eval("aiChat(['Hello'])"));
		assertEquals(List.of(Integer.valueOf(MODEL_MAX_OUTPUT)), sentLimits());
	}

	/** The argument sets a lower limit. */
	public void testArgument() {
		assertEquals(ANSWER, eval("aiChat(['Hello'], maxTokens: 500)"));
		assertEquals(List.of(Integer.valueOf(500)), sentLimits());
	}

	/** An argument above the output limit of the model is cut to it. */
	public void testArgumentAboveTheModelLimit() {
		assertEquals(ANSWER, eval("aiChat(['Hello'], maxTokens: 20000)"));
		assertEquals(List.of(Integer.valueOf(MODEL_MAX_OUTPUT)), sentLimits());
	}

	/** A limit that is not positive is refused before the model is called. */
	public void testNonPositiveArgumentIsRefused() {
		for (int value : new int[] { 0, -5 }) {
			try {
				Object answer = eval("aiChat(['Hello'], maxTokens: " + value + ")");
				fail("aiChat ran with maxTokens " + value + " and answered '" + answer + "'.");
			} catch (TopLogicException expected) {
				assertEquals(I18NConstants.ERROR_MAX_TOKENS_NOT_POSITIVE__ARGUMENT_VALUE
					.fill(AIScriptFunctions.MAX_TOKENS_ARGUMENT, Integer.valueOf(value)), expected.getErrorKey());
			}
		}
		assertEquals("No request may reach the model.", List.of(), sentLimits());
	}

	/** A model without known output limit is asked without limit. */
	public void testUnknownModel() {
		assertEquals(ANSWER, eval("aiChat(['Hello'], '" + UNKNOWN_MODEL + "')"));
		assertEquals(List.of(Integer.valueOf(OutputLimit.NONE)), sentLimits());

		assertEquals(ANSWER, eval("aiChat(['Hello'], '" + UNKNOWN_MODEL + "', maxTokens: 700)"));
		assertEquals(List.of(Integer.valueOf(OutputLimit.NONE), Integer.valueOf(700)), sentLimits());
	}

	/** TL-Script takes the name of the argument from the Java parameter, which the constant names. */
	public void testArgumentName() throws NoSuchMethodException {
		Method chat = AIScriptFunctions.class.getMethod("chat", List.class, String.class, Object.class,
			Collection.class, Integer.class);
		Parameter[] parameters = chat.getParameters();
		assertEquals(AIScriptFunctions.MAX_TOKENS_ARGUMENT, parameters[parameters.length - 1].getName());
	}

	/** The output limits of the requests that reached the scripted provider since {@link #setUp()}. */
	private static List<Integer> sentLimits() {
		return ScriptedProvider.requests().stream().map(ProviderRequest::maxOutputTokens).toList();
	}

	/** Evaluates the script as the administrator, whom the model access policy does not restrict. */
	private static Object eval(String script) {
		QueryExecutor executor;
		try {
			executor = QueryExecutor.compile(ExprFormat.INSTANCE.getValue("script", script));
		} catch (ConfigurationException ex) {
			throw new AssertionError("The test script does not parse: " + script, ex);
		}
		return TLContextManager.inPersonContext(PersonManager.getManager().getRoot(),
			() -> PersistencyLayer.getKnowledgeBase().withoutModifications(
				() -> executor.executeWith(executor.context(), Args.none())));
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	/**
	 * The policy service, the providers and the runtime with its default model, and the accounts.
	 */
	public static Test suite() {
		return PersonManagerSetup.createPersonManagerSetup(
			ServiceTestSetup.createSetup(new TestSuite(TestAIScriptChatOutputLimit.class),
				ModelService.Module.INSTANCE,
				AiToolAccessService.Module.INSTANCE,
				AgentRuntimeService.Module.INSTANCE));
	}
}
