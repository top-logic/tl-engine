/*
 * SPDX-FileCopyrightText: 2021 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.struct;

import static com.top_logic.model.search.expr.CallReference.*;
import static com.top_logic.model.search.expr.SearchExpression.*;
import static com.top_logic.model.search.expr.WithFlatMapSemantics.*;

import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Collectors;

import com.top_logic.basic.ExceptionUtil;
import com.top_logic.basic.Logger;
import com.top_logic.basic.config.ConfigurationDescriptor;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationValueProvider;
import com.top_logic.basic.config.DefaultConfigConstructorScheme;
import com.top_logic.basic.config.DefaultConfigConstructorScheme.Factory;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.internal.ItemFactory;
import com.top_logic.util.error.TopLogicException;

/**
 * Transforms a JSON object to a configuration type.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class ToConfig {

	/**
	 * Creates the configuration described by the given JSON object, or a list of configurations for a
	 * list of JSON objects.
	 */
	public static Object toConfig(Object json, String className, String intfName) {

		Class<?> intf;
		if (intfName == null) {
			if (className == null) {
				throw new TopLogicException(I18NConstants.ERROR_EITHER_INTERFACE_OR_CLASS__EXPR.fill(CALL));
			}

			Class<?> implType = lookupClass(className);
			Factory factory = getFactory(implType);
			intf = factory.getConfigurationInterface();
		} else {
			intf = lookupClass(intfName);
		}

		ItemFactory factory = TypedConfiguration.getConfigurationDescriptor(intf).factory();

		return evalPotentialFlatMap(json, value -> toItem(factory, asMap(CALL, value)));
	}

	private static Object toItem(ItemFactory factory, Map<?, ?> json) {
		ConfigurationItem item = factory.createNew();
		for (Entry<?, ?> entry : json.entrySet()) {
			String propertyName = entry.getKey().toString();
			PropertyDescriptor property = item.descriptor().getProperty(propertyName);
			if (property == null) {
				if (!propertyName.startsWith("$")) {
					Logger.warn("No such property '" + propertyName + "' in "
						+ item.descriptor().getConfigurationInterface().getName() + ".", ToConfig.class);
				}
				continue;
			}
			switch (property.kind()) {
				case PLAIN: {
					Object value = entry.getValue();
					Object parsedValue;
					if (value == null) {
						parsedValue = null;
					} else {
						parsedValue = parse(property, value.toString());
					}
					item.update(property, parsedValue);
					break;
				}

				case COMPLEX:
					Object value = entry.getValue();
					item.update(property, value);
					break;

				case ITEM: {
					Object jsonValue = entry.getValue();
					Object itemValue = toInnerItem(property, jsonValue);
					item.update(property, itemValue);
					break;
				}

				case ARRAY:
				case LIST:
				case MAP: {
					List<?> jsonList = asList(entry.getValue());
					List<?> itemList =
						jsonList.stream().map(x -> toInnerItem(property, x))
							.collect(Collectors.toList());
					item.update(property, itemList);
					break;
				}

				case DERIVED:
				case REF:
					// Skip
			}
		}
		return item;
	}

	private static Object parse(PropertyDescriptor property, String value) {
		try {
			return property.getValueProvider().getValue(property.getPropertyName(), value);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_PARSING_CONFIGURATION_VALUE__PROP_VAL_MSG
					.fill(property, value, ExceptionUtil.reasonKey(ex)),
				ex);
		}
	}

	private static Object toInnerItem(PropertyDescriptor property, Object jsonValue) {
		Object rawValue = asSingleElement(CALL, jsonValue);
		if (rawValue instanceof CharSequence) {
			ConfigurationValueProvider<?> format = property.getValueProvider();
			if (format != null) {
				return parse(property, rawValue.toString());
			}
		}

		Map<?, ?> mapValue = (Map<?, ?>) rawValue;
		Object itemValue;
		if (mapValue == null) {
			itemValue = null;
		} else {
			String tagName = (String) mapValue.get("$tag");
			ConfigurationDescriptor elementDescriptor;
			if (tagName != null) {
				elementDescriptor = property.getElementDescriptor(tagName);
				if (elementDescriptor == null) {
					throw new IllegalArgumentException(
						"Tag name '" + tagName + "' not supported in contents of '" + property
							+ "'. The following tags are supported: " + property.getElementNames());
				}
			} else {
				String intfName = (String) mapValue.get("$intf");
				if (intfName == null) {
					String className = (String) mapValue.get("class");
					if (className == null) {
						elementDescriptor = property.getValueDescriptor();
					} else {
						Class<?> implType = lookupClass(className);
						Factory elementFactory = getFactory(implType);
						elementDescriptor = TypedConfiguration
							.getConfigurationDescriptor(elementFactory.getConfigurationInterface());
					}
				} else {
					elementDescriptor =
						TypedConfiguration.getConfigurationDescriptor(lookupClass(intfName));
				}
			}
			itemValue = toItem(elementDescriptor.factory(), mapValue);
		}
		return itemValue;
	}

	private static Factory getFactory(Class<?> implType) {
		try {
			return DefaultConfigConstructorScheme.getFactory(implType);
		} catch (ConfigurationException ex) {
			throw new TopLogicException(
				I18NConstants.ERROR_CREATING_CONFIGURATION__TYPE_MSG
					.fill(implType.getName(), ExceptionUtil.reasonKey(ex)), ex);
		}
	}

	private static Class<?> lookupClass(String name) {
		try {
			return Class.forName(name);
		} catch (ClassNotFoundException ex) {
			throw new TopLogicException(I18NConstants.ERROR_NO_SUCH_CLASS__NAME.fill(name));
		}
	}

}
