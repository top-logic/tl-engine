/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.module.ModuleUtil;
import com.top_logic.basic.module.RestartException;
import com.top_logic.ai.core.agent.AgentRuntimeService;
import com.top_logic.ai.core.provider.health.FailoverConfig;

/**
 * Puts one {@link ScriptedProvider} in the place of the configured providers of the running
 * {@link LLMProviderService}, for a test that runs on the services of the module system.
 *
 * <p>
 * Changes the service configurations of the application and restarts the provider service, which
 * also restarts every running service that depends on it, the policy service and the agent runtime
 * among them. Then no configured key can make a real provider available, and no request leaves the
 * test. {@link #restore()} puts the configurations back and restarts again.
 * </p>
 *
 * <p>
 * The default model of the agent runtime is set as well, so that a {@code tl_ai_default_model} of
 * the environment cannot name a model the scripted provider does not serve. The catalog is switched
 * off, or replaced by one a test gives, so that the start sends no request for model metadata.
 * </p>
 */
public final class ScriptedProviderOverride {

	/** The name of the one provider. */
	public static final String PROVIDER = "scripted";

	private final Map<String, LLMProviderConfig.Config> _providers;

	private final LLMProviderService.ModelCatalogConfig _catalog;

	private final FailoverConfig _failover;

	private final ModelRef _defaultModel;

	private ScriptedProviderOverride(Map<String, LLMProviderConfig.Config> providers,
			LLMProviderService.ModelCatalogConfig catalog, FailoverConfig failover, ModelRef defaultModel) {
		_providers = providers;
		_catalog = catalog;
		_failover = failover;
		_defaultModel = defaultModel;
	}

	/**
	 * Serves the given models from one {@link ScriptedProvider} until {@link #restore()}.
	 *
	 * @param defaultModel
	 *        The default model of the agent runtime; one of {@code models}.
	 * @param models
	 *        The models the provider serves. A name the tool access policy of the application names
	 *        must be among them, or the policy service refuses its restart.
	 * @return The handle that puts the configured providers back.
	 */
	public static ScriptedProviderOverride install(String defaultModel, List<String> models)
			throws ConfigurationException, RestartException {
		return install(defaultModel, List.of(scriptedProvider(models)), null);
	}

	/**
	 * Serves models from the given providers until {@link #restore()}.
	 *
	 * @param defaultModel
	 *        The default model of the agent runtime; served by one of the providers.
	 * @param entries
	 *        The providers, e.g. {@link #scriptedProvider(List)}.
	 * @param failover
	 *        Where a run goes when its model cannot answer; <code>null</code> to leave that as
	 *        configured.
	 * @return The handle that puts the configured providers back.
	 */
	public static ScriptedProviderOverride install(String defaultModel, List<LLMProviderConfig.Config> entries,
			FailoverConfig failover) throws ConfigurationException, RestartException {
		return install(defaultModel, entries, failover, null);
	}

	/**
	 * Serves models from the given providers with the given model catalog until {@link #restore()}.
	 *
	 * @param defaultModel
	 *        The default model of the agent runtime; served by one of the providers.
	 * @param entries
	 *        The providers, e.g. {@link #scriptedProvider(List)}.
	 * @param failover
	 *        Where a run goes when its model cannot answer; <code>null</code> to leave that as
	 *        configured.
	 * @param catalog
	 *        The model catalog, e.g. with {@code <model-overrides>} that describe the served models;
	 *        <code>null</code> for none. It should not load the remote catalog.
	 * @return The handle that puts the configured providers back.
	 */
	public static ScriptedProviderOverride install(String defaultModel, List<LLMProviderConfig.Config> entries,
			FailoverConfig failover, LLMProviderService.ModelCatalogConfig catalog)
			throws ConfigurationException, RestartException {
		LLMProviderService.Config<?> providers = providerConfig();
		AgentRuntimeService.Config<?> runtime = runtimeConfig();
		ScriptedProviderOverride result = new ScriptedProviderOverride(
			new LinkedHashMap<>(providers.getProviders()), providers.getModelCatalog(),
			providers.getFailover(), runtime.getDefaultModel());

		Map<String, LLMProviderConfig.Config> served = new LinkedHashMap<>();
		for (LLMProviderConfig.Config entry : entries) {
			served.put(entry.getName(), entry);
		}
		set(providers, LLMProviderService.Config.PROVIDERS, served);
		if (failover != null) {
			set(providers, LLMProviderService.Config.FAILOVER, failover);
		}
		set(providers, LLMProviderService.Config.MODEL_CATALOG, catalog);
		set(runtime, AgentRuntimeService.Config.DEFAULT_MODEL, ModelRef.parse(defaultModel));
		try {
			ModuleUtil.INSTANCE.restart(LLMProviderService.Module.INSTANCE);
		} catch (RestartException | RuntimeException ex) {
			// A test whose setUp fails gets no tearDown. Without this, the later tests of the same JVM
			// would run on the scripted provider, or on services that did not start.
			try {
				result.restore();
			} catch (ConfigurationException | RestartException | RuntimeException restoreFailure) {
				ex.addSuppressed(restoreFailure);
			}
			throw ex;
		}
		return result;
	}

	/**
	 * Puts the configured providers and the default model back, and restarts the provider service.
	 */
	public void restore() throws ConfigurationException, RestartException {
		set(providerConfig(), LLMProviderService.Config.PROVIDERS, _providers);
		set(providerConfig(), LLMProviderService.Config.MODEL_CATALOG, _catalog);
		set(providerConfig(), LLMProviderService.Config.FAILOVER, _failover);
		set(runtimeConfig(), AgentRuntimeService.Config.DEFAULT_MODEL, _defaultModel);
		ModuleUtil.INSTANCE.restart(LLMProviderService.Module.INSTANCE);
	}

	/**
	 * A {@link ScriptedProvider} named {@link #PROVIDER} that serves the given models.
	 */
	public static LLMProviderConfig.Config scriptedProvider(List<String> models) {
		ScriptedProvider.Config result = TypedConfiguration.newConfigItem(ScriptedProvider.Config.class);
		set(result, PolymorphicConfiguration.IMPLEMENTATION_CLASS_NAME, ScriptedProvider.class);
		result.setName(PROVIDER);
		set(result, LLMProviderConfig.Config.MODELS, List.copyOf(models));
		return result;
	}

	private static LLMProviderService.Config<?> providerConfig() throws ConfigurationException {
		return (LLMProviderService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(LLMProviderService.class);
	}

	private static AgentRuntimeService.Config<?> runtimeConfig() throws ConfigurationException {
		return (AgentRuntimeService.Config<?>) ApplicationConfig.getInstance()
			.getServiceConfiguration(AgentRuntimeService.class);
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}
}
