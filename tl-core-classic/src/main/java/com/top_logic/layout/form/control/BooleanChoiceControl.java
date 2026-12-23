/*
 * SPDX-FileCopyrightText: 2008 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.io.IOException;
import java.util.Map;

import com.top_logic.basic.listener.EventType.Bubble;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.basic.ControlCommand;
import com.top_logic.layout.form.FormConstants;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.util.Resources;
import com.top_logic.util.Utils;

/**
 * {@link Control} displaying a {@link FormField} with a {@link Boolean} value as collection of
 * radio buttons.
 * 
 * <p>
 * An option for no value is offered, if the control is {@link #setResetable(boolean) resetable}, or
 * if the field is not mandatory and has a {@link FormField#getPlaceholder() placeholder}. With a
 * placeholder, the option is labelled with this inherited value. Without an option for no value, an
 * empty non-mandatory field is displayed as <code>false</code>.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class BooleanChoiceControl extends AbstractFormFieldControl {

	/** Commands supported by {@link BooleanChoiceControl}. */
	protected static final Map COMMANDS = createCommandMap(
		AbstractFormFieldControl.COMMANDS,
		new ControlCommand[] {
		});

	private boolean falseFirst;
	private boolean labelFirst;

	private ResKey noneLabelKey;

	private ResKey trueLabelKey;

	private ResKey falseLabelKey;

	private boolean _resetable;

	public BooleanChoiceControl(FormField model) {
		super(model, COMMANDS);
	}
	
	/**
	 * Sets whether the option for {@code false} is displayed before the option for {@code true}.
	 */
	public void setFalseFirst(boolean falseFirst) {
		this.falseFirst = falseFirst;
	}
	
	/** Sets whether the labels are displayed before the radio buttons. */
	public void setLabelFirst(boolean labelFirst) {
		this.labelFirst = labelFirst;
	}
	
	/** Sets the label of the option for {@code true}. */
	public void setTrueLabelKey(ResKey trueLabelKey) {
		this.trueLabelKey = trueLabelKey;
	}
	
	/** Sets the label of the option for {@code false}. */
	public void setFalseLabelKey(ResKey falseLabelKey) {
		this.falseLabelKey = falseLabelKey;
	}
	
	/** Sets the label of the option for no value of a field without an inherited value. */
	public void setNoneLabelKey(ResKey noneLabelKey) {
		this.noneLabelKey = noneLabelKey;
	}
	
	/** Sets whether the user can reset the value to the empty state. */
	public void setResetable(boolean value) {
		_resetable = value;
	}

	@Override
	protected String getTypeCssClass() {
		return "tl-boolean-choice";
	}

	@Override
	protected void writeEditable(DisplayContext context, TagWriter out) throws IOException {
		Resources res = Resources.getInstance();
		
		out.beginBeginTag(SPAN);
		writeControlAttributes(context, out);
		out.endBeginTag();
	    
		if (falseFirst) {
			writeOption(out, res, false);
			writeOption(out, res, true);
			if (offersNoValue()) {
				writeOption(out, res, null);
			}
		} else {
			if (offersNoValue()) {
				writeOption(out, res, null);
			}
			writeOption(out, res, true);
			writeOption(out, res, false);
		}
		
		out.endTag(SPAN);
	}

	private void writeOption(TagWriter out, Resources res, Boolean option) throws IOException {
		out.beginBeginTag(SPAN);
		out.writeAttribute(CLASS_ATTR, "bcc-option");
		out.endBeginTag();

		String optionId = getID() + "-" + (option == null ? "n" : (option ? "t" : "f"));
		
		if (labelFirst) {
			writeLabel(out, res, option, optionId);
			writeOption(out, option, optionId);
		} else {
			writeOption(out, option, optionId);
			writeLabel(out, res, option, optionId);
		}

		out.endTag(SPAN);
	}

	private void writeLabel(TagWriter out, Resources res, Boolean option, String optionId) {
		out.beginBeginTag(LABEL);
		out.writeAttribute(FOR_ATTR, optionId);
		out.endBeginTag();
		out.writeText(getLabel(res, option));
		out.endTag(LABEL);
	}

	/**
	 * Whether there is an option for no value.
	 */
	private boolean offersNoValue() {
		return _resetable || getInheritedValue() != null;
	}

	/**
	 * The value that is in effect while the field has no value, <code>null</code> if there is none.
	 */
	private Boolean getInheritedValue() {
		FormField field = getFieldModel();
		return !field.isMandatory() && field.getPlaceholder() instanceof Boolean inherited ? inherited : null;
	}

	private String getLabel(Resources res, Boolean option) {
		if (option == null) {
			Boolean inherited = getInheritedValue();
			if (inherited != null) {
				return res.getString(I18NConstants.VALUE_INHERITED__VALUE.fill(res.getString(getLabelKey(inherited))));
			}
		}
		return res.getString(getLabelKey(option));
	}

	private ResKey getLabelKey(Boolean option) {
		return option == null ? 
				(noneLabelKey != null ? noneLabelKey : I18NConstants.NONE_LABEL) : 
				(option.booleanValue() ? 
					(trueLabelKey != null ? trueLabelKey : I18NConstants.TRUE_LABEL) : 
					(falseLabelKey != null ? falseLabelKey : I18NConstants.FALSE_LABEL));
	}

	private void writeOption(TagWriter out, Boolean option, String optionId) throws IOException {
		FormField field = getFieldModel();
		boolean optionChecked =
			Utils.equals(getDisplayedFieldValue(), option);
		
		out.beginBeginTag(INPUT);
		out.writeAttribute(ID_ATTR, optionId);
		out.writeAttribute(TYPE_ATTR,  RADIO_TYPE_VALUE);
		out.writeAttribute(CLASS_ATTR, FormConstants.IS_RADIO_CSS_CLASS);
		writeOnClick(out, FormConstants.BOOLEAN_CHOICE_CONTROL_CLASS, this, "," + option);
		if (optionChecked) {
			out.writeAttribute(CHECKED_ATTR, CHECKED_CHECKED_VALUE);
		}
		if (field.isDisabled()) {
			out.writeAttribute(DISABLED_ATTR, DISABLED_DISABLED_VALUE);
		}
		out.endEmptyTag();
	}

	private Object getDisplayedFieldValue() {
		FormField field = getFieldModel();
		return offersNoValue() || field.isMandatory() ? field.getValue() : Utils.isTrue((Boolean) field.getValue());
	}

	@Override
	protected void writeImmutable(DisplayContext context, TagWriter out) throws IOException {
		out.beginBeginTag(SPAN);
		writeControlAttributes(context, out);
		out.endBeginTag();
		out.writeText(getLabel(Resources.getInstance(), (Boolean) getDisplayedFieldValue()));
		out.endTag(SPAN);
	}

	@Override
	public Bubble handleMandatoryChanged(FormField sender, Boolean oldValue, Boolean newValue) {
		// The inherited value is only offered for a non-mandatory field.
		return repaintOnEvent(sender);
	}

	@Override
	public void internalHandleDisabledEvent(FormMember sender, Boolean oldValue, Boolean newValue) {
		requestRepaint();
	}

	@Override
	protected void internalHandleValueChanged(FormField field, Object oldValue, Object newValue) {
		requestRepaint();
	}
}
