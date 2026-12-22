/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.configedit;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.config.ConfigurationChange;
import com.top_logic.basic.config.ConfigurationChange.Kind;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.ConfigurationListener;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.PropertyKind;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.values.edit.editor.AbstractEditor;

/**
 * A {@link AbstractFieldModel} that binds to a single {@link PropertyDescriptor} on a
 * {@link ConfigurationItem}.
 *
 * <p>
 * Reads and writes go through the configuration API ({@link ConfigurationItem#value(PropertyDescriptor)} /
 * {@link ConfigurationItem#update(PropertyDescriptor, Object)}). External changes to the
 * configuration are propagated to {@link com.top_logic.layout.form.model.FieldModelListener}s via
 * a {@link ConfigurationListener}.
 * </p>
 *
 * <p>
 * A {@link Number} arriving through {@link #setValue(Object)} is coerced to the property's exact
 * numeric type first (a control such as a number input hands back a plain {@link Double},
 * whatever the property's own type is). A value that would lose information in that conversion
 * (a fractional value for an integral property) is rejected as an {@link #getInputError() input
 * error} instead of being truncated silently.
 * </p>
 *
 * <p>
 * A {@link PropertyDescriptor#isMandatory() mandatory} property without a value is an empty field:
 * {@link #getValue()} is {@code null}, although {@link ConfigurationItem#value(PropertyDescriptor)}
 * answers a substitute for it, e.g. the first constant of an enum. The substitute is no value
 * anybody entered: {@link ConfigValidation} reports the property as missing. Entering just that
 * value stores it like any other.
 * </p>
 */
public class ConfigFieldModel extends AbstractFieldModel implements ConfigurationListener {

	private final ConfigurationItem _config;

	private final PropertyDescriptor _property;

	private ConfigurationItem _formModel;

	/**
	 * Creates a {@link ConfigFieldModel}.
	 *
	 * @param config
	 *        The configuration item to bind to.
	 * @param property
	 *        The property of the configuration item.
	 */
	public ConfigFieldModel(ConfigurationItem config, PropertyDescriptor property) {
		super(enteredValue(config, property));
		_config = config;
		_property = property;
		setMandatory(property.isMandatory() || isTechnicallyMandatory(property));
		setNullable(property.isNullable());
		config.addConfigurationListener(property, this);
	}

	/**
	 * Whether the given property must have a value entered even though it carries no explicit
	 * {@link PropertyDescriptor#isMandatory() @Mandatory} annotation, because it cannot actually
	 * hold {@code null}.
	 *
	 * <p>
	 * Mirrors {@link AbstractEditor#isTechnicallyMandatory(PropertyDescriptor)}, the same rule the
	 * classic declarative form already applies: a {@link PropertyDescriptor#isNullable() non-nullable}
	 * property must have a value, with the same exceptions - {@link String} (the empty string is
	 * itself a legitimate empty input), {@code boolean} (cannot be entered empty), and a collection
	 * ({@link List}, {@link Map}, {@link Set} - not nullable, but may be empty). The collection
	 * exception is checked twice, once by {@link PropertyKind} ({@link PropertyKind#ARRAY},
	 * {@link PropertyKind#LIST}, {@link PropertyKind#MAP}) and once by Java type, because a
	 * property with its own {@link PropertyDescriptor#getValueProvider() value provider} (e.g.
	 * {@code List<String>} with {@code @Format(CommaSeparatedStrings.class)}, as used by
	 * {@code StringEndingFilter.Config#getAllowedEndings()}) is classified {@link PropertyKind#PLAIN},
	 * not {@code LIST}, so only the type check catches it. Keep this method in step with
	 * {@code AbstractEditor#isTechnicallyMandatory(PropertyDescriptor)} if that rule ever changes.
	 * </p>
	 */
	static boolean isTechnicallyMandatory(PropertyDescriptor property) {
		switch (property.kind()) {
			case ARRAY:
			case LIST:
			case MAP:
				return false;

			default:
				Class<?> type = property.getType();
				return !property.isNullable() && type != String.class && type != boolean.class
					&& type != List.class && type != Map.class && type != Set.class;
		}
	}

	/**
	 * The value of the given property, {@code null} for a {@link PropertyDescriptor#isMandatory()
	 * mandatory} property that is not {@link ConfigurationItem#valueSet(PropertyDescriptor) set}.
	 *
	 * <p>
	 * Two kinds of properties have no {@code null} to show and answer the value of the configuration
	 * also while they are not set: a {@code boolean}, whose checkbox is either checked or not, and a
	 * collection, whose empty value is the empty collection.
	 * </p>
	 */
	private static Object enteredValue(ConfigurationItem config, PropertyDescriptor property) {
		Object value = config.value(property);
		if (!property.isMandatory() || config.valueSet(property)) {
			return value;
		}
		Class<?> type = property.getType();
		boolean alwaysHasValue = type == boolean.class || type.isArray()
			|| value instanceof Collection<?> || value instanceof Map<?, ?>;
		return alwaysHasValue ? value : null;
	}

	@Override
	public Object getValue() {
		return enteredValue(_config, _property);
	}

	@Override
	public void setValue(Object value) {
		if (value == null && isTechnicallyMandatory(_property)) {
			// A control such as the number input hands back null for an empty entry, whatever
			// the property's own type is - the same empty input a String property is allowed to
			// keep. Report it as a field error instead of forwarding it to
			// ConfigurationItem#update(PropertyDescriptor, Object), which rejects null for a
			// primitive property with a technical exception the user cannot make sense of.
			setError(I18NConstants.ERROR_VALUE_REQUIRED);
			return;
		}

		if (value instanceof Number number) {
			Object coerced = coerceNumber(number, _property.getType());
			if (coerced == REJECTED_NUMBER) {
				setError(I18NConstants.ERROR_INVALID_VALUE__VALUE.fill(value));
				return;
			}
			value = coerced;
		}

		// Clear a previously rejected value's error before the redundant-write guard below can
		// return early: re-entering the value the property already holds is itself well-formed
		// input and must not leave a stale error on display next to a now-valid value.
		setError(null);

		Object oldValue = getValue();
		if (Objects.equals(oldValue, value)) {
			return;
		}
		if (oldValue == null && _property.isMandatory() && StringServices.EMPTY_STRING.equals(value)) {
			// An empty text entered into an empty mandatory field enters nothing.
			return;
		}
		// A validation verdict describes the value it was passed. This is a different value, so the
		// verdict no longer describes anything on display; the next check speaks for the new one.
		// The warnings go with it: they were said about the value the field no longer holds.
		setModelValidationError(null);
		setModelValidationWarnings(Collections.emptyList());
		_config.update(_property, value);
		// The ConfigurationListener callback (onChange) fires the FieldModelListener notification.
	}

	/**
	 * Sentinel returned by {@link #coerceNumber(Number, Class)} for a value that cannot be
	 * converted to the target type without losing information.
	 */
	private static final Object REJECTED_NUMBER = new Object();

	/**
	 * {@code 2^63}, the exclusive upper bound for a {@code double} that fits into a {@code long}.
	 *
	 * <p>
	 * {@link Long#MAX_VALUE} itself is not representable as a {@code double}: casting it rounds up
	 * to this value, so comparing against the cast bound would accept one value too many.
	 * </p>
	 */
	private static final double TWO_POW_63 = 0x1p63;

	/**
	 * Converts the given number to the given numeric property type, or answers
	 * {@link #REJECTED_NUMBER} if that conversion would lose information - a fractional value for
	 * an integral type, or a value outside the target type's range.
	 *
	 * <p>
	 * A control such as a number input hands back whichever {@link Number} its format produces - a
	 * {@link Long} for a whole number, a {@link Double} for a fractional one - regardless of the
	 * property's own numeric type, which the control does not know. The value is therefore coerced
	 * here, where the exact {@link PropertyDescriptor#getType() property type} is known.
	 * </p>
	 *
	 * <p>
	 * Only the numeric types the configuration framework natively supports as a {@code PLAIN}
	 * property are handled ({@code byte}, {@code short}, {@code int}, {@code long}, {@code float},
	 * {@code double}, and their wrapper classes - see {@code BuiltInFormats.VALUE_PROVIDER_BY_TYPE}
	 * in {@code com.top_logic.basic.config.format}). {@code BigInteger}/{@code BigDecimal} have no
	 * built-in value provider there and are not handled. A number for any other type is passed
	 * through unchanged, leaving the existing type check in
	 * {@code PropertyDescriptorImpl#checkExpectedType} to reject it as before.
	 * </p>
	 */
	private static Object coerceNumber(Number value, Class<?> type) {
		Class<?> wrapper = wrapperType(type);
		if (wrapper == value.getClass()) {
			// Already the expected type.
			return value;
		}
		if (wrapper == Float.class) {
			return Float.valueOf(value.floatValue());
		}
		if (wrapper == Double.class) {
			return Double.valueOf(value.doubleValue());
		}
		if (wrapper == Integer.class || wrapper == Long.class || wrapper == Short.class || wrapper == Byte.class) {
			double asDouble = value.doubleValue();
			if (asDouble != Math.rint(asDouble) || Double.isInfinite(asDouble)) {
				// A fractional value would be truncated: reject rather than silently lose the
				// digits the user typed.
				return REJECTED_NUMBER;
			}
			if (wrapper == Long.class) {
				// Long's bounds are not exactly representable as a double: (double) Long.MAX_VALUE
				// rounds up to 2^63, so the upper bound is exclusive.
				if (asDouble < -TWO_POW_63 || asDouble >= TWO_POW_63) {
					return REJECTED_NUMBER;
				}
				return Long.valueOf(value.longValue());
			}
			// Narrowing past the target's range loses just as much as truncating a fraction does,
			// and does it less visibly: Number#intValue() saturates at the boundary while
			// Number#shortValue()/#byteValue() wrap around, so 70000 would be stored as 4464.
			if (wrapper == Integer.class) {
				if (asDouble < Integer.MIN_VALUE || asDouble > Integer.MAX_VALUE) {
					return REJECTED_NUMBER;
				}
				return Integer.valueOf(value.intValue());
			}
			if (wrapper == Short.class) {
				if (asDouble < Short.MIN_VALUE || asDouble > Short.MAX_VALUE) {
					return REJECTED_NUMBER;
				}
				return Short.valueOf(value.shortValue());
			}
			if (asDouble < Byte.MIN_VALUE || asDouble > Byte.MAX_VALUE) {
				return REJECTED_NUMBER;
			}
			return Byte.valueOf(value.byteValue());
		}
		// Not a numeric property type this model coerces (e.g. BigInteger/BigDecimal, which the
		// configuration framework does not support as a PLAIN property type in the first place).
		return value;
	}

	/**
	 * The wrapper class for the given type, or the type itself if it already is not a primitive.
	 */
	private static Class<?> wrapperType(Class<?> type) {
		if (type == int.class) {
			return Integer.class;
		}
		if (type == long.class) {
			return Long.class;
		}
		if (type == short.class) {
			return Short.class;
		}
		if (type == byte.class) {
			return Byte.class;
		}
		if (type == float.class) {
			return Float.class;
		}
		if (type == double.class) {
			return Double.class;
		}
		return type;
	}

	@Override
	public void onChange(ConfigurationChange change) {
		if (change.getKind() == Kind.SET) {
			fireValueChanged(change.getOldValue(), newValue(change));
		}
	}

	/**
	 * The value the property has after the given change, {@code null} if the change was a
	 * {@link ConfigurationItem#reset(PropertyDescriptor) reset} that left a mandatory property
	 * without a value.
	 */
	final Object newValue(ConfigurationChange change) {
		return _property.isMandatory() && !_config.valueSet(_property)
			? enteredValue(_config, _property)
			: change.getNewValue();
	}

	/**
	 * The property this model is bound to.
	 */
	public PropertyDescriptor getProperty() {
		return _property;
	}

	/**
	 * What is being edited as a whole, or the bound item itself if nobody said otherwise.
	 *
	 * <p>
	 * Needed by an option function or mapping of this model's property that looks outwards; it
	 * cannot be derived from {@link #getConfig()}, see
	 * {@link ConfigPropertyOptions#optionProvider(ConfigurationItem, PropertyDescriptor)}.
	 * </p>
	 */
	public ConfigurationItem getFormModel() {
		return _formModel == null ? _config : _formModel;
	}

	/** @see #getFormModel() */
	public void setFormModel(ConfigurationItem formModel) {
		_formModel = formModel;
	}

	/**
	 * The configuration item this model is bound to.
	 */
	public ConfigurationItem getConfig() {
		return _config;
	}

	/**
	 * Detaches this model from the configuration by removing the listener.
	 */
	public void detach() {
		_config.removeConfigurationListener(_property, this);
	}
}
