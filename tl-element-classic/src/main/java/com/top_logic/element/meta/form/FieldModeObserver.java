/*
 * SPDX-FileCopyrightText: 2025 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.element.meta.form;

import com.top_logic.element.meta.AttributeUpdateContainer;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.form.definition.FormVisibility;

/**
 * Observes the {@link FormVisibility} of a {@link FormMember} and adjusts its appearance
 * accordingly.
 * 
 * @author <a href="mailto:iwi@top-logic.com">Isabell Wittich</a>
 */
public class FieldModeObserver extends ModeObserver {

	private FormMember _member;

	/**
	 * Creates a {@link FieldModeObserver}.
	 * 
	 * @param member
	 *        Member to calculate the visibility for.
	 * @param updateContainer
	 *        Container to get the values of.
	 * @param modeSelector
	 *        Calculates the actual {@link FormVisibility}.
	 * @param object
	 *        Model to observe.
	 * @param attribute
	 *        The attribute to observe. Maybe <code>null</code>.
	 * @param editMode
	 *        Whether the observed form is in edit mode.
	 */
	public FieldModeObserver(FormMember member, AttributeUpdateContainer updateContainer, ModeSelector modeSelector,
			TLObject object, TLStructuredTypePart attribute, boolean editMode) {
		super(updateContainer, modeSelector, object, attribute, editMode);

		_member = member;
	}

	@Override
	public void valueChanged(FormVisibility mode) {
		applyMode(_member, mode);
		if (_member instanceof FormField field) {
			switch (mode) {
				case READ_ONLY:
					// Reset to original value to prevent modifying values by
					// temporarily activating fields.
					field.reset();
					break;
				case HIDDEN:
					// Clear value to prevent leaking irrelevant values into the
					// model.
					field.setValue(null);
					break;
				default:
					break;
			}
		}
	}

	/**
	 * Displays the given {@link FormMember} in the given mode.
	 * 
	 * @param member
	 *        The {@link FormMember} to adjust.
	 * @param mode
	 *        The mode to apply. In mode {@link FormVisibility#DEFAULT}, the member keeps its
	 *        settings.
	 */
	public static void applyMode(FormMember member, FormVisibility mode) {
		switch (mode) {
			case DEFAULT:
				// keep settings of the member
				break;
			case EDITABLE:
				member.setVisible(true);
				member.setDisabled(false);
				member.setImmutable(false);
				member.setMandatory(false);
				break;
			case MANDATORY:
				member.setVisible(true);
				member.setDisabled(false);
				member.setImmutable(false);
				member.setMandatory(true);
				break;
			case DISABLED:
				member.setVisible(true);
				member.setMandatory(false);
				member.setImmutable(false);
				member.setDisabled(true);
				break;
			case READ_ONLY:
				member.setVisible(true);
				member.setImmutable(true);
				member.setMandatory(false);
				break;
			case HIDDEN:
				member.setMandatory(false);
				member.setVisible(false);
				break;
		}
	}
}
