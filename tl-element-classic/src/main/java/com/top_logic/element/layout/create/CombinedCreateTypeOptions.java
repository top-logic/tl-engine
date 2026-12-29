/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.layout.create;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.misc.TypedConfigUtil;
import com.top_logic.layout.basic.LabelSorter;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.model.TLClass;

/**
 * {@link CreateTypeOptions} offering the types of all its {@link Config#getOptions() options}.
 *
 * <p>
 * The types are sorted by their labels.
 * </p>
 *
 * <p>
 * The default type is the default type of the first option that supports the context and chooses
 * a default type.
 * </p>
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@Label("Combined type options")
public class CombinedCreateTypeOptions extends AbstractConfiguredInstance<CombinedCreateTypeOptions.Config>
		implements CreateTypeOptions {

	/**
	 * Configuration options for {@link CombinedCreateTypeOptions}.
	 */
	public interface Config extends PolymorphicConfiguration<CombinedCreateTypeOptions> {

		/**
		 * Configuration name of {@link #getOptions()}.
		 */
		String OPTIONS = "options";

		/**
		 * The type options whose types are offered together.
		 */
		@Name(OPTIONS)
		@DefaultContainer
		@EntryTag("option")
		List<PolymorphicConfiguration<? extends CreateTypeOptions>> getOptions();
	}

	private final List<CreateTypeOptions> _options;

	/**
	 * Creates a {@link CombinedCreateTypeOptions} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public CombinedCreateTypeOptions(InstantiationContext context, Config config) {
		super(context, config);
		_options = TypedConfigUtil.createInstanceList(config.getOptions());
	}

	@Override
	public List<TLClass> getPossibleTypes(Object contextModel) {
		Set<TLClass> result = new LinkedHashSet<>();
		for (CreateTypeOptions option : _options) {
			if (option.supportsContext(contextModel)) {
				result.addAll(option.getPossibleTypes(contextModel));
			}
		}
		List<TLClass> sorted = new ArrayList<>(result);
		LabelSorter.sortByLabelInline(sorted, MetaLabelProvider.INSTANCE);
		return sorted;
	}

	@Override
	public TLClass getDefaultType(Object contextModel, List<TLClass> typeOptions) {
		for (CreateTypeOptions option : _options) {
			if (option.supportsContext(contextModel)) {
				TLClass result = option.getDefaultType(contextModel, option.getPossibleTypes(contextModel));
				if (result != null && typeOptions.contains(result)) {
					return result;
				}
			}
		}
		return CreateTypeOptions.super.getDefaultType(contextModel, typeOptions);
	}

	@Override
	public boolean supportsContext(Object contextModel) {
		for (CreateTypeOptions option : _options) {
			if (option.supportsContext(contextModel)) {
				return true;
			}
		}
		return false;
	}

}
