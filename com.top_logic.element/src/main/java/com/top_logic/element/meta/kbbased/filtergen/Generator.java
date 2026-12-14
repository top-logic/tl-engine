/*
 * SPDX-FileCopyrightText: 2001 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.kbbased.filtergen;

import com.top_logic.basic.config.script.NoScriptImplementation;
import java.util.Comparator;

import com.top_logic.element.config.annotation.TLOptions;
import com.top_logic.basic.col.Equality;
import com.top_logic.element.meta.AttributeUpdate;
import com.top_logic.element.meta.form.EditContext;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.model.TLStructuredTypePart;

/**
 * Option provider for {@link TLStructuredTypePart}s.
 * 
 * @see TLOptions
 */
@NoScriptImplementation
public interface Generator {
    
    /**
	 * Generates a list of options to select from for the attribute being edited.
	 * 
	 * @param editContext
	 *        The current editing context (the abstraction for the attribute being edited).
	 * @return The available options.
	 * 
	 * @see AttributeUpdate#getAttribute()
	 * @see AttributeUpdate#getObject()
	 */
	OptionModel<?> generate(EditContext editContext);

	/**
	 * The order in which the {@link #generate(EditContext) options} must be displayed.
	 * 
	 * @return May be <code>null</code>. In that case the order of the options at the UI is
	 *         unspecified.
	 */
	default Comparator<?> getOptionOrder() {
		return null;
	}

	/**
	 * The order explicitly stated for the options, which therefore also applies to the values chosen
	 * from them where the attribute holds several and is not ordered.
	 * 
	 * <p>
	 * An order the options are only presented in because nothing else was asked for is not stated:
	 * the values then have the order of what they are, classifiers the one of their enumeration.
	 * </p>
	 * 
	 * @return The {@link #getOptionOrder()} where it is stated, <code>null</code> if no order is
	 *         stated.
	 */
	default Comparator<?> getStatedOrder() {
		Comparator<?> order = getOptionOrder();
		// The order keeping the options as they are generated does not sort anything.
		return order == Equality.INSTANCE ? null : order;
	}

	/**
	 * The labels the {@link #generate(EditContext) options} and the values chosen from them are
	 * displayed with.
	 * 
	 * <p>
	 * An option that is a plain value - a key stored as text, a number - is labeled by the value
	 * itself, unless its generator states a label of its own here.
	 * </p>
	 * 
	 * @return May be <code>null</code>. In that case an option is labeled the way any object is
	 *         labeled, see {@link com.top_logic.layout.provider.MetaLabelProvider}.
	 */
	default LabelProvider getOptionLabels() {
		return null;
	}

}