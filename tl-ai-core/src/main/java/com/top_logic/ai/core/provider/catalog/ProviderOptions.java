/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.core.provider.catalog;

import java.util.ArrayList;
import java.util.List;

import com.top_logic.ai.core.provider.I18NConstants;
import com.top_logic.ai.core.provider.LLMProviderConfig;
import com.top_logic.ai.core.provider.LLMProviderService;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.customization.AnnotationCustomizations;
import com.top_logic.basic.func.Function0;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.values.DeclarativeFormOptions;
import com.top_logic.layout.form.values.ImplOptionMapping;
import com.top_logic.layout.form.values.PropertyOptions;
import com.top_logic.layout.form.values.edit.OptionMapping;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.provider.label.ClassLabelProvider;
import com.top_logic.util.Resources;

/**
 * The options of adding a provider to {@link LLMProviderService.Config#getProviders()}: the
 * providers of the model catalog that a provider class serves, and a provider of each provider
 * class, configured from scratch.
 *
 * <p>
 * The provider classes are the implementation classes the property offers without options (see
 * {@link PropertyOptions#implementationOptions(AnnotationCustomizations, PropertyDescriptor)}). A catalog
 * provider is offered as {@link CatalogProviderTemplate} with the first class that serves it, see
 * {@link CatalogProviderTemplate#of(CatalogProvider, java.util.Collection)}; the catalog is the one
 * the running {@link LLMProviderService} applies.
 * </p>
 *
 * @see Mapping
 * @see Labels
 */
public class ProviderOptions extends Function0<List<?>> {

	private final AnnotationCustomizations _customizations;

	private final PropertyDescriptor _property;

	/**
	 * Creates {@link ProviderOptions} for the property of the given options.
	 */
	@CalledByReflection
	public ProviderOptions(DeclarativeFormOptions options) {
		_customizations = options.getCustomizations();
		_property = options.getProperty();
	}

	@Override
	public List<?> apply() {
		List<Class<?>> classes = PropertyOptions.implementationOptions(_customizations, _property);
		List<Object> result = new ArrayList<>(classes);
		LLMProviderService service = LLMProviderService.getInstance();
		if (service != null) {
			for (CatalogProvider provider : service.catalogProviders()) {
				CatalogProviderTemplate template = CatalogProviderTemplate.of(provider, classes);
				if (template != null) {
					result.add(template);
				}
			}
		}
		return result;
	}

	/**
	 * {@link OptionMapping} of {@link ProviderOptions}: a provider class becomes an empty
	 * configuration of it, a {@link CatalogProviderTemplate} the configuration it
	 * {@link CatalogProviderTemplate#create() creates}.
	 */
	public static class Mapping implements OptionMapping {

		@Override
		public Object toSelection(Object option) {
			if (option instanceof CatalogProviderTemplate template) {
				return template.create();
			}
			return ImplOptionMapping.INSTANCE.toSelection(option);
		}

		/**
		 * For a {@link CatalogProviderTemplate}, its {@link CatalogProviderTemplate#preview()
		 * configuration without asking the provider}.
		 */
		@Override
		public Object previewSelection(Object option) {
			if (option instanceof CatalogProviderTemplate template) {
				return template.preview();
			}
			return toSelection(option);
		}

		/**
		 * The implementation class of the given provider configuration, where it is among the
		 * options.
		 */
		@Override
		public Object asOption(Iterable<?> allOptions, Object selection) {
			if (selection instanceof PolymorphicConfiguration<?> config) {
				Class<?> implementation = config.getImplementationClass();
				for (Object option : allOptions) {
					if (option == implementation) {
						return option;
					}
				}
			}
			return null;
		}
	}

	/**
	 * Labels of the options of {@link ProviderOptions}: a {@link CatalogProviderTemplate} by the
	 * {@link CatalogProvider#name() name of its provider}, a provider class as a custom provider of
	 * that class.
	 */
	public static class Labels implements LabelProvider {

		@Override
		public String getLabel(Object object) {
			if (object instanceof CatalogProviderTemplate template) {
				return template.provider().name();
			}
			if (object instanceof Class<?> type && LLMProviderConfig.class.isAssignableFrom(type)) {
				return Resources.getInstance()
					.getString(I18NConstants.CUSTOM_PROVIDER__TYPE.fill(ClassLabelProvider.plainLabel(type)));
			}
			return MetaLabelProvider.INSTANCE.getLabel(object);
		}
	}
}
