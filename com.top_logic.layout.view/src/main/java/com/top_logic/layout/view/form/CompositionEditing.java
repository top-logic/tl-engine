/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;

import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.Utils;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl;
import com.top_logic.layout.react.control.form.ReactCompactFieldControl.EditorSession;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.view.DefaultViewContext;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.element.AttributeTableElement;
import com.top_logic.layout.view.table.ColumnDeclarations;
import com.top_logic.layout.view.table.ReadOnlyObjectTable;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.table.impl.PersonalConfigViewStateStore;

/**
 * The edit of the parts of a composition of a table row in a dialog: a
 * {@link ReactCompactFieldControl} shows the labels of the parts and opens a
 * {@link RowSetTableControl} of the parts.
 *
 * <p>
 * The dialog edits the parts on a level of its own on top of the level the row is edited in, by a
 * {@link RowSetEditSession#isNested() nested} {@link RowSetEditSession}: each part shown is edited
 * through a buffer of the dialog, nothing below the parts is copied. OK writes the parts into the
 * buffer of the row, as long as they are valid; Cancel drops the dialog's buffers, so the row is
 * left as it was. A composition of a part is edited the same way, in a dialog opened from the
 * dialog's table, so the edit nests as deep as the compositions do. When the edit of the row ends
 * while the dialog is open, because the form leaves edit mode or a dialog below is closed, the
 * dialog closes.
 * </p>
 *
 * <p>
 * A composition that is only displayed - in a table in view mode, in a row that is not edited -
 * shows the same preview, with a button opening a read-only table of the parts, see
 * {@link #createDisplayControl(ReactContext, TLStructuredTypePart, Object)}.
 * </p>
 */
public class CompositionEditing implements ReactCompactFieldControl.Editing {

	/** Separates the labels of the parts in the preview. */
	private static final String PREVIEW_SEPARATOR = ", ";

	private final DialogCellModel _model;

	/**
	 * Creates a {@link CompositionEditing}.
	 *
	 * @param model
	 *        The field of the composition.
	 */
	public CompositionEditing(DialogCellModel model) {
		_model = model;
	}

	/**
	 * Creates the control of a composition cell: the labels of the parts and a button opening the
	 * table of the parts in a dialog.
	 *
	 * @param context
	 *        The context to create the control in.
	 * @param model
	 *        The field of the composition.
	 * @param label
	 *        The label of the composition, naming the dialog.
	 */
	public static ReactControl createControl(ReactContext context, DialogCellModel model, String label) {
		return new ReactCompactFieldControl(context, model, label, parts -> previewText(model.getPart(), parts),
			Utils::isEmpty, new CompositionEditing(model));
	}

	/**
	 * Creates the read-only control of a composition cell: the labels of the parts and, unless
	 * there are none, a button opening a read-only table of the parts in a dialog. Only the parts
	 * the current user may discover are shown, see {@link #visibleParts(Object)}.
	 *
	 * <p>
	 * The parts stand in the order of the {@link #previewText(TLStructuredTypePart, Object)
	 * preview}. The table shows the columns the dialog editing the parts shows - the
	 * {@link ColumnDeclarations#defaultColumns(TLStructuredTypePart, TLStructuredType) default
	 * columns} of the composition - and offers the further ones in its column selection. A
	 * composition of a part is displayed the same way, so the parts can be viewed as deep as the
	 * compositions nest. Nothing is buffered: the dialog displays the given parts as they are.
	 * </p>
	 *
	 * @param context
	 *        The context to create the control in.
	 * @param part
	 *        The composition.
	 * @param value
	 *        The parts to display: a collection of parts, a single part, or {@code null}.
	 */
	public static ReactControl createDisplayControl(ReactContext context, TLStructuredTypePart part, Object value) {
		AbstractFieldModel model = new AbstractFieldModel(value);
		model.setEditable(false);
		ReactCompactFieldControl.Editing display =
			(field, editable) -> new DisplaySession(part, displayedParts(part, field.getValue()));
		return new ReactCompactFieldControl(context, model, MetaLabelProvider.INSTANCE.getLabel(part),
			parts -> previewText(part, parts), parts -> visibleParts(parts).isEmpty(), display);
	}

	/**
	 * The parts of a composition the current user may discover.
	 *
	 * <p>
	 * The parts of a composition are displayed like the rows of a table: a part the user may not
	 * discover is left out, see {@link SearchExpression#filterSecurity(Object)}.
	 * </p>
	 *
	 * @param value
	 *        The parts: a collection of parts, a single part, or {@code null}.
	 */
	public static List<?> visibleParts(Object value) {
		return SearchExpression.asList(SearchExpression.filterSecurity(value));
	}

	/**
	 * The {@link #visibleParts(Object) visible parts} in the order they are displayed in: as they
	 * are stored for an {@link TLStructuredTypePart#isOrdered() ordered} composition, in the
	 * {@link AttributeOptions#valueOrderFor(TLStructuredTypePart) order of the values} otherwise.
	 */
	static List<Object> displayedParts(TLStructuredTypePart part, Object value) {
		return ValueOrder.sorted(visibleParts(value),
			part.isOrdered() ? null : AttributeOptions.valueOrderFor(part));
	}

	/**
	 * The labels of the given parts the current user may discover, separated by commas, in the order
	 * the parts are displayed in.
	 *
	 * @param composition
	 *        The composition holding the parts.
	 * @param value
	 *        The parts: a collection of parts, a single part, or {@code null}.
	 *
	 * @see #visibleParts(Object)
	 */
	public static String previewText(TLStructuredTypePart composition, Object value) {
		StringBuilder result = new StringBuilder();
		for (Object part : displayedParts(composition, value)) {
			if (result.length() > 0) {
				result.append(PREVIEW_SEPARATOR);
			}
			result.append(MetaLabelProvider.INSTANCE.getLabel(part));
		}
		return result.toString();
	}

	@Override
	public EditorSession open(FieldModel model, boolean editable) {
		TLObject row = (TLObject) _model.getObject();
		AttributeRowSetBinding binding = new AttributeRowSetBinding(_model.getPart().getName());
		binding.resolve(row);
		RowSetEditSession session =
			new RowSetEditSession(RowSetOwner.ofRow(_model.getOwner(), row), binding, _model.getLevel());
		session.setEditable(editable);
		session.start();
		return new Session(_model, session);
	}

	/**
	 * The edit of the parts while the dialog is open.
	 */
	private static final class Session extends DialogCellSession {

		private final RowSetEditSession _session;

		Session(DialogCellModel model, RowSetEditSession session) {
			super(model, session.isEditable());
			_session = session;
		}

		@Override
		protected ReactControl createContent(ReactContext context) {
			RowSetTableControl table =
				new RowSetTableControl(new DefaultViewContext(context), _session, List.of(), RowEditPolicy.ALL);
			table.setOffersFurtherColumns(true);
			// The table shows the parts as the field of their composition does elsewhere, and keeps
			// the columns the user chose under the same identity.
			table.setPersonalization(PersonalConfigViewStateStore.INSTANCE,
				AttributeTableElement.tableIds(null, List.of()));
			table.init();
			return table;
		}

		@Override
		protected void confirm() {
			List<ResKey> errors = _session.checkErrors();
			if (!errors.isEmpty()) {
				throw ValidationErrors.refusal(I18NConstants.ERROR_EDIT_HAS_VALIDATION_ERRORS, errors);
			}
			_session.commit();
		}

		@Override
		protected void discard() {
			_session.end();
		}

	}

	/**
	 * The display of the parts in a read-only dialog.
	 */
	private static final class DisplaySession implements EditorSession {

		private final TLStructuredTypePart _composition;

		private final List<?> _parts;

		DisplaySession(TLStructuredTypePart composition, List<?> parts) {
			_composition = composition;
			_parts = parts;
		}

		@Override
		public ReactControl createEditor(ReactContext context, Runnable closeDialog) {
			return ReadOnlyObjectTable.create(context, _composition,
				(TLStructuredType) _composition.getType(), _parts);
		}

		@Override
		public boolean apply() {
			return true;
		}

		@Override
		public void revert() {
			// Nothing was changed.
		}

	}

}
