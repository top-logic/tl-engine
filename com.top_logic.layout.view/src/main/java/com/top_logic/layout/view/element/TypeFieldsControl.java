/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewFunctions;
import com.top_logic.layout.view.ViewLoader;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.FormModelListener;
import com.top_logic.layout.view.form.TLFormView;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.util.TLModelUtil;

/**
 * The control of a {@link TypeFieldsElement}: shows the fields matching the type of the object of
 * a form, and builds them anew when the form shows an object of another type.
 *
 * <p>
 * The content for an annotated type is a {@link ReferenceElement} embedding the view file of its
 * {@link TLFormView}, which renders a placeholder for a view file that cannot be loaded, and binds
 * the {@link TLFormView#getSelfChannel() self channel} of the annotation to the object of the form.
 * The
 * content for a type without such an annotation is the view {@link ViewFunctions#fields(TLClass, TLClass)}
 * generates. Both are built in a context sharing the form, so that their fields edit the form's
 * object.
 * </p>
 */
public class TypeFieldsControl extends ReactContentSwapControl implements FormModelListener {

	/**
	 * Segment of the {@link ViewContext#getPersonalizationKey() personalization key} under which
	 * the content of a type is built, followed by the qualified name of the type.
	 */
	private static final String TYPE_FIELDS_SEGMENT = "typeFields";

	private final FormModel _formModel;

	/** The type the shown content was built for. */
	private TLStructuredType _shownType;

	/**
	 * Creates a {@link TypeFieldsControl}.
	 *
	 * @param context
	 *        The context of the element, holding the form.
	 * @param formModel
	 *        The form whose object decides the shown fields.
	 */
	public TypeFieldsControl(ViewContext context, FormModel formModel) {
		super(context);
		_formModel = formModel;
		formModel.addFormModelListener(this);
		addCleanupAction(() -> _formModel.removeFormModelListener(this));
		update();
	}

	@Override
	public void onFormStateChanged(FormModel source) {
		update();
	}

	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		update();
	}

	private void update() {
		if (isDisposed()) {
			return;
		}
		TLObject object = _formModel.getCurrentObject();
		TLStructuredType type = object == null ? null : object.tType();
		if (hasContent() && type == _shownType) {
			// The content of the same type shows the new object by itself.
			return;
		}
		if (isDisplayPending()) {
			dropContent();
			return;
		}
		_shownType = type;

		showContent(content(type), contentContext(type), null);
	}

	private ViewContext contentContext(TLStructuredType type) {
		ViewContext context = getViewContext().childContext(TYPE_FIELDS_SEGMENT);
		return type == null ? context : context.childContext(TLModelUtil.qualifiedName(type));
	}

	/**
	 * The elements showing the fields of an object of the given type.
	 */
	private static List<UIElement> content(TLStructuredType type) {
		if (!(type instanceof TLClass clazz)) {
			return List.of();
		}
		TLFormView formView = clazz.getAnnotation(TLFormView.class);
		if (formView != null) {
			return List.of(ReferenceElement.of(formView));
		}
		try {
			return List.of(ViewLoader.instantiateView(ViewFunctions.fields(clazz, null)));
		} catch (ConfigurationException ex) {
			throw new IllegalStateException("The fields of a type cannot be instantiated: " + type, ex);
		}
	}

}
