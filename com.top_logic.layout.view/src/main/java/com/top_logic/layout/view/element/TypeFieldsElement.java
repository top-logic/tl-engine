/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewFunctions;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.TLFormView;

/**
 * The fields of a form matching the type of the form's object.
 *
 * <p>
 * If the class of the object or one of its generalizations names a view file with a
 * {@link TLFormView <code>&lt;form-view&gt;</code>} annotation, this view is embedded; the most
 * specific annotated type wins. Its fields edit the object of the form. Otherwise, a field is shown
 * for each attribute of the type, the inherited ones included, as {@link ViewFunctions#fields
 * viewFields(type)} writes them.
 * </p>
 *
 * <p>
 * When the form shows an object of another type, the content is built anew; for an object of the
 * same type it stays and its fields show the new object. Without an object, nothing is shown. The
 * element can be combined with other content of the form:
 * </p>
 *
 * <pre>
 * &lt;form input="item"&gt;
 *   &lt;field attribute="name"/&gt;
 *   &lt;type-fields/&gt;
 * &lt;/form&gt;
 * </pre>
 *
 * <p>
 * Must be nested inside a {@link FormElement}.
 * </p>
 *
 * @see TypeFieldsControl
 */
@InApp
public class TypeFieldsElement implements UIElement {

	/**
	 * Configuration for {@link TypeFieldsElement}.
	 */
	@TagName(Config.TAG_NAME)
	@TypeIcon("css:bi bi-ui-checks-grid")
	public interface Config extends UIElement.Config {

		/** Tag name of the element in a view configuration. */
		String TAG_NAME = "type-fields";

		@Override
		@ClassDefault(TypeFieldsElement.class)
		Class<? extends UIElement> getImplementationClass();
	}

	private final Config _config;

	/**
	 * Creates a new {@link TypeFieldsElement} from configuration.
	 */
	@CalledByReflection
	public TypeFieldsElement(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		FormModel formModel = context.getFormModel();
		if (formModel == null) {
			throw new IllegalStateException(
				"TypeFieldsElement must be nested inside a FormElement. No FormModel found in ViewContext.");
		}
		TypeFieldsControl result = new TypeFieldsControl(context, formModel);
		result.setCssClass(_config.getCssClass());
		return result;
	}

}
