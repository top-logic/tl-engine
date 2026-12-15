/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.basic.exception.I18NException;
import com.top_logic.basic.exception.I18NFailure;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.basic.html.SafeHTML;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.util.Resources;

/**
 * A {@link ReactHtmlControl} displaying the HTML rendered from the value of a {@link FieldModel},
 * inserted into the page.
 *
 * <p>
 * The display follows every change of the value. HTML rendered from the value for the object the
 * value belongs to also follows that object, see {@link OwnerDependentDisplay}. The rendered HTML
 * passes the application's HTML
 * safety check ({@link SafeHTML}) first: HTML the check rejects - a script, an attribute that
 * carries one - is not displayed, its place is taken by the message the check reports. A value
 * that cannot be rendered is reported the same way, by the message of its failure.
 * </p>
 */
public class ReactRenderedHtmlControl extends ReactHtmlControl implements OwnerDependentDisplay {

	private final FieldModel _model;

	private final BiFunction<Object, Object, String> _renderer;

	private Object _owner;

	private final FieldModelListener _listener = new FieldModelListener() {
		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			render(newValue);
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			// The rendered HTML does not depend on the editability of the value.
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			// The rendered HTML does not depend on the validity of the value.
		}
	};

	/**
	 * Creates a {@link ReactRenderedHtmlControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model holding the value.
	 * @param renderer
	 *        The HTML fragment for a value of the model, {@code null} or empty to display nothing.
	 *        A value that cannot be rendered is reported by an {@link I18NFailure}.
	 */
	public ReactRenderedHtmlControl(ReactContext context, FieldModel model, Function<Object, String> renderer) {
		this(context, model, null, (owner, value) -> renderer.apply(value));
	}

	/**
	 * Creates a {@link ReactRenderedHtmlControl} displaying HTML rendered from the value for the
	 * object the value belongs to.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model holding the value.
	 * @param owner
	 *        The object the value belongs to when the control is created, {@code null} for none.
	 *        Later objects are given by {@link #ownerChanged(Object)}.
	 * @param renderer
	 *        The HTML fragment for an object (first argument) and a value of the model (second
	 *        argument), {@code null} or empty to display nothing. A value that cannot be rendered
	 *        is reported by an {@link I18NFailure}.
	 */
	public ReactRenderedHtmlControl(ReactContext context, FieldModel model, Object owner,
			BiFunction<Object, Object, String> renderer) {
		super(context, DISPLAY_INLINE, false, null, 0, 0);
		_model = model;
		_owner = owner;
		_renderer = renderer;
		render(model.getValue());
		model.addListener(_listener);
	}

	/**
	 * Renders the value again for the given object.
	 */
	@Override
	public void ownerChanged(Object owner) {
		_owner = owner;
		render(_model.getValue());
	}

	@Override
	protected void onCleanup() {
		super.onCleanup();
		_model.removeListener(_listener);
	}

	/**
	 * Displays the HTML rendered from the given value.
	 */
	private void render(Object value) {
		String html;
		try {
			html = _renderer.apply(_owner, value);
		} catch (I18NRuntimeException ex) {
			setError(message(ex));
			return;
		}
		if (html == null || html.isEmpty()) {
			setHtml(null);
			return;
		}
		try {
			SafeHTML.getInstance().check(html);
		} catch (I18NException ex) {
			setError(message(ex));
			return;
		}
		setHtml(html);
	}

	private static String message(I18NFailure failure) {
		return Resources.getInstance().getString(failure.getErrorKey());
	}

}
