/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.table;

import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.form.AttributeChanges;
import com.top_logic.layout.view.form.AttributeModeTracker;
import com.top_logic.layout.view.form.AttributeModeTracker.AttributeMode;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.BoundFieldModel;
import com.top_logic.layout.view.form.DialogCellModel;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.element.AttributeViewEditing;
import com.top_logic.layout.view.form.CompositionEditing;
import com.top_logic.layout.view.form.EditLevel;
import com.top_logic.layout.view.form.FieldControlService;
import com.top_logic.layout.view.form.RowSetOwner;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AnnotationContainer;
import com.top_logic.model.annotate.AnnotationLookup;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.tool.boundsec.BoundCommandGroup;

/**
 * {@link CellEditing} writing the edited value to a model attribute of the row.
 *
 * <p>
 * The attribute is resolved at the row, not at the row type the table declares, so a row of a
 * specialized type is edited through the attribute that type holds. A row whose type does not hold
 * the attribute at all shows its cell but does not edit it.
 * </p>
 *
 * <p>
 * The field and the control editing it are the ones a form builds for that attribute, so a cell is
 * edited exactly as the same attribute is in a form.
 * </p>
 *
 * <p>
 * A cell is edited in the mode a form field of the attribute has on the row, see
 * {@link AttributeModeTracker}: only where the model lets the attribute be edited on the row and
 * the current user may write it there. The mode a {@link ModeSelector dynamic visibility} of the
 * attribute computes from the other values of the row is applied to the field of the cell and
 * computed again when one of them changes in the row: the cell is edited, displayed read-only or
 * as an inactive input, marked mandatory, or shows nothing at all.
 * </p>
 *
 * <p>
 * A {@link AttributeOptions#isComposition(TLStructuredTypePart) composition} is edited in a dialog:
 * the cell shows the labels of the parts and a button opening the table of the parts, see
 * {@link CompositionEditing}. Its parts are displayed in that dialog wherever the user may read
 * the composition, and changed only where it can be edited.
 * </p>
 *
 * <p>
 * An attribute with a {@link TLAttributeView} is edited in a dialog showing its view, which edits the
 * row, see {@link AttributeViewEditing}: the cell shows a preview of the value and a button opening
 * the dialog. As for a composition, the view is displayed wherever the user may read the
 * attribute, and edits the row only where the attribute can be changed. A {@link TLAttributeView}
 * among the annotations the column declares takes precedence over the one of the attribute, see
 * {@link #AttributeCellEditing(String, boolean, AnnotationLookup)}.
 * </p>
 */
public class AttributeCellEditing implements CellEditing {

	private final String _attribute;

	private final boolean _required;

	private final AnnotationLookup _annotations;

	/**
	 * Creates an {@link AttributeCellEditing} of a column declaring no annotations of its own.
	 *
	 * @param attribute
	 *        The name of the attribute holding the cell values.
	 * @param required
	 *        Whether every row type holding the attribute requires a value for it.
	 */
	public AttributeCellEditing(String attribute, boolean required) {
		this(attribute, required, AnnotationContainer.EMPTY);
	}

	/**
	 * Creates an {@link AttributeCellEditing}.
	 *
	 * @param attribute
	 *        The name of the attribute holding the cell values.
	 * @param required
	 *        Whether every row type holding the attribute requires a value for it.
	 * @param annotations
	 *        The annotations the column declares. They take precedence over the ones of the
	 *        attribute, which is resolved at each row.
	 */
	public AttributeCellEditing(String attribute, boolean required, AnnotationLookup annotations) {
		_attribute = attribute;
		_required = required;
		_annotations = annotations;
	}

	@Override
	public boolean required() {
		return _required;
	}

	/**
	 * Whether the row holds the attribute, the current user may read it on the row, and the
	 * attribute can be changed there: its static visibility lets it be edited on the row (see
	 * {@link AttributeModeTracker#isStaticallyEditable(TLObject, TLStructuredTypePart)}) and the user
	 * may write it on the row.
	 *
	 * <p>
	 * An attribute with a {@link ModeSelector dynamic visibility} is edited wherever the user may
	 * read and write it on the row: whether the cell offers its input is decided by the mode the
	 * selector computes, which may change while the row is edited, see
	 * {@link #followRow(Object, BoundFieldModel, AttributeChanges)}.
	 * </p>
	 *
	 * <p>
	 * A composition and an attribute with a {@link TLAttributeView} the user may read always offer
	 * their dialog, which displays the value read-only where the attribute cannot be changed.
	 * </p>
	 *
	 * <p>
	 * A cell that cannot be changed is displayed read-only - a derived attribute, an attribute whose
	 * visibility is read-only, and an attribute the user may not write, whether the refusal depends
	 * on the row or not, see
	 * {@link ModelAccessPolicy#onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)}.
	 * </p>
	 */
	@Override
	public boolean canEdit(Object row) {
		TLStructuredTypePart part = part(row);
		if (part == null) {
			return false;
		}
		TLObject object = (TLObject) row;
		if (!AttributeModeTracker.isReadable(object, part)) {
			return false;
		}
		// A value that cannot be changed is displayed in the dialog.
		return editsInDialog(part) || canChange(object, part);
	}

	/**
	 * Whether the value of the given attribute is edited in a dialog: the parts of a composition,
	 * and the value of an attribute with a {@link TLAttributeView}.
	 */
	private boolean editsInDialog(TLStructuredTypePart part) {
		return AttributeOptions.isComposition(part) || attributeView(part) != null;
	}

	/**
	 * The {@link TLAttributeView} of the cell of the given attribute: the one the column declares, the
	 * one of the attribute otherwise; {@code null} for none.
	 */
	private TLAttributeView attributeView(TLStructuredTypePart part) {
		return part == null ? null : AttributeViewEditing.attributeView(ColumnType.layered(_annotations, part));
	}

	@Override
	public BoundFieldModel createModel(Object row, RowSetOwner owner, EditLevel level) {
		TLObject object = (TLObject) row;
		TLStructuredTypePart part = part(row);
		if (editsInDialog(part)) {
			return new DialogCellModel(object, part, owner, level, canChange(object, part));
		}
		return FieldControlService.getInstance().createModel(object, part, owner == null ? null : owner.form(),
			FieldControlService.controlOf(_annotations));
	}

	/**
	 * Applies the mode the {@link ModeSelector dynamic visibility} of the attribute computes for
	 * the row to the field of the cell, and applies it again when an attribute it depends on
	 * changes in the row, until the field is disposed.
	 */
	@Override
	public void followRow(Object row, BoundFieldModel model, AttributeChanges rowChanges) {
		TLStructuredTypePart part = part(row);
		if (part == null || !hasDynamicMode(part)) {
			return;
		}
		new CellMode((TLObject) row, model, rowChanges).attach(part);
	}

	/**
	 * The dialog of a value that is displayed wherever the user may read it edits the value only
	 * where the user may write it.
	 */
	@Override
	public void updateRights(Object row, BoundFieldModel model) {
		if (model instanceof DialogCellModel dialogModel) {
			dialogModel.setValueEditable(canChange((TLObject) row, dialogModel.getPart()));
		}
	}

	/**
	 * Creates the control of the cell, which shows nothing while the field is not
	 * {@link BoundFieldModel#isVisible() shown}.
	 */
	@Override
	public ReactControl createControl(ReactContext context, Object row, BoundFieldModel model) {
		TLStructuredTypePart part = part(row);
		ReactControl control;
		TLAttributeView attributeView = attributeView(part);
		if (model instanceof DialogCellModel dialogModel && attributeView != null) {
			control = AttributeViewEditing.createControl(context, dialogModel, ColumnType.layered(_annotations, part),
				attributeView);
		} else if (model instanceof DialogCellModel composition) {
			control = CompositionEditing.createControl(context, composition, MetaLabelProvider.INSTANCE.getLabel(part));
		} else {
			control = FieldControlService.getInstance().createCellControl(context, part, model,
				FieldControlService.controlOf(_annotations));
		}
		Runnable followVisibility = () -> control.setHidden(!model.isVisible());
		followVisibility.run();
		model.addVisibilityListener(followVisibility);
		control.addCleanupAction(() -> model.removeVisibilityListener(followVisibility));
		return control;
	}

	/**
	 * Whether the attribute can be changed on the given object: the model lets it be edited there,
	 * and the current user may write it.
	 *
	 * <p>
	 * For an attribute with a {@link ModeSelector dynamic visibility}, the model decides through the
	 * mode applied to the field, see {@link #followRow(Object, BoundFieldModel, AttributeChanges)}.
	 * </p>
	 */
	private static boolean canChange(TLObject object, TLStructuredTypePart part) {
		return (hasDynamicMode(part) || AttributeModeTracker.isStaticallyEditable(object, part))
			&& AttributeModeTracker.isWritable(object, part);
	}

	/**
	 * The mode of the attribute of a row applied to the field of its cell.
	 */
	private static final class CellMode {

		private final TLObject _row;

		private final BoundFieldModel _model;

		private final AttributeModeTracker _tracker;

		CellMode(TLObject row, BoundFieldModel model, AttributeChanges rowChanges) {
			_row = row;
			_model = model;
			_tracker = new AttributeModeTracker(rowChanges, this::apply);
		}

		/**
		 * Applies the mode of the given attribute and follows it until the field is disposed.
		 */
		void attach(TLStructuredTypePart part) {
			_tracker.attach(part);
			apply();
			_model.addDisposeAction(_tracker::detach);
		}

		/**
		 * Computes the mode of the attribute on the row and applies it to the field: whether it is
		 * edited, presented as an inactive input, marked mandatory and shown at all.
		 */
		private void apply() {
			AttributeMode mode = _tracker.computeMode(_row, true, false);
			mode.applyTo(_model);
			_model.setVisible(mode.visible());
		}
	}

	/**
	 * Whether the mode of the attribute is computed by a {@link ModeSelector}, see
	 * {@link DynamicVisibility}.
	 */
	private static boolean hasDynamicMode(TLStructuredTypePart part) {
		return DynamicVisibility.modeSelector(part) != null;
	}

	/**
	 * The attribute holding the given row's cell value, or {@code null} if the row does not hold
	 * one of that name.
	 */
	private TLStructuredTypePart part(Object row) {
		if (!(row instanceof TLObject object)) {
			return null;
		}
		TLStructuredType type = object.tType();
		return type == null ? null : type.getPart(_attribute);
	}

}
