/*
 * SPDX-FileCopyrightText: 2007 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.form.control;

import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.Filter;
import com.top_logic.basic.listener.EventType.Bubble;
import com.top_logic.basic.util.Utils;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.Control;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.LabelProvider;
import com.top_logic.layout.ResourceProvider;
import com.top_logic.layout.basic.ControlCommand;
import com.top_logic.layout.basic.ThemeImage;
import com.top_logic.layout.basic.XMLTag;
import com.top_logic.layout.form.FormConstants;
import com.top_logic.layout.form.FormField;
import com.top_logic.layout.form.FormMember;
import com.top_logic.layout.form.I18NConstants;
import com.top_logic.layout.form.model.SelectField;
import com.top_logic.layout.form.model.SelectFieldUtils;
import com.top_logic.layout.form.model.utility.OptionModel;
import com.top_logic.layout.form.model.utility.OptionModelListener;
import com.top_logic.layout.structure.OrientationAware.Orientation;
import com.top_logic.layout.tooltip.OverlibTooltipFragmentGenerator;
import com.top_logic.mig.html.HTMLConstants;
import com.top_logic.util.css.CssUtil;

/**
 * {@link Control} displaying a {@link SelectField} as collection of radio buttons or checkboxes.
 * 
 * <p>
 * The radio buttons of a non-mandatory field start with an option for no value. It is selected while
 * the field is empty, and choosing it clears the field. If the field has a
 * {@link FormField#getPlaceholder() placeholder}, the option is labelled with this inherited value.
 * </p>
 * 
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public class ChoiceControl extends AbstractSelectControl implements OptionModelListener {

	private static final Map<String, ControlCommand> CHOICE_COMMANDS = createCommandMap(
		AbstractFormFieldControl.COMMANDS,
		new ControlCommand[] {
		});

	/** The CSS class added to the XML tag of the icon of every option. */
	public static final String CSS_CLASS_ICON = "cChoice-icon";

	private static final String CSS_CLASS_OPTION = "cChoice-option";

	/**
	 * Default orientation, if nothing was set explicit.
	 */
	private static final Orientation DEFAULT_ORIENTATION = null;
	
	private Orientation orientation = DEFAULT_ORIENTATION;
	
	private boolean labelsLeft;
	private boolean indent;

	private OptionModel<?> _optionModel;

	/**
	 * Creates a new {@link ChoiceControl}.
	 * 
	 * @param model
	 *        The model this {@link ChoiceControl} displays.
	 */
	public ChoiceControl(SelectField model) {
		super(model, CHOICE_COMMANDS);
	}
	
	@Override
	protected String getTypeCssClass() {
		return "cChoice";
	}

	@Override
	protected void writeControlClassesContent(Appendable out) throws IOException {
		super.writeControlClassesContent(out);

		out.append(getOrientation() == Orientation.HORIZONTAL ? "cChoice-horizontal" : "cChoice-vertical");
	}

	@Override
	protected void writeEditable(DisplayContext context, TagWriter out) throws IOException {
		SelectField field = getSelectField();

		initOptionModel(field);

		out.beginBeginTag(DIV);
		writeControlAttributes(context, out);
		out.endBeginTag();

		Set<?> selection = field.getSelectionSet();
		int position = 0;
		if (offersNoValue(field)) {
			writeNoValueOption(context, out, field, selection, position++);
		}

		int optionIndex = 0;
		LabelProvider labelProvider = field.getOptionLabelProvider();
		for (Object option : getOptionsListSorted(field)) {
			writeOption(context, out, field, option, "o" + optionIndex++, position++,
				field.getOptionLabel(option), getTooltip(labelProvider, option),
				getIcon(labelProvider, option), getCssClass(labelProvider, option),
				selection.contains(option), isFixed(field, option));
		}
		out.endTag(DIV);
	}

	/**
	 * Whether the empty selection is offered as an option of its own.
	 */
	private static boolean offersNoValue(SelectField field) {
		return !field.isMultiple() && !field.isMandatory();
	}

	/**
	 * Writes the option that clears the {@link SelectField}.
	 */
	private void writeNoValueOption(DisplayContext context, TagWriter out, SelectField field, Set<?> selection,
			int position) throws IOException {
		String label = getNoValueLabel(context, field);

		// A fixed option must not be deselected.
		boolean fixed = selection.stream().anyMatch(option -> isFixed(field, option));

		writeOption(context, out, field, SelectField.NO_OPTION, "none", position, label, label, ThemeImage.none(),
			null, selection.isEmpty(), fixed);
	}

	/**
	 * The label of the option for no value.
	 *
	 * <p>
	 * If the field has a {@link FormField#getPlaceholder() placeholder}, this is the value that is
	 * in effect while the field itself has no value.
	 * </p>
	 */
	private static String getNoValueLabel(DisplayContext context, SelectField field) throws IOException {
		Object placeholder = field.getPlaceholder();
		if (Utils.isEmpty(placeholder)) {
			return context.getResources().getString(I18NConstants.VALUE_NONE);
		}
		StringBuilder inherited = new StringBuilder();
		SelectFieldUtils.writeSelectionAsTextEditable(inherited, field, SelectFieldUtils.toList(placeholder));
		return context.getResources().getString(I18NConstants.VALUE_INHERITED__VALUE.fill(inherited.toString()));
	}

	/**
	 * Writes a single radio button or checkbox with its label.
	 *
	 * @param optionName
	 *        Identifier of the option that is unique within this control.
	 * @param position
	 *        Index of the option in the display.
	 * @param tooltip
	 *        The tooltip of the label, <code>null</code> for no tooltip.
	 */
	private void writeOption(DisplayContext context, TagWriter out, SelectField field, Object option,
			String optionName, int position, String label, String tooltip, ThemeImage image, String cssClass,
			boolean selected, boolean fixed) throws IOException {
		String widgetID = getID() + "-" + optionName;
		boolean disabled = fixed || field.isDisabled();

		out.beginBeginTag(DIV);
		CssUtil.writeCombinedCssClasses(out, CSS_CLASS_OPTION, cssClass);
		out.endBeginTag();
		{
			if (labelsLeft) {
				writeIcon(context, out, image);
				writeLabelSpan(context, out, label, tooltip, disabled, widgetID);
			}

			out.beginBeginTag(INPUT);
			out.writeAttribute(ID_ATTR, widgetID);
			out.writeAttribute(TYPE_ATTR, field.isMultiple() ? CHECKBOX_TYPE_VALUE : RADIO_TYPE_VALUE);

			if (field.isMultiple()) {
				out.writeAttribute(CLASS_ATTR, FormConstants.IS_CHECKBOX_CSS_CLASS);
			} else {
				out.writeAttribute(CLASS_ATTR, FormConstants.IS_RADIO_CSS_CLASS);
			}

			// Make checkboxes of the same choice group exclusively
			// selectable by assigning them the same name.
			writeQualifiedNameAttribute(out);

			out.writeAttribute(VALUE_ATTR, field.getOptionID(option));
			writeOnClick(out, FormConstants.CHOICE_CONTROL_CLASS, this, null);
			if (selected) {
				out.writeAttribute(CHECKED_ATTR, CHECKED_CHECKED_VALUE);
			}
			if (disabled) {
				out.writeAttribute(DISABLED_ATTR, DISABLED_DISABLED_VALUE);
			}
			if (hasTabIndex()) {
				out.writeAttribute(TABINDEX_ATTR, getTabIndex() + position);
			}
			out.endEmptyTag();

			if (!labelsLeft) {
				writeIcon(context, out, image);
				if (indent) {
					writeLabelSpan(context, out, label, tooltip, disabled, widgetID);
				} else {
					writeLabel(context, out, label, tooltip, disabled, widgetID);
				}
			}
		}
		out.endTag(DIV);
	}

	/**
	 * The tooltip for the given option, <code>null</code> for no tooltip.
	 */
	private static String getTooltip(LabelProvider labelProvider, Object option) {
		if (labelProvider instanceof ResourceProvider resourceProvider) {
			String tooltip = resourceProvider.getTooltip(option);
			return StringServices.isEmpty(tooltip) ? labelProvider.getLabel(option) : tooltip;
		}
		return null;
	}

	/** The CSS class for the given option, or null. */
	protected String getCssClass(LabelProvider labelProvider, Object model) {
		if (labelProvider instanceof ResourceProvider) {
			return ((ResourceProvider) labelProvider).getCssClass(model);
		}
		return null;
	}

	/**
	 * The {@link ThemeImage} for the given option.
	 * <p>
	 * May be {@link ThemeImage#none()} or <code>null</code>.
	 * </p>
	 */
	protected ThemeImage getIcon(LabelProvider labelProvider, Object model) {
		if (labelProvider instanceof ResourceProvider) {
			return ((ResourceProvider) labelProvider).getImage(model, null);
		}
		return ThemeImage.none();
	}

	@Override
	protected void detachInvalidated() {
		super.detachInvalidated();

		resetOptionModel();
	}

	private void initOptionModel(SelectField field) {
		resetOptionModel();

		_optionModel = SelectFieldUtils.getOptionModel(field);
		_optionModel.addOptionListener(this);
	}

	@Override
	public void notifyOptionsChanged(OptionModel<?> sender) {
		resetOptionModel();
		requestRepaint();
	}

	private void resetOptionModel() {
		if (_optionModel != null) {
			_optionModel.removeOptionListener(this);
		}
	}

	private boolean isFixed(SelectField field, Object option) {
        Filter theFixedOptions = field.getFixedOptions();
        if (theFixedOptions != null) {
            return theFixedOptions.accept(option);
        } else {
            return false;
        }
    }

	private Orientation getOrientation() {
		return (orientation == DEFAULT_ORIENTATION)
			? (((SelectField) getFieldModel()).isMultiple() ? Orientation.VERTICAL : Orientation.HORIZONTAL)
			: orientation;
	}

	/**
	 * Sets the orientation for this {@link ChoiceControl}.
	 * 
	 * @see #resetOrientation()
	 */
	public void setOrientation(Orientation newOrientation) {
		boolean change = newOrientation != this.orientation;
		this.orientation = newOrientation;
		if (change) requestRepaint();
	}

	/**
	 * Resets the orientation to default orientation (based on displayed field).
	 * 
	 * @see #setOrientation(Orientation)
	 */
	public void resetOrientation() {
		boolean change = this.orientation != DEFAULT_ORIENTATION;
		this.orientation = DEFAULT_ORIENTATION;
		if (change) requestRepaint();
	}

	/**
	 * Whether the labels should be written left from the choice boxes.
	 * 
	 * @param labelsLeft
	 *        if <code>true</code> the labels are written left from the boxes, otherwise right.
	 */
	public void setLabelsLeft(boolean labelsLeft) {
		boolean change = labelsLeft != this.labelsLeft;
		this.labelsLeft = labelsLeft;
		if (change) requestRepaint();
	}

	/**
	 * Whether some space should be written between the label and the corresponding choice box.
	 */
	public void setIndent(boolean newIndent) {
		boolean change = newIndent != this.indent;
		this.indent = newIndent;
		if (change) requestRepaint();
	}

	@Override
	protected void writeImmutable(DisplayContext context, TagWriter out) throws IOException {
		FormField field = (FormField) getModel();

		out.beginBeginTag(DIV);
		writeControlAttributes(context, out);
		out.endBeginTag();
		{
			SelectFieldUtils.writeSelectionImmutable(context, out, field);
		}
		out.endTag(DIV);
	}

	private void writeIcon(DisplayContext context, TagWriter out, ThemeImage image) throws IOException {
		if (image == null || image.equals(ThemeImage.none())) {
			return;
		}
		XMLTag icon = image.toIcon();

		icon.beginBeginTag(context, out);
		out.writeAttribute(HTMLConstants.CLASS_ATTR, CSS_CLASS_ICON);
		icon.endBeginTag(context, out);
		icon.endTag(context, out);
	}

	private void writeLabelSpan(DisplayContext context, TagWriter out, String label, String tooltip, boolean disabled,
			String widgetID) throws IOException {
		String cssClassLabelPosition = labelsLeft ? "cChoice-labelLeft" : "cChoice-labelRight";
		out.beginBeginTag(SPAN);
		out.writeAttribute(CLASS_ATTR, cssClassLabelPosition);
		out.endBeginTag();
		{
			writeLabel(context, out, label, tooltip, disabled, widgetID);
		}
		out.endTag(SPAN);
	}

	private static void writeLabel(DisplayContext context, TagWriter out, String label, String tooltip,
			boolean disabled, String widgetID) throws IOException {
		out.beginBeginTag(LABEL);
		out.writeAttribute(FOR_ATTR, widgetID);
		if (!StringServices.isEmpty(tooltip)) {
			OverlibTooltipFragmentGenerator.INSTANCE.writeTooltipAttributes(context, out, tooltip);
		}
		if (disabled) {
			out.writeAttribute(CLASS_ATTR, "disabled");
		}
		out.endBeginTag();
		{
			out.writeText(label);
		}
		out.endTag(LABEL);
	}

	@Override
	protected void internalHandleValueChanged(FormField field, Object oldValue, Object newValue) {
		requestRepaint();
	}

	@Override
	public Bubble handleMandatoryChanged(FormField sender, Boolean oldValue, Boolean newValue) {
		// The option for no value is only offered for a non-mandatory field.
		return repaintOnEvent(sender);
	}

	@Override
	public void internalHandleDisabledEvent(FormMember sender, Boolean oldValue, Boolean newValue) {
		// Could be optimized.
		requestRepaint();
	}

	private List<?> getOptionsListSorted(SelectField field) {
		return SelectFieldUtils.getOptionAndSelectionOuterJoinOrdered(field);
	}

}
