/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.annotation.InApp;
import com.top_logic.basic.CalledByReflection;
import com.top_logic.basic.config.InstantiationContext;
import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.TagName;
import com.top_logic.basic.config.annotation.TreeProperty;
import com.top_logic.basic.config.annotation.TypeIcon;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.ClassDefault;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.form.values.edit.AllInAppImplementations;
import com.top_logic.layout.form.values.edit.annotation.Options;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.select.SelectDisplay;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.form.AttributeFieldControl;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.SelectControlProvider;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.form.ViewOnlyFormModel;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.LabelPosition;
import com.top_logic.model.annotate.LabelPositionAnnotation;
import com.top_logic.model.annotate.ui.ReferenceDisplay;
import com.top_logic.model.util.TLModelUtil;

/**
 * Declarative {@link UIElement} that creates an {@link AttributeFieldControl} for a single model
 * attribute.
 *
 * <p>
 * Must be nested inside a {@link FormElement}. Resolves the enclosing {@link FormModel} from the
 * {@link ViewContext} and creates a chrome-wrapped field control for the configured attribute.
 * </p>
 *
 * <p>
 * An attribute of the form's object with a {@link TLAttributeView} is shown by the view it names
 * instead, see {@link AttributeViewControl}. Inside that view, a field for the same attribute shows
 * its input without label - the place of use names the attribute -, unless the field configures a
 * label or a label position of its own.
 * </p>
 *
 * <p>
 * The field of a composition is the table of its parts, the same table a
 * {@link AttributeTableElement <code>&lt;attribute-table&gt;</code>} without column declaration
 * shows, titled with the label of the composition in its own title bar, which holds its toolbar
 * and the explanation of the composition as well; inside the view of the composition, the table
 * without title. So is the field of a reference whose values are chosen in a
 * {@link SelectDisplay#TABLE table} - by its {@link ReferenceDisplay} annotation (at the attribute
 * or at its type) or by the <code>display</code> of the {@link SelectControlProvider} chosen as
 * {@link Config#getInputControl() input control}. The field follows the display mode of the
 * attribute as any field does. Any other input control chosen for the attribute - by the field or
 * by a {@link TLInputControl} annotation - edits it instead, see
 * {@link AttributeViewControl#showsTable(TLStructuredTypePart, PolymorphicConfiguration)}.
 * </p>
 */
@InApp
public class FieldElement implements UIElement {

	/**
	 * Configuration for {@link FieldElement}.
	 */
	@TagName(Config.TAG_NAME)
	@TypeIcon("css:bi bi-input-cursor")
	public interface Config extends UIElement.Config {

		/** Tag name of the element in a view configuration. */
		String TAG_NAME = "field";

		@Override
		@ClassDefault(FieldElement.class)
		Class<? extends UIElement> getImplementationClass();

		/** Configuration name for {@link #getAttribute()}. */
		String ATTRIBUTE = "attribute";

		/** Configuration name for {@link #getLabel()}. */
		String LABEL = "label";

		/** Configuration name for {@link #getReadonly()}. */
		String READONLY = "readonly";

		/** Configuration name for {@link #getLabelPosition()}. */
		String LABEL_POSITION = "label-position";

		/** Configuration name for {@link #getFullLine()}. */
		String FULL_LINE = "full-line";

		/** Configuration name for {@link #getInputControl()}. */
		String INPUT_CONTROL = "input-control";

		/** Configuration name for {@link #getFrame()}. */
		String FRAME = "frame";

		/**
		 * The name of the model attribute to display.
		 */
		@Name(ATTRIBUTE)
		@Mandatory
		String getAttribute();

		/**
		 * Optional label override for the field.
		 *
		 * <p>
		 * If not set, the label is derived from the model attribute.
		 * </p>
		 */
		@Name(LABEL)
		ResKey getLabel();

		/**
		 * Whether the field should always be read-only regardless of form edit mode.
		 *
		 * <p>
		 * An attribute with a {@link TLAttributeView} shows its view displaying the values only.
		 * </p>
		 */
		@Name(READONLY)
		boolean getReadonly();

		/**
		 * Where the field renders its label relative to the input, e.g. {@code hide-label} for a
		 * label-less field.
		 *
		 * <p>
		 * With {@code placeholder}, the label is not shown beside the field but as placeholder in
		 * the empty input, and remains the accessible name of the input. An input that shows no
		 * placeholder - a checkbox, a slider, a table - shows no label, as with {@code hide-label}.
		 * </p>
		 *
		 * <p>
		 * If not set, the position falls back to a {@link LabelPositionAnnotation} on the model
		 * attribute, and without one to the responsive default of the enclosing form layout.
		 * </p>
		 */
		@Name(LABEL_POSITION)
		@Nullable
		LabelPosition getLabelPosition();

		/**
		 * Whether the field takes a row of the form grid to itself instead of sharing one with the
		 * fields around it.
		 *
		 * <p>
		 * For a field whose input is not a single line - a collection of configurations, a text
		 * area, a table - a column of the grid is too narrow to read, and the fields beside it are
		 * dragged to its height.
		 * </p>
		 *
		 * <p>
		 * Three-valued on purpose: left unset, the model attribute still decides, as in the classic
		 * user interface - its annotation, else the kind of its value, e.g. a multi-line text - so
		 * a view says something here only where it wants to depart from what the model already
		 * says.
		 * </p>
		 *
		 * @implNote The model's decision is
		 *           {@link com.top_logic.element.meta.AttributeOperations#renderWholeLine(com.top_logic.model.TLStructuredTypePart, com.top_logic.element.meta.form.EditContext)}.
		 */
		@Name(FULL_LINE)
		@Nullable
		Boolean getFullLine();

		/**
		 * The control editing the attribute here, overriding the one the model implies.
		 *
		 * <p>
		 * The same choice as the {@link TLInputControl} annotation of a model attribute offers,
		 * made where the field is displayed instead of where the attribute is defined. A control
		 * that belongs to one place in the user interface - an editor whose toolbar opens a
		 * dialog of this view, say - is chosen here, so that the model keeps saying what the
		 * attribute is and the view says how it is presented.
		 * </p>
		 *
		 * <p>
		 * Left unset, the control is the one the attribute's own annotation, its type or the kind
		 * of value it holds leads to.
		 * </p>
		 */
		@Name(INPUT_CONTROL)
		@Nullable
		@Options(fun = AllInAppImplementations.class)
		@TreeProperty
		PolymorphicConfiguration<? extends ReactFieldControlProvider> getInputControl();

		/**
		 * Whether the view a {@link TLAttributeView} of the attribute names is framed by a group titled
		 * with the label of the attribute.
		 *
		 * <p>
		 * The view brings no frame of its own. Without a frame, it is embedded bare, so that the
		 * view containing this field decorates it, e.g. with a panel of its own. The table of the
		 * values of a composition without {@link TLAttributeView}, or of a reference shown as table,
		 * is framed by its own title bar, without frame it shows no title. For any other
		 * attribute without {@link TLAttributeView}, the setting has no effect.
		 * </p>
		 *
		 * <p>
		 * The title of the frame or of the table is the {@link #getLabel() label} of this field, if set. Whether
		 * the frame takes a row of the form grid to itself follows {@link #getFullLine()}, a frame
		 * takes a row by default.
		 * </p>
		 */
		@Name(FRAME)
		@BooleanDefault(true)
		boolean getFrame();
	}

	/**
	 * Segment of the {@link ViewContext#getPersonalizationKey() personalization key} under which
	 * the table of the parts of a composition is built that displays the parts only.
	 */
	private static final String READ_ONLY_SEGMENT = "readOnly";

	private final Config _config;

	/**
	 * Creates a new {@link FieldElement} from configuration.
	 */
	@CalledByReflection
	public FieldElement(InstantiationContext context, Config config) {
		_config = config;
	}

	@Override
	public IReactControl createControl(ViewContext context) {
		// 1. Get FormModel from context.
		FormModel formModel = context.getFormModel();
		if (formModel == null) {
			throw new IllegalStateException(
				"FieldElement must be nested inside a FormElement. No FormModel found in ViewContext.");
		}

		String attribute = _config.getAttribute();
		if (AttributeViewControl.isInsideAttributeView(context, formModel, attribute)) {
			if (showsPartsTable(formModel)) {
				return createPartsTable(context, formModel);
			}
			// The place of use names the attribute: its input does not name it again, unless the
			// view says otherwise.
			LabelPosition labelPosition = _config.getLabelPosition();
			if (labelPosition == null && _config.getLabel() == null) {
				labelPosition = LabelPosition.HIDE_LABEL;
			}
			return createInput(context, formModel, labelPosition);
		}
		Boolean fullLine = _config.getFullLine();
		return new AttributeViewControl(context, formModel, attribute,
			inputContext -> createInput(inputContext, formModel, _config.getLabelPosition()), _config.getFrame(),
			_config.getLabel(), fullLine == null || fullLine.booleanValue(), _config.getCssClass(),
			_config.getReadonly(), _config.getInputControl());
	}

	/**
	 * Creates the table of the values of the attribute inside the view of the attribute, where the
	 * place of use names the attribute: the table shows no title.
	 */
	private IReactControl createPartsTable(ViewContext context, FormModel formModel) {
		String attribute = _config.getAttribute();
		ViewContext tableContext = context;
		if (_config.getReadonly()) {
			FormModel viewOnly = new ViewOnlyFormModel(formModel);
			tableContext = AttributeViewControl.markInsideAttributeView(context.childContext(READ_ONLY_SEGMENT), viewOnly,
				attribute);
			tableContext.setFormModel(viewOnly);
		}
		ReactControl table = (ReactControl) tableContext.createControl(AttributeTableElement.forAttribute(attribute));
		table.setCssClass(_config.getCssClass());
		return table;
	}

	/**
	 * Whether the attribute of the object of the given form is shown by the table of its values
	 * inside its own view.
	 *
	 * <p>
	 * The view of an attribute is built anew for another attribute (see {@link AttributeViewControl}),
	 * so the attribute resolved for the current object is the one of the view.
	 * </p>
	 */
	private boolean showsPartsTable(FormModel formModel) {
		TLObject object = formModel.getCurrentObject();
		if (object == null || !object.tValid()) {
			return false;
		}
		return AttributeViewControl.showsTable(object.tType().getPart(_config.getAttribute()),
			_config.getInputControl());
	}

	/**
	 * Creates the chrome-wrapped input of the attribute.
	 *
	 * @param labelPosition
	 *        Where the label is shown, {@code null} to let the attribute decide.
	 */
	private IReactControl createInput(ViewContext context, FormModel formModel, LabelPosition labelPosition) {
		// The form whose edit session the field takes part in - the model itself, or the form a
		// nested model (e.g. the fields of a referenced object) belongs to.
		FormControl formControl = formModel.getFormControl();

		// 2. Create AttributeFieldControl (self-registers as FormModelListener).
		AttributeFieldControl fieldControl =
			new AttributeFieldControl(context, formModel, formControl, _config.getAttribute(),
				_config.getLabel(), _config.getReadonly(), labelPosition,
				_config.getFullLine(), _config.getInputControl());

		// 3. Create the chrome-wrapped control.
		ReactFormFieldChromeControl chrome = fieldControl.createChromeControl();
		chrome.setCssClass(_config.getCssClass());

		return chrome;
	}

	/**
	 * Writes a <code>&lt;field&gt;</code> element for each attribute of the given type, including
	 * the inherited ones.
	 *
	 * <p>
	 * The inherited attributes come first, starting with the root of the type hierarchy, see
	 * {@link TLModelUtil#getAllPartsInheritedFirst(TLClass)}.
	 * </p>
	 *
	 * <p>
	 * Attributes {@link DisplayAnnotations#isHidden(com.top_logic.model.annotate.AnnotationLookup)
	 * hidden} by the model get no field, as they get no column in a table.
	 * </p>
	 *
	 * @param out
	 *        The writer of the XML text of a view, positioned inside a form or a
	 *        <code>&lt;fields&gt;</code> grid.
	 * @param type
	 *        The type whose attributes are edited.
	 */
	public static void writeFields(TagWriter out, TLClass type) {
		writeFields(out, type, null);
	}

	/**
	 * Writes a <code>&lt;field&gt;</code> element for each attribute of the given type, leaving
	 * out the attributes declared by the given generalization and its own generalizations.
	 *
	 * <p>
	 * An attribute is left out if the type declaring it is <code>without</code> or one of its
	 * generalizations. An attribute declared anew by a specialization of <code>without</code>
	 * (e.g. an override) gets a field. Otherwise as {@link #writeFields(TagWriter, TLClass)}.
	 * </p>
	 *
	 * @param out
	 *        The writer of the XML text of a view, positioned inside a form or a
	 *        <code>&lt;fields&gt;</code> grid.
	 * @param type
	 *        The type whose attributes are edited.
	 * @param without
	 *        The type whose attributes get no field, <code>null</code> to write a field for each
	 *        attribute.
	 */
	public static void writeFields(TagWriter out, TLClass type, TLClass without) {
		for (TLStructuredTypePart part : TLModelUtil.getAllPartsInheritedFirst(type)) {
			if (DisplayAnnotations.isHidden(part)) {
				continue;
			}
			if (without != null && part.getOwner() instanceof TLClass owner
				&& TLModelUtil.isGeneralization(owner, without)) {
				continue;
			}
			out.beginBeginTag(Config.TAG_NAME);
			out.writeAttribute(Config.ATTRIBUTE, part.getName());
			out.endEmptyTag();
		}
	}

}
