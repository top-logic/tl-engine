/*
 * SPDX-FileCopyrightText: 2018 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.annotate.ui;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.DefaultContainer;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.util.InAppClassifierConstants;
import com.top_logic.layout.form.values.edit.InAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.AcceptableClassifiers;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.model.annotate.TLAttributeAnnotation;
import com.top_logic.model.config.TLTypeAnnotation;

/**
 * {@link TLAttributeAnnotation} to specify a CSS class to be consistently set for all input
 * elements generated for the annotated attribute.
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@TagName("css-class")
@InApp(classifiers = { InAppClassifierConstants.FORM_RELEVANT })
public interface TLCssClass extends TLAttributeAnnotation, TLTypeAnnotation {

	/** @see #getValue() */
	String VALUE = "value";

	/** @see #getOverride() */
	String OVERRIDE = "override";

	/**
	 * The CSS class to set on input elements for the annotated attribute.
	 * 
	 * <p>
	 * There are a number of pre-defined CSS classes for highlighting:
	 * </p>
	 * 
	 * <ul>
	 * <li><code>tl-info</code></li>
	 * <li><code>tl-success</code></li>
	 * <li><code>tl-warning</code></li>
	 * <li><code>tl-danger</code></li>
	 * <li><code>tl-debug</code></li>
	 * <li><code>tl-accent-1</code></li>
	 * <li><code>tl-accent-2</code></li>
	 * <li><code>tl-accent-3</code></li>
	 * </ul>
	 * 
	 * <p>
	 * All these classes can be combined with the class <code>tl-lighter</code> to make the
	 * highlighting less prominent.
	 * </p>
	 */
	@Name(VALUE)
	@Nullable
	@Label("Static CSS class")
	String getValue();

	/**
	 * @see #getValue()
	 */
	void setValue(String value);

	/**
	 * When true, the specified CSS class replaces the default classes of a classic display of the
	 * attribute instead of being added to them: the classes a table column of a layout component
	 * gets from the type of its values, like <code>tblRight</code> aligning the numbers of a numeric
	 * attribute.
	 *
	 * <p>
	 * A display without such default classes carries the specified class whatever this option
	 * says: a table of a view aligns the content of a column by the alignment the column declares,
	 * not by a CSS class.
	 * </p>
	 *
	 * @see #getValue()
	 */
	@Name(OVERRIDE)
	@Label("CSS class override")
	boolean getOverride();

	/**
	 * @see #getOverride()
	 */
	void setOverride(boolean value);

	/**
	 * Algorithm to compute a CSS class for some value of the annotated attribute.
	 * 
	 * <p>
	 * If not given or if the algorithm return <code>null</code>, the static CSS class is used.
	 * </p>
	 */
	@DefaultContainer
	@Options(fun = InAppImplementations.class)
	@AcceptableClassifiers({})
	PolymorphicConfiguration<? extends CssClassProvider> getDynamicCssClass();

}
