/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Function;

import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.html.ReactHtmlControl;
import com.top_logic.layout.react.control.layout.ReactDeckPaneControl;

/**
 * A text field that is edited as its source text and displayed as the HTML the server renders from
 * that text.
 *
 * <p>
 * For a text written in a markup language (e.g. <i>CommonMark</i>): while the {@link FieldModel}
 * is {@link FieldModel#isEditable() editable}, the field shows the input given at construction,
 * which edits the text itself. While it is not, the field shows the HTML a renderer produces from
 * the text in a {@link ReactHtmlControl}, and follows every change of the value. The field switches
 * between the two when the editability of the model changes.
 * </p>
 *
 * <p>
 * The text is the value itself for a text field. A field whose value is not a plain text - an
 * internationalized text, for instance - names the text to display for its value. A value that
 * computes its HTML itself - a template - is displayed by the HTML it computes, see
 * {@link #displayingHtmlOf(ReactContext, FieldModel, ChildFactory, Object, BiFunction)}, and
 * follows the object it is computed for, see {@link OwnerDependentDisplay}.
 * </p>
 *
 * <p>
 * The rendered HTML is inserted into the page, so it passes the application's HTML safety check
 * first, see {@link ReactRenderedHtmlControl}. HTML the check rejects - a script, an attribute
 * that carries one - is not displayed; its place is taken by the message the check reports.
 * </p>
 *
 * <p>
 * Composed from existing controls: a {@code TLDeckPane} showing either the input or a
 * {@code TLHtml}. Each of them is built the first time it is shown. In a form field, the deck hands
 * the field's label on to the pane it shows, so the input - and the display - is named by the
 * field's label as if it stood in the field itself.
 * </p>
 */
public class ReactRenderedTextControl extends ReactDeckPaneControl implements OwnerDependentDisplay {

	/** Index of the pane holding the input. */
	private static final int INPUT_PANE = 0;

	/** Index of the pane holding the rendered HTML. */
	private static final int DISPLAY_PANE = 1;

	private final Panes _panes;

	private final FieldModel _model;

	private final FieldModelListener _listener = new FieldModelListener() {
		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			// The display follows the value itself.
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			selectChild(paneFor(editable));
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			// The rendered text does not depend on the validity of the value.
		}
	};

	/**
	 * Creates a {@link ReactRenderedTextControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model holding the text.
	 * @param input
	 *        Creates the control that edits the text of the given model, shown while the model is
	 *        editable.
	 * @param renderer
	 *        The HTML fragment for a text that is not empty.
	 */
	public ReactRenderedTextControl(ReactContext context, FieldModel model, ChildFactory input,
			Function<String, String> renderer) {
		this(context, model, input, value -> value == null ? null : value.toString(), renderer);
	}

	/**
	 * Creates a {@link ReactRenderedTextControl} for a field whose value is not a plain text.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 * @param input
	 *        Creates the control that edits the value of the given model, shown while the model is
	 *        editable.
	 * @param text
	 *        The text to display for a value of the model, <code>null</code> for none.
	 * @param renderer
	 *        The HTML fragment for a text that is not empty.
	 */
	public ReactRenderedTextControl(ReactContext context, FieldModel model, ChildFactory input,
			Function<Object, String> text, Function<String, String> renderer) {
		this(context, model, new Panes(context, model, input, null, (owner, value) -> render(text, renderer, value)));
	}

	/**
	 * Creates a {@link ReactRenderedTextControl} for a field whose value computes the HTML it
	 * displays itself - a template evaluated for an object, for instance.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param model
	 *        The field model.
	 * @param input
	 *        Creates the control that edits the value of the given model, shown while the model is
	 *        editable.
	 * @param owner
	 *        The object the value belongs to when the control is created, {@code null} for none.
	 *        Later objects are given by {@link #ownerChanged(Object)}.
	 * @param html
	 *        The HTML fragment to display for an object (first argument) and a value of the model
	 *        (second argument), <code>null</code> or empty for none.
	 */
	public static ReactRenderedTextControl displayingHtmlOf(ReactContext context, FieldModel model,
			ChildFactory input, Object owner, BiFunction<Object, Object, String> html) {
		return new ReactRenderedTextControl(context, model, new Panes(context, model, input, owner, html));
	}

	private ReactRenderedTextControl(ReactContext context, FieldModel model, Panes panes) {
		super(context, List.of(panes::input, panes::display), paneFor(model.isEditable()));
		_panes = panes;
		_model = model;
		model.addListener(_listener);
	}

	@Override
	protected void onCleanup() {
		super.onCleanup();
		_model.removeListener(_listener);
	}

	/**
	 * The control editing the text, built on first use.
	 */
	public ReactControl getInput() {
		return _panes.input();
	}

	/**
	 * The control displaying the rendered text, built on first use.
	 */
	public ReactHtmlControl getDisplay() {
		return _panes.display();
	}

	/**
	 * Hands the object on to the display of the rendered HTML and to the input, which display the
	 * value for it.
	 */
	@Override
	public void ownerChanged(Object owner) {
		_panes.ownerChanged(owner);
	}

	private static int paneFor(boolean editable) {
		return editable ? INPUT_PANE : DISPLAY_PANE;
	}

	/**
	 * The HTML fragment for the given value, {@code null} for a value without text.
	 */
	private static String render(Function<Object, String> text, Function<String, String> renderer, Object value) {
		String source = text.apply(value);
		if (source == null || source.isEmpty()) {
			return null;
		}
		return renderer.apply(source);
	}

	/**
	 * The two panes, which are created before the deck that shows them.
	 */
	private static final class Panes {

		private final ReactContext _context;

		private final FieldModel _model;

		private final ChildFactory _inputFactory;

		private final BiFunction<Object, Object, String> _html;

		private Object _owner;

		private ReactControl _input;

		private ReactRenderedHtmlControl _display;

		Panes(ReactContext context, FieldModel model, ChildFactory inputFactory, Object owner,
				BiFunction<Object, Object, String> html) {
			_context = context;
			_model = model;
			_inputFactory = inputFactory;
			_owner = owner;
			_html = html;
		}

		ReactControl input() {
			if (_input == null) {
				_input = _inputFactory.create();
			}
			return _input;
		}

		ReactHtmlControl display() {
			if (_display == null) {
				_display = new ReactRenderedHtmlControl(_context, _model, _owner, _html);
			}
			return _display;
		}

		/**
		 * Remembers the object for a pane built later and tells the panes already built.
		 */
		void ownerChanged(Object owner) {
			_owner = owner;
			OwnerDependentDisplay.notifyOwner(_display, owner);
			OwnerDependentDisplay.notifyOwner(_input, owner);
		}
	}

}
