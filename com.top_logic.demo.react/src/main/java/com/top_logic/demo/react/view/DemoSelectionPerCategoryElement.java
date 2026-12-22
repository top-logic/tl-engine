/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.demo.react.view;

import java.util.List;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.form.AttributeRowSetBinding;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.RowSetEditor;

/**
 * {@link UIElement} presenting the parts of a composition as one multi-selection per category.
 *
 * <p>
 * Shows that an application builds its own presentation of a composition with the public
 * {@link RowSetEditor}, which edits the parts while the presentation shows them: each part of the {@link Config#getAttribute() composition}
 * stands for one category - its {@link Config#getKey() key} - and holds the options chosen in that
 * category - its {@link Config#getValues() values}. Instead of a table of the parts, the element
 * shows one multi-select field per category, labelled with the category, offering the options of
 * the category and showing the values of the part of that category. A category without a part
 * shows an empty selection.
 * </p>
 *
 * <p>
 * The parts are edited in the edit session of the enclosing form and saved or cancelled with it:
 * choosing the first option of a category creates its part, changing the choice writes the values
 * of the part, and taking back the last option removes the part. Outside the edit mode of the form
 * the fields are read only.
 * </p>
 *
 * <p>
 * The kind of the fields is the one of the {@link Config#getValues() values} attribute: its
 * annotations decide, e.g. a {@code <reference-display value="radio"/>} offers the options as
 * checkboxes.
 * </p>
 *
 * <pre>
 * &lt;demo-selection-per-category
 *     attribute="features"
 *     key="category"
 *     values="selection"
 *     keys="product -&gt; $product.get(`my.module:Product#categories`)"
 *     options="product -&gt; category -&gt; all($category)"
 * /&gt;
 * </pre>
 */
public class DemoSelectionPerCategoryElement implements UIElement {

	/**
	 * Configuration of a {@link DemoSelectionPerCategoryElement}.
	 */
	@TagName(Config.TAG_NAME)
	@TypeIcon("css:bi bi-ui-checks")
	public interface Config extends UIElement.Config {

		/** Tag name of the element in a view. */
		String TAG_NAME = "demo-selection-per-category";

		/** Configuration name of {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration name of {@link #getKey()}. */
		String KEY = "key";

		/** Configuration name of {@link #getValues()}. */
		String VALUES = "values";

		/** Configuration name of {@link #getKeys()}. */
		String KEYS = "keys";

		/** Configuration name of {@link #getOptions()}. */
		String OPTIONS = "options";

		@Override
		@ClassDefault(DemoSelectionPerCategoryElement.class)
		Class<? extends UIElement> getImplementationClass();

		/**
		 * The name of the composition of the form object whose parts are presented.
		 */
		@Name(ATTRIBUTE)
		@Mandatory
		String getAttribute();

		/**
		 * The name of the attribute of a part holding the category the part stands for.
		 */
		@Name(KEY)
		@Mandatory
		String getKey();

		/**
		 * The name of the multi-valued attribute of a part holding the options chosen in its
		 * category.
		 */
		@Name(VALUES)
		@Mandatory
		String getValues();

		/**
		 * The categories offered for the form object, each shown as a field of its own.
		 *
		 * <p>
		 * Without a function, every option of the {@link #getKey() key} attribute is a category.
		 * </p>
		 */
		@Name(KEYS)
		@Nullable
		PolymorphicConfiguration<? extends Keys> getKeys();

		/**
		 * The options offered in a category.
		 *
		 * <p>
		 * Without a function, every option of the {@link #getValues() values} attribute is offered
		 * in each category.
		 * </p>
		 */
		@Name(OPTIONS)
		@Nullable
		PolymorphicConfiguration<? extends Options> getOptions();
	}

	/**
	 * Function computing the categories offered for an object, see {@link Config#getKeys()}.
	 */
	public interface Keys {

		/**
		 * The categories offered for the given object, in the order their fields are shown.
		 *
		 * @param object
		 *        The object holding the composition; while it is edited, the buffer of the form,
		 *        which shows the values entered.
		 */
		List<?> keys(Object object);
	}

	/**
	 * Function computing the options offered in a category, see {@link Config#getOptions()}.
	 */
	public interface Options {

		/**
		 * The options offered in the given category, in the order they are shown.
		 *
		 * @param object
		 *        The object holding the composition; while it is edited, the buffer of the form.
		 * @param key
		 *        The category.
		 */
		List<?> options(Object object, Object key);
	}

	private final Config _config;

	private final Keys _keys;

	private final Options _options;

	/**
	 * Creates a {@link DemoSelectionPerCategoryElement} from configuration.
	 */
	@CalledByReflection
	public DemoSelectionPerCategoryElement(InstantiationContext context, Config config) {
		_config = config;
		_keys = context.getInstance(config.getKeys());
		_options = context.getInstance(config.getOptions());
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		FormModel formModel = context.getFormModel();
		if (formModel == null) {
			throw new IllegalStateException(
				"<" + Config.TAG_NAME + "> must be nested inside a form. No FormModel found in ViewContext.");
		}
		DemoSelectionPerCategoryControl control = new DemoSelectionPerCategoryControl(context, formModel,
			new AttributeRowSetBinding(_config.getAttribute()), _config.getKey(), _config.getValues(), _keys,
			_options);
		control.setCssClass(_config.getCssClass());
		control.init();
		return control;
	}

}
