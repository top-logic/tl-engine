/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.scripting;

import java.util.Map;
import java.util.function.Consumer;

import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.ai.core.provider.LLMProviderService.ModelCatalogConfig;
import com.top_logic.ai.core.provider.catalog.ModelCatalogEntry.OverrideConfig;
import com.top_logic.ai.core.provider.catalog.ModelInfo;
import com.top_logic.ai.core.provider.catalog.ResolvedModel;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.admin.component.TLServiceUtils;
import com.top_logic.model.search.expr.config.operations.FunctionOperations;
import com.top_logic.model.search.expr.config.operations.RequiresOperation;
import com.top_logic.model.search.expr.config.operations.ScriptPrefix;
import com.top_logic.model.search.expr.config.operations.SideEffectFree;
import com.top_logic.model.search.expr.config.operations.TLScriptFunctions;

/**
 * TL-Script functions changing the own model data of the {@link LLMProviderService}: what a view
 * over the rows of {@link AIScriptFunctions#modelCatalog()} needs to edit the data of a model.
 *
 * <p>
 * {@link #entry(Map)} builds the own data of the model of a row for editing,
 * {@link #store(OverrideConfig)} writes it and {@link #remove(Map)} removes it. Both store the
 * change in the configuration of the service and hand it to the running service, so that it
 * applies without a restart. {@link #changeProblem(Map)} and {@link #removeProblem(Map)} say why a
 * row cannot be changed.
 * </p>
 *
 * @implNote Every public static method here is a TL-Script function named by the
 *           {@link ScriptPrefix} of this class followed by the capitalized method name, so
 *           {@link #store(OverrideConfig)} is called <code>aiModelDataStore</code>. The functions
 *           read and write the configuration of a service, which requires the operation
 *           {@link FunctionOperations#ADMINISTRATION} in a script evaluated with the access rights
 *           of the current user.
 */
@ScriptPrefix(ModelDataFunctions.PREFIX)
@RequiresOperation(FunctionOperations.ADMINISTRATION)
public class ModelDataFunctions extends TLScriptFunctions {

	/** Prefix all function names of this class start with. */
	public static final String PREFIX = "aiModelData";

	/**
	 * The own data of the model of the given row, to be edited and then {@link #store(OverrideConfig)
	 * stored}.
	 *
	 * <p>
	 * For a model that has own data, these are the stored data. For another model, the limits and
	 * the capabilities are those in use, from the catalog or the default values. The prices are
	 * empty and {@link OverrideConfig#getAttachment() the attachments} are without a statement: such
	 * own data keeps both as the catalog says them.
	 * </p>
	 *
	 * @param row
	 *        A row of {@link AIScriptFunctions#modelCatalog()} or
	 *        {@link AIScriptFunctions#modelCatalogEntries()}.
	 * @return The own data, a new item; <code>null</code> without a row, and for a row of a model no
	 *         provider is configured with.
	 */
	@Label("Own data of a model for editing")
	@SideEffectFree
	public static OverrideConfig entry(Map<?, ?> row) {
		String model = configuredModel(row);
		if (model == null) {
			return null;
		}
		return entry(LLMProviderService.getInstance(), storedConfiguration().getModelCatalog(), model);
	}

	/**
	 * Why the data of the model of the given row cannot be changed.
	 *
	 * @param row
	 *        A row of {@link AIScriptFunctions#modelCatalog()} or
	 *        {@link AIScriptFunctions#modelCatalogEntries()}.
	 * @return The reason, <code>null</code> if the data can be changed, and without a row: no
	 *         provider is configured with the model, so own data would apply to nothing.
	 */
	@Label("Why the data of a model cannot be changed")
	@SideEffectFree
	public static ResKey changeProblem(Map<?, ?> row) {
		if (row == null || configuredModel(row) != null) {
			return null;
		}
		return I18NConstants.MODEL_DATA_NOT_CONFIGURED;
	}

	/**
	 * Why the own data of the model of the given row cannot be removed.
	 *
	 * @param row
	 *        A row of {@link AIScriptFunctions#modelCatalog()} or
	 *        {@link AIScriptFunctions#modelCatalogEntries()}.
	 * @return The reason, <code>null</code> if the own data can be removed, and without a row: the
	 *         reason why the data {@link #changeProblem(Map) cannot be changed}, or that the model
	 *         has no own data.
	 */
	@Label("Why the own data of a model cannot be removed")
	@SideEffectFree
	public static ResKey removeProblem(Map<?, ?> row) {
		if (row == null) {
			return null;
		}
		return removeProblem(LLMProviderService.getInstance(), row);
	}

	/**
	 * Stores the given own data of a model and makes the running service use it.
	 *
	 * <p>
	 * Own data stored before for the same model is replaced. The data is stored in the configuration
	 * of the LLM provider service, where only the difference to the delivered configuration is
	 * kept. The service is not restarted.
	 * </p>
	 *
	 * @param entry
	 *        The own data, see {@link #entry(Map)}.
	 */
	@Label("Store own data of a model")
	public static void store(@Mandatory OverrideConfig entry) {
		change(config -> put(config, entry));
	}

	/**
	 * Removes the own data of the model of the given row and makes the running service use the
	 * data of the catalog for it again.
	 *
	 * @param row
	 *        A row of {@link AIScriptFunctions#modelCatalog()} or
	 *        {@link AIScriptFunctions#modelCatalogEntries()}. Nothing happens for a row of a model
	 *        no provider is configured with.
	 */
	@Label("Remove own data of a model")
	public static void remove(@Mandatory Map<?, ?> row) {
		String model = configuredModel(row);
		if (model == null) {
			return;
		}
		change(config -> remove(config, model));
	}

	/**
	 * The entry {@link #entry(Map)} builds for the given model.
	 *
	 * @param service
	 *        The running service, <code>null</code> while it does not run.
	 * @param stored
	 *        The catalog section of the stored configuration.
	 */
	static OverrideConfig entry(LLMProviderService service, ModelCatalogConfig stored, String model) {
		OverrideConfig own = stored.getModelOverrides().get(model);
		if (own != null) {
			return TypedConfiguration.copy(own);
		}
		OverrideConfig result = TypedConfiguration.newConfigItem(OverrideConfig.class);
		result.setName(model);
		ModelInfo info = service == null ? null : service.getModel(model);
		if (info == null) {
			return result;
		}
		ModelInfo.ModelLimits limits = info.limits();
		if (limits != null && limits.contextWindow() > 0) {
			set(result, OverrideConfig.CONTEXT_WINDOW, Integer.valueOf(limits.contextWindow()));
		}
		if (limits != null && limits.maxOutput() > 0) {
			set(result, OverrideConfig.MAX_OUTPUT, Integer.valueOf(limits.maxOutput()));
		}
		ModelInfo.ModelCapabilities capabilities = info.capabilities();
		if (capabilities != null) {
			set(result, OverrideConfig.REASONING, Boolean.valueOf(capabilities.reasoning()));
			set(result, OverrideConfig.TOOL_CALL, Boolean.valueOf(capabilities.toolCall()));
			set(result, OverrideConfig.TEMPERATURE, Boolean.valueOf(capabilities.temperature()));
		}
		return result;
	}

	/**
	 * The reason {@link #removeProblem(Map)} gives for the given row.
	 *
	 * @param service
	 *        The running service, <code>null</code> while it does not run.
	 */
	static ResKey removeProblem(LLMProviderService service, Map<?, ?> row) {
		String model = configuredModel(row);
		if (model == null) {
			return I18NConstants.MODEL_DATA_NOT_CONFIGURED;
		}
		ResolvedModel inUse = service == null ? null : service.getCatalogEntry(model);
		if (inUse == null || inUse.origin() != ResolvedModel.Origin.OVERRIDE) {
			return I18NConstants.MODEL_DATA_NO_OWN_DATA__MODEL.fill(model);
		}
		return null;
	}

	/**
	 * Makes the given entry the own data of its model in the given configuration.
	 */
	static void put(LLMProviderService.Config<?> config, OverrideConfig entry) {
		config.getModelCatalog().getModelOverrides().put(entry.getName(), TypedConfiguration.copy(entry));
	}

	/**
	 * Removes the own data of the given model from the given configuration.
	 */
	static void remove(LLMProviderService.Config<?> config, String model) {
		config.getModelCatalog().getModelOverrides().remove(model);
	}

	private static String configuredModel(Map<?, ?> row) {
		return row == null ? null : (String) row.get(AIScriptFunctions.MODEL_CONFIGURED);
	}

	private static void set(ConfigurationItem item, String property, Object value) {
		item.update(item.descriptor().getProperty(property), value);
	}

	private static LLMProviderService.Config<?> storedConfiguration() {
		return (LLMProviderService.Config<?>) TLServiceUtils.getServiceConfiguration(LLMProviderService.Module.INSTANCE);
	}

	/**
	 * Applies the given change to the stored configuration of the service and hands the resulting
	 * own model data to the running service.
	 */
	private static void change(Consumer<LLMProviderService.Config<?>> change) {
		LLMProviderService.Module module = LLMProviderService.Module.INSTANCE;
		boolean pendingBefore = module.isConfigurationChanged();
		LLMProviderService.Config<?> config = storedConfiguration();
		change.accept(config);
		TLServiceUtils.storeServiceConfiguration(module, config);

		if (module.isActive()) {
			LLMProviderService.getInstance().useModelOverrides(config.getModelCatalog().getModelOverrides());
			if (!pendingBefore) {
				// The running service uses what was stored: no change is left that waits for a
				// restart, so the module must not report one.
				module.discardConfigurationBaseline();
			}
		}
	}
}
