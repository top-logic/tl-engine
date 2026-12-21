/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.react;

import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.config.AbstractConfiguredInstance;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Label;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.exception.I18NRuntimeException;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.OwnerDependentDisplay;
import com.top_logic.layout.react.control.form.ReactRenderedHtmlControl;
import com.top_logic.layout.react.control.form.ReactRenderedTextControl;
import com.top_logic.layout.react.control.html.HtmlText;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.model.annotate.TLTypeKind;
import com.top_logic.model.annotate.TargetType;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.search.persistency.attribute.macro.MacroAttribute;
import com.top_logic.model.search.persistency.attribute.macro.MacroEvaluation;

/**
 * Displays the HTML a value computes for the object owning it: the value is a function of that
 * object - the expression of a {@link MacroAttribute macro}, a compiled template - and the field
 * shows what it produces, never the function itself.
 *
 * <p>
 * The object is the {@link FieldSpec#getOwner() owner} of the field, the same in a form field and
 * a table cell. Without an owner, nothing is displayed. The display follows every change of the
 * value and of the object, also when a form field is bound to another object, see
 * {@link OwnerDependentDisplay}. The HTML passes the application's HTML safety check before it is
 * shown, see {@link ReactRenderedHtmlControl}.
 * </p>
 *
 * <p>
 * Without an {@link Config#getEditor() editor}, the field only displays: the value is computed,
 * not entered. With an editor - for a report, whose template is entered as text -, the field shows
 * the editor while it is editable and the computed HTML while it is not, and switches between the
 * two when its editability changes.
 * </p>
 *
 * @implNote The display is {@link #isLarge(FieldSpec) large}: where it has no room, the
 *           {@link HtmlText#firstLine(String) first line} of the computed HTML stands for it, and
 *           the preview of the editor where the field is editable.
 */
@Label("Computed HTML")
@InApp
@TargetType(value = TLTypeKind.CUSTOM, name = { EvaluatedHtmlControlProvider.MACRO_TYPE,
	EvaluatedHtmlControlProvider.REPORT_TYPE })
public class EvaluatedHtmlControlProvider
		extends AbstractConfiguredInstance<EvaluatedHtmlControlProvider.Config<?>>
		implements ReactFieldControlProvider {

	/** Qualified name of the model type of macro attributes. */
	public static final String MACRO_TYPE = "tl.model.search:Macro";

	/** Qualified name of the model type of report attributes. */
	public static final String REPORT_TYPE = "tl.model.search:Report";

	/**
	 * Configuration options for {@link EvaluatedHtmlControlProvider}.
	 */
	public interface Config<I extends EvaluatedHtmlControlProvider> extends PolymorphicConfiguration<I> {

		/** Configuration name for {@link #getEditor()}. */
		String EDITOR = "editor";

		/**
		 * The control editing the value while the field is editable, e.g. an editor of the source
		 * of a template.
		 *
		 * <p>
		 * Without an editor, the field always displays the computed HTML.
		 * </p>
		 */
		@Name(EDITOR)
		PolymorphicConfiguration<? extends ReactFieldControlProvider> getEditor();

	}

	private final ReactFieldControlProvider _editor;

	/**
	 * Creates a {@link EvaluatedHtmlControlProvider} from configuration.
	 */
	@CalledByReflection
	public EvaluatedHtmlControlProvider(InstantiationContext context, Config<?> config) {
		super(context, config);
		_editor = context.getInstance(config.getEditor());
	}

	@Override
	public ReactControl createControl(ReactContext context, FieldSpec field, FieldModel model) {
		Object owner = field.getOwner();
		if (_editor == null) {
			return new ReactRenderedHtmlControl(context, model, owner, EvaluatedHtmlControlProvider::html);
		}
		return ReactRenderedTextControl.displayingHtmlOf(context, model,
			() -> _editor.createControl(context, field, model), owner, EvaluatedHtmlControlProvider::html);
	}

	@Override
	public boolean isLarge(FieldSpec field) {
		return true;
	}

	@Override
	public boolean isEmpty(FieldSpec field, Object value) {
		if (edits(field)) {
			return _editor.isEmpty(field, value);
		}
		try {
			return HtmlText.isEmpty(html(field.getOwner(), value));
		} catch (I18NRuntimeException ex) {
			// The display reports the failure.
			return false;
		}
	}

	@Override
	public String previewText(FieldSpec field, Object value) {
		if (edits(field)) {
			return _editor.previewText(field, value);
		}
		try {
			return HtmlText.firstLine(html(field.getOwner(), value));
		} catch (I18NRuntimeException ex) {
			// The display reports the failure.
			return "";
		}
	}

	/**
	 * Whether the given field shows the editor rather than the computed HTML.
	 */
	private boolean edits(FieldSpec field) {
		return _editor != null && field.isEditable();
	}

	/**
	 * The HTML the given value computes for the given object, the empty string where there is no
	 * object or no function.
	 */
	public static String html(Object owner, Object value) {
		if (owner == null || !(value instanceof SearchExpression fun)) {
			return "";
		}
		return MacroEvaluation.toHtml(owner, fun);
	}

}
