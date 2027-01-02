/*
 * SPDX-FileCopyrightText: 2022 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.util;

import java.util.Collection;
import java.util.Map;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.defaults.NullDefault;
import com.top_logic.model.ModelKind;
import com.top_logic.model.TLModelPart;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.AnnotatedConfig;
import com.top_logic.model.annotate.ConfigType;
import com.top_logic.model.annotate.TLAnnotation;
import com.top_logic.model.annotate.TLSearchRelevant;
import com.top_logic.model.io.AttributeValueBinding;
import com.top_logic.model.io.annotation.TLExportBinding;

/**
 * Default annotations for attributes and types of a certain kind.
 * 
 * <p>
 * The kind of an attribute or a type is the value of its {@link ConfigType} annotation. The
 * annotations of the kind apply, unless the attribute or type is annotated itself. They are read
 * from the section {@link Config} in the <code>configs</code> of the application configuration, which
 * each module can extend.
 * </p>
 * 
 * @author <a href="mailto:daniel.busche@top-logic.com">Daniel Busche</a>
 */
public class AttributeSettings {

	/**
	 * Kind of an enumeration without {@link ConfigType} annotation.
	 */
	public static final String CLASSIFICATION = "CLASSIFICATION";

	/**
	 * Section of the application configuration with the {@link AttributeSettings}.
	 */
	public interface Config extends ConfigurationItem {

		/** @see #getAttributeSettings() */
		String ATTRIBUTE_SETTINGS = "attribute-settings";

		/**
		 * The settings by the kind of attributes they apply to.
		 */
		@Name(ATTRIBUTE_SETTINGS)
		@Key(AttributeSetting.CONFIG_NAME)
		Map<String, AttributeSetting> getAttributeSettings();

	}

	/**
	 * Settings of one kind of attributes.
	 */
	public interface AttributeSetting extends AnnotatedConfig<TLAnnotation> {

		/** @see #getConfigName() */
		String CONFIG_NAME = "config-name";

		/** @see #getLegacyTypeCode() */
		String LEGACY_TYPE_CODE = "legacy-type-code";

		/**
		 * The kind of attributes, see {@link ConfigType#getValue()}.
		 */
		@Name(CONFIG_NAME)
		@Mandatory
		String getConfigName();

		/**
		 * The number that identifies the kind of attributes in code that distinguishes attributes
		 * by numbers.
		 * 
		 * @deprecated Use the type of the attribute.
		 */
		@Deprecated
		@Name(LEGACY_TYPE_CODE)
		@NullDefault
		Integer getLegacyTypeCode();

		/**
		 * The default annotations.
		 */
		@Override
		@DefaultContainer
		Collection<TLAnnotation> getAnnotations();

	}

	private AttributeSettings() {
		// Static access only.
	}

	/**
	 * The settings of the given kind of attributes, or <code>null</code> if there are none.
	 */
	public static AttributeSetting getSetting(String configType) {
		return ApplicationConfig.getInstance().getConfig(Config.class).getAttributeSettings().get(configType);
	}

	/**
	 * Configured annotation for the given {@link TLStructuredTypePart} of the given annotation
	 * type.
	 * 
	 * @param annotationInterface
	 *        Class of the annotation that is desired.
	 * @param part
	 *        {@link TLStructuredTypePart} to get configured annotation from.
	 * 
	 * @return The configured annotation for the given part. May be <code>null</code>.
	 */
	public static <T extends TLAnnotation> T getConfiguredPartAnnotation(Class<T> annotationInterface,
			TLStructuredTypePart part) {
		if (annotationInterface == ConfigType.class) {
			// Avoid infinite recursion: The annotation selects the settings.
			return null;
		}
		ConfigType annotation = part.getAnnotation(ConfigType.class);
		return annotation == null ? null : getSettingAnnotation(annotationInterface, annotation.getValue());
	}

	/**
	 * Configured annotation for the given {@link TLType} of the given annotation type.
	 * 
	 * @param annotationInterface
	 *        Class of the annotation that is desired.
	 * @param type
	 *        {@link TLType} to get configured annotation from.
	 * 
	 * @return The configured annotation for the given type. May be <code>null</code>.
	 */
	public static <T extends TLAnnotation> T getConfiguredTypeAnnotation(Class<T> annotationInterface, TLType type) {
		if (annotationInterface == ConfigType.class) {
			// Avoid infinite recursion: The annotation selects the settings.
			return null;
		}
		String configType = getConfigType(type);
		return configType == null ? null : getSettingAnnotation(annotationInterface, configType);
	}

	private static <T extends TLAnnotation> T getSettingAnnotation(Class<T> annotationInterface, String configType) {
		AttributeSetting setting = getSetting(configType);
		return setting == null ? null : setting.getAnnotation(annotationInterface);
	}

	/**
	 * The kind of attributes of the given type, or <code>null</code> if the type defines none.
	 */
	public static String getConfigType(TLType type) {
		ConfigType annotation = type.getAnnotation(ConfigType.class);
		if (annotation != null) {
			return annotation.getValue();
		}
		return type.getModelKind() == ModelKind.ENUMERATION ? CLASSIFICATION : null;
	}

	/**
	 * The {@link AttributeValueBinding} of the given attribute or type, or <code>null</code> if none
	 * is defined.
	 * 
	 * @param context
	 *        The {@link InstantiationContext} to instantiate the binding.
	 */
	public static AttributeValueBinding<?> getExportBinding(InstantiationContext context, TLModelPart part) {
		TLExportBinding annotation = part.getAnnotation(TLExportBinding.class);
		return annotation == null ? null : context.getInstance(annotation.getImpl());
	}

	/**
	 * Whether the given attribute should be visible in search contexts.
	 */
	public static boolean isSearchRelevant(TLStructuredTypePart part) {
		TLSearchRelevant annotation = part.getAnnotation(TLSearchRelevant.class);
		return annotation == null || annotation.getValue();
	}

}
