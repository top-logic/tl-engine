/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.constraint;

import java.text.DecimalFormat;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} ensuring that the text in the annotated attribute is a pattern of a
 * {@link DecimalFormat} with at least one digit.
 *
 * <p>
 * An empty value is accepted.
 * </p>
 */
@InApp
public class NumberPatternConstraint extends AbstractConfiguredInstance<NumberPatternConstraint.Config<?>>
		implements ConstraintCheck {

	/**
	 * Configuration options for {@link NumberPatternConstraint}.
	 */
	@TagName("number-pattern")
	public interface Config<I extends NumberPatternConstraint> extends PolymorphicConfiguration<I> {

		/**
		 * Whether a violation is reported as an error that prevents saving, or only as a warning
		 * displayed in the form.
		 */
		ConstraintType getType();

	}

	/**
	 * Creates a {@link NumberPatternConstraint} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public NumberPatternConstraint(InstantiationContext context, Config<?> config) {
		super(context, config);
	}

	@Override
	public ConstraintType type() {
		return getConfig().getType();
	}

	@Override
	public ResKey check(TLObject object, TLStructuredTypePart attribute) {
		return checkValue(object.tValue(attribute));
	}

	/**
	 * Checks whether the given value is a number pattern.
	 */
	public ResKey checkValue(Object value) {
		if (value instanceof String pattern && !pattern.isEmpty() && !isNumberPattern(pattern)) {
			return I18NConstants.ERROR_NO_NUMBER_PATTERN__VALUE.fill(pattern);
		}
		return null;
	}

	private static boolean isNumberPattern(String pattern) {
		if (pattern.indexOf('0') < 0 && pattern.indexOf('#') < 0) {
			// The format accepts a text without a place for digits, but its result is no number.
			return false;
		}
		try {
			new DecimalFormat(pattern);
			return true;
		} catch (IllegalArgumentException ex) {
			return false;
		}
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// No cross-attribute dependencies.
	}

}
