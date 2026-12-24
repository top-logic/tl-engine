/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.model.provider;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;

import com.top_logic.basic.Logger;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.CommaSeparatedStrings;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Container;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Hidden;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.container.ConfigPart;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.model.TLClassifier;
import com.top_logic.model.TLEnumeration;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.provider.DefaultProvider;
import com.top_logic.model.util.TLModelUtil;

/**
 * {@link DefaultProvider} for {@link TLStructuredTypePart} of type {@link TLTypeKind#ENUMERATION
 * enumeration}.
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
@InApp(priority = 100)
@TargetType(value = TLTypeKind.ENUMERATION)
public class EnumDefaultProvider implements DefaultProvider, ConfiguredInstance<EnumDefaultProvider.Config> {

	/**
	 * Configuration of an {@link EnumDefaultProvider}.
	 * 
	 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
	 */
	@TagName("classifier")
	public interface Config extends PolymorphicConfiguration<EnumDefaultProvider>, ConfigPart {

		/** Configuration name of the value of {@link #getAnnotation}. */
		String ANNOTATION_NAME = "annotation";

		/**
		 * The {@link TLModelUtil#qualifiedName(com.top_logic.model.TLModelPart) qualified name} of
		 * the default {@link TLClassifier}.
		 */
		@Mandatory
		@Format(CommaSeparatedStrings.class)
		List<String> getValue();

		/**
		 * {@link TLAnnotation} container of this {@link Config}.
		 */
		@Container
		@Hidden
		@Name(ANNOTATION_NAME)
		TLAnnotation getAnnotation();
	}

	private final Config _config;

	/**
	 * Creates a new {@link EnumDefaultProvider} from the given configuration.
	 * 
	 * @param context
	 *        {@link InstantiationContext} to instantiate sub configurations.
	 * @param config
	 *        Configuration for this {@link EnumDefaultProvider}.
	 */
	public EnumDefaultProvider(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public Object createDefault(Object context, TLStructuredTypePart attribute) {
		List<TLClassifier> resolvedParts;
		try {
			TLEnumeration type = (TLEnumeration) attribute.getType();
			boolean multiple = attribute.isMultiple();
			resolvedParts = resolveClassifiers(type, multiple, getConfig().getValue());
			if (AttributeOperations.isCollectionValued(attribute)) {
				if (!attribute.isOrdered()) {
					return new HashSet<>((Collection<?>) resolvedParts);
				}
			} else {
				if (resolvedParts.size() != 1) {
					Logger.error("Expected exactly one classifier as default for attribute '" + attribute + "'.",
						EnumDefaultProvider.class);
					return null;
				}
				return resolvedParts.get(0);
			}
		} catch (ConfigurationException ex) {
			errorInvalidDefault(attribute, ex);
			resolvedParts = null;
		} catch (RuntimeException ex) {
			// Part does not longer exists.
			resolvedParts = null;
		}
		return resolvedParts;
	}

	static void errorInvalidDefault(Object attribute, ConfigurationException ex) {
		Logger.error("Invalid default configuration in '" + attribute + "'.", ex, EnumDefaultProvider.class);
	}

	static List<TLClassifier> resolveClassifiers(TLEnumeration type, boolean multiple,
			Collection<String> localOrQualifiedNames) throws ConfigurationException {
		List<TLClassifier> result = new ArrayList<>();
		for (String name : localOrQualifiedNames) {
			result.add(resolveClassifier(type, name));

			if (!multiple) {
				// For safety reasons in case of inconsistent data.
				break;
			}
		}
		return result;
	}

	static TLClassifier resolveClassifier(TLEnumeration type, String localOrQualifiedName)
			throws ConfigurationException {
		// Note: The classifier can be encoded as qualified name for legacy compatibility.
		int sep = localOrQualifiedName.indexOf(TLModelUtil.QUALIFIED_NAME_PART_SEPARATOR);
		String localName = sep >= 0 ? localOrQualifiedName.substring(sep + 1) : localOrQualifiedName;

		return TLModelUtil.resolvePart(type, localName);
	}

	@Override
	public Config getConfig() {
		return _config;
	}

}

