/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form.constraint;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.col.Sink;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.ResKey;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.TLRange;
import com.top_logic.model.annotate.util.ConstraintCheck;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.util.Pointer;

/**
 * {@link ConstraintCheck} ensuring that the number in the annotated attribute is greater than a
 * bound, which is itself not allowed.
 *
 * <p>
 * An empty value is accepted. A range including its bounds is declared with {@link TLRange}.
 * </p>
 */
@InApp
public class GreaterThanConstraint extends AbstractConfiguredInstance<GreaterThanConstraint.Config<?>>
		implements ConstraintCheck {

	/**
	 * Configuration options for {@link GreaterThanConstraint}.
	 */
	@TagName("greater-than")
	public interface Config<I extends GreaterThanConstraint> extends PolymorphicConfiguration<I> {

		/** @see #getBound() */
		String BOUND = "bound";

		/**
		 * The number the value must exceed.
		 */
		@Name(BOUND)
		double getBound();

		/**
		 * Whether a violation is reported as an error that prevents saving, or only as a warning
		 * displayed in the form.
		 */
		ConstraintType getType();

	}

	/**
	 * Creates a {@link GreaterThanConstraint} from configuration.
	 *
	 * @param context
	 *        The context for instantiating sub configurations.
	 * @param config
	 *        The configuration.
	 */
	@CalledByReflection
	public GreaterThanConstraint(InstantiationContext context, Config<?> config) {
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
	 * Checks the given value against the bound.
	 */
	public ResKey checkValue(Object value) {
		double bound = getConfig().getBound();
		if (value instanceof Number number && !(number.doubleValue() > bound)) {
			return I18NConstants.ERROR_VALUE_NOT_GREATER__BOUND_ACTUAL.fill(bound, number);
		}
		return null;
	}

	@Override
	public void traceDependencies(TLObject object, TLStructuredTypePart attribute, Sink<Pointer> trace,
			OverlayLookup overlays) {
		// No cross-attribute dependencies.
	}

}
