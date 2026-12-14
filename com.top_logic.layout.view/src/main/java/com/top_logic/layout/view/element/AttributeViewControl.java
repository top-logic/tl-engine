/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;
import java.util.Objects;
import java.util.function.BiFunction;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl;
import com.top_logic.layout.react.control.layout.ReactFormGroupControl.GroupBorder;
import com.top_logic.layout.view.ReferenceElement;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewRef;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.form.AttributeModeTracker;
import com.top_logic.layout.view.form.AttributeModeTracker.AttributeMode;
import com.top_logic.layout.view.form.AttributeOptions;
import com.top_logic.layout.view.form.FormControl;
import com.top_logic.layout.view.form.FormModel;
import com.top_logic.layout.view.form.FormModelListener;
import com.top_logic.layout.view.form.TLAttributeView;
import com.top_logic.layout.view.form.TLInputControl;
import com.top_logic.layout.view.form.SwitchableFormModel;
import com.top_logic.layout.view.form.ViewOnlyFormModel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.util.Resources;

/**
 * Shows an attribute of the object of a form either by the view its {@link TLAttributeView} names, by
 * the table of its parts, or by a default content, deciding anew whenever the form shows another
 * object.
 *
 * <p>
 * The attribute is resolved by its name on the type of the form's current object. If it has a
 * {@link TLAttributeView}, the named view is embedded (see
 * {@link ReferenceElement#of(com.top_logic.layout.view.form.EmbeddedViewAnnotation)}, which shows a
 * placeholder for a view file that cannot be loaded and binds the self channel of the annotation),
 * optionally framed by a group titled with the label of the attribute. A composition without {@link TLAttributeView} is shown in the same
 * way by the table of its parts, see {@link CompositionTableElement#forAttribute(String)}, unless an
 * input control is chosen for it - by the place of use or by a {@link TLInputControl} annotation.
 * Otherwise - and while the form shows no object - the default content is shown, e.g. the input of
 * the attribute. The default content stays when the form shows an object of another type whose
 * attribute is shown by its default content as well: it follows the object by itself.
 * </p>
 *
 * <p>
 * The embedded view or table is built in a context sharing the form, so that its content edits the
 * form's object. Inside it, the attribute is
 * {@link #isInsideAttributeView(ViewContext, FormModel, String) marked}, so that an element showing the same attribute does not repeat what the place of use
 * shows: a <code>&lt;field&gt;</code> shows the input without label instead of embedding the view
 * again, a <code>&lt;composition-table&gt;</code> shows no title.
 * </p>
 *
 * <p>
 * The embedded view or table follows the display mode of the attribute (see
 * {@link AttributeModeTracker}): for an attribute that is hidden statically or that the user may
 * not read, nothing is built; for an attribute hidden by a dynamic mode, the view is hidden. The content of the view follows the
 * edit mode of the form; its fields follow the display modes of their own attributes. An attribute
 * that cannot be edited while the form is edited - read-only by its mode, not writable by the
 * current user, or shown read-only by the place of use - shows its view over a
 * {@link ViewOnlyFormModel}: the content displays the values the form holds without editing them.
 * When this changes while the form is edited, the content stays with the changes entered in it. It
 * also stays, without being displayed, while the user may not read the attribute during the edit.
 * </p>
 */
public class AttributeViewControl extends ReactContentSwapControl implements FormModelListener {

	/**
	 * Segment of the {@link ViewContext#getPersonalizationKey() personalization key} under which
	 * the content showing the attribute is built.
	 */
	private static final String ATTRIBUTE_VIEW_SEGMENT = "attributeView";

	/**
	 * The kind of content shown.
	 */
	private enum Kind {
		/** The default content. */
		DEFAULT,

		/** The view of the attribute. */
		VIEW,

		/** The table of the parts of a composition. */
		PARTS,

		/** Nothing: the attribute must not be displayed. */
		NONE;
	}

	private final FormModel _formModel;

	private final String _attribute;

	private final UIElement _defaultContent;

	private final boolean _frame;

	private final ResKey _label;

	private final boolean _fullLine;

	private final String _viewCssClass;

	private final boolean _readOnly;

	private final boolean _partsTable;

	private final AttributeModeTracker _modeTracker;

	/** The kind of the shown content, {@code null} before the first. */
	private Kind _shownKind;

	/** The attribute whose view is shown, {@code null} if no view is shown. */
	private TLStructuredTypePart _shownPart;

	/** The view file shown, {@code null} if no view is shown. */
	private String _shownView;

	/** Whether the shown view or table displays the values only. */
	private boolean _shownViewOnly;

	/**
	 * The form model the shown view or table is built over, {@code null} if it can never be edited.
	 */
	private SwitchableFormModel _contentModel;

	/**
	 * Creates a {@link AttributeViewControl}.
	 *
	 * @param context
	 *        The context of the element, holding the form.
	 * @param formModel
	 *        The form whose object holds the attribute.
	 * @param attribute
	 *        The name of the attribute.
	 * @param defaultContent
	 *        The content shown for an attribute without {@link TLAttributeView}.
	 * @param frame
	 *        Whether the view of the attribute is framed by a group titled with the label of the
	 *        attribute; otherwise it is embedded bare.
	 * @param label
	 *        The title of the frame, {@code null} for the label of the attribute.
	 * @param fullLine
	 *        Whether the frame spans all columns of the surrounding form grid.
	 * @param viewCssClass
	 *        The CSS class of the frame, or of the bare view, {@code null} for none.
	 * @param readOnly
	 *        Whether the view displays the values only, also while the form is edited.
	 * @param partsTable
	 *        Whether a composition without {@link TLAttributeView} is shown by the table of its parts,
	 *        framed as a view; otherwise by the default content. The place of use declines the
	 *        table where it chooses an input control for the attribute.
	 */
	public AttributeViewControl(ViewContext context, FormModel formModel, String attribute, UIElement defaultContent,
			boolean frame, ResKey label, boolean fullLine, String viewCssClass, boolean readOnly, boolean partsTable) {
		super(context);
		_formModel = formModel;
		_attribute = attribute;
		_defaultContent = defaultContent;
		_frame = frame;
		_label = label;
		_fullLine = fullLine;
		_viewCssClass = viewCssClass;
		_readOnly = readOnly;
		_partsTable = partsTable;
		FormControl formControl = formModel.getFormControl();
		_modeTracker = new AttributeModeTracker(formControl, () -> update(false));
		_modeTracker.followCommits(this, formControl);
		formModel.addFormModelListener(this);
		addCleanupAction(this::dispose);
		update(false);
	}

	/**
	 * Whether the given context is inside the view of the {@link TLAttributeView} of the given attribute
	 * of the object of the given form.
	 *
	 * <p>
	 * There, the place of use of the view names the attribute - the title of the group framing the
	 * view, of a dialog, or the decoration of the view embedding it without frame. An element
	 * showing the attribute itself does not name it again: a <code>&lt;field&gt;</code> shows the
	 * input of the attribute without its label instead of embedding the view again, a
	 * <code>&lt;composition-table&gt;</code> shows no title.
	 * </p>
	 *
	 * <p>
	 * The same holds inside the frame of the table of the parts of a composition shown for the
	 * composition.
	 * </p>
	 */
	public static boolean isInsideAttributeView(ViewContext context, FormModel formModel, String attribute) {
		for (Embedding embedding = context.getScope(Embedding.class); embedding != null; embedding = embedding.outer()) {
			if (embedding.formModel() == formModel && embedding.attribute().equals(attribute)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The given context marked as the inside of the view of the {@link TLAttributeView} of the given
	 * attribute of the object of the given form, see
	 * {@link #isInsideAttributeView(ViewContext, FormModel, String)}.
	 *
	 * @param context
	 *        The context the content of the view is built in, sharing the given form.
	 * @param formModel
	 *        The form the content of the view is built for.
	 * @param attribute
	 *        The name of the attribute.
	 */
	public static ViewContext markInsideAttributeView(ViewContext context, FormModel formModel, String attribute) {
		return context.withScope(Embedding.class,
			new Embedding(formModel, attribute, context.getScope(Embedding.class)));
	}

	/**
	 * Builds the control of the view a {@link TLAttributeView} names, without frame.
	 *
	 * @param context
	 *        The context to build the view in, {@link #markInsideAttributeView(ViewContext, FormModel,
	 *        String) marked} as the inside of the view.
	 * @param attributeView
	 *        The annotation naming the view file.
	 * @param fullLine
	 *        Whether the view spans all columns of the form grid it stands in.
	 */
	public static ReactControl createView(ViewContext context, TLAttributeView attributeView, boolean fullLine) {
		return viewControl(context, ReferenceElement.of(attributeView), fullLine);
	}

	private void dispose() {
		_formModel.removeFormModelListener(this);
		_modeTracker.detach();
	}

	@Override
	public void onFormStateChanged(FormModel source) {
		update(true);
	}

	/**
	 * Shows what the attribute of the current object is displayed with.
	 *
	 * @param formChanged
	 *        Whether the form notifies a change of its state, also to the content shown.
	 */
	private void update(boolean formChanged) {
		if (isDisposed()) {
			// A form notifies a snapshot of its listeners.
			return;
		}
		TLObject object = _formModel.getCurrentObject();
		TLStructuredTypePart part =
			object == null || !object.tValid() ? null : object.tType().getPart(_attribute);
		TLAttributeView attributeView = part == null ? null : part.getAnnotation(TLAttributeView.class);
		boolean parts = attributeView == null && _partsTable && showsPartsTable(part);
		if (attributeView == null && !parts) {
			_modeTracker.detach();
			_modeTracker.forgetRights();
			// The default content follows the mode of the attribute itself.
			setHidden(false);
			if (_shownKind != Kind.DEFAULT) {
				show(Kind.DEFAULT, null, null, List.of(_defaultContent), getViewContext().childContext(ATTRIBUTE_VIEW_SEGMENT));
			}
			return;
		}

		if (!_modeTracker.checkDisplayable(object, part)) {
			// No content of the view reaches the client.
			_modeTracker.detach();
			if (_shownPart != null && _shownPart == part && _formModel.getFormControl().isEditMode()) {
				// The changes entered in the content are saved, as far as the user may write them.
				withholdContent();
				setViewOnly(true, formChanged);
			} else if (_shownKind != Kind.NONE) {
				show(Kind.NONE, null, null, List.of(), getViewContext().childContext(ATTRIBUTE_VIEW_SEGMENT));
			}
			return;
		}

		_modeTracker.attach(part);
		boolean editMode = _formModel.isEditMode();
		AttributeMode mode = _modeTracker.computeMode(object, editMode, _readOnly);
		Kind kind = parts ? Kind.PARTS : Kind.VIEW;
		ViewRef view = parts ? null : attributeView.getView();
		String viewPath = parts ? null : view.fullPath();
		boolean sameView = _shownKind == kind && _shownPart == part && Objects.equals(viewPath, _shownView);
		// Outside edit mode, the content displays the values anyway: whether it may edit them is
		// decided when the form is edited.
		boolean viewOnly = editMode ? !mode.editable() : sameView ? _shownViewOnly : _readOnly;
		if (sameView) {
			restoreContent();
			setViewOnly(viewOnly, formChanged);
		} else {
			_contentModel = _readOnly ? null : new SwitchableFormModel(_formModel, viewOnly);
			FormModel contentModel = _readOnly ? new ViewOnlyFormModel(_formModel) : _contentModel;
			ViewContext viewContext = markInsideAttributeView(getViewContext().childContext(ATTRIBUTE_VIEW_SEGMENT),
				contentModel, _attribute);
			viewContext.setFormModel(contentModel);
			_shownViewOnly = viewOnly;
			UIElement content = parts ? partsElement(part) : viewElement(attributeView, part);
			show(kind, part, viewPath, List.of(content), viewContext);
		}
		setHidden(!mode.visible());
	}

	private void setViewOnly(boolean viewOnly, boolean formChanged) {
		if (_contentModel == null || viewOnly == _shownViewOnly) {
			return;
		}
		_shownViewOnly = viewOnly;
		_contentModel.setViewOnly(viewOnly);
		if (!formChanged) {
			_contentModel.fireFormStateChanged();
		}
	}

	private void show(Kind kind, TLStructuredTypePart part, String view, List<UIElement> content,
			ViewContext contentContext) {
		_shownKind = kind;
		_shownPart = part;
		_shownView = view;
		showContent(content, contentContext, null);
	}

	/**
	 * Whether the given attribute is shown by the table of its parts where the place of use
	 * chooses no input control for it: a composition for which no {@link TLInputControl} is
	 * annotated.
	 *
	 * @param part
	 *        The attribute, {@code null} for none.
	 */
	public static boolean showsPartsTable(TLStructuredTypePart part) {
		return part != null && AttributeOptions.isComposition(part) && part.getAnnotation(TLInputControl.class) == null;
	}

	/**
	 * The element showing the given view of the given attribute: the view itself, or the view in a
	 * group titled with the label of the attribute.
	 */
	private UIElement viewElement(TLAttributeView attributeView, TLStructuredTypePart part) {
		ReferenceElement reference = ReferenceElement.of(attributeView);
		return framed(part, (context, fullLine) -> viewControl(context, reference, fullLine.booleanValue()));
	}

	/**
	 * The element showing the table of the parts of the given composition: the table itself, or
	 * the table in a group titled with the label of the composition.
	 *
	 * <p>
	 * A table spans all columns of a form grid anyway.
	 * </p>
	 */
	private UIElement partsElement(TLStructuredTypePart part) {
		CompositionTableElement table = CompositionTableElement.forAttribute(_attribute);
		return framed(part, (context, fullLine) -> (ReactControl) context.createControl(table));
	}

	/**
	 * The element showing the content the given function builds, either bare or in a group titled
	 * with the label of the given attribute.
	 *
	 * @param builder
	 *        Builds the content in the given context; the flag tells whether the content spans all
	 *        columns of the form grid it stands in.
	 */
	private UIElement framed(TLStructuredTypePart part, BiFunction<ViewContext, Boolean, ReactControl> builder) {
		if (!_frame) {
			return context -> {
				ReactControl result = builder.apply(context, Boolean.valueOf(_fullLine));
				result.setCssClass(_viewCssClass);
				return result;
			};
		}
		String title = _label != null ? Resources.getInstance().getString(_label)
			: MetaLabelProvider.INSTANCE.getLabel(part);
		return context -> {
			// The content takes the whole width of the group, not one column of its grid.
			ReactControl content = builder.apply(context, Boolean.TRUE);
			// The look of a <group> without settings of its own.
			ReactFormGroupControl result = new ReactFormGroupControl(context, title, false, false, GroupBorder.NONE,
				_fullLine, List.of(), List.of(content));
			result.setCssClass(_viewCssClass);
			return result;
		};
	}

	/**
	 * Builds the control of the embedded view.
	 *
	 * @param fullLine
	 *        Whether the view spans all columns of the form grid it stands in.
	 */
	private static ReactControl viewControl(ViewContext context, ReferenceElement reference, boolean fullLine) {
		ReactControl result = (ReactControl) context.createControl(reference);
		if (result instanceof ViewUnitControl unit) {
			unit.setFullLine(fullLine);
		}
		return result;
	}

	/**
	 * Marks the attributes of a form whose {@link TLAttributeView} the content of a context is built
	 * for.
	 *
	 * @param formModel
	 *        The form whose object holds the attribute.
	 * @param attribute
	 *        The name of the attribute.
	 * @param outer
	 *        The mark of an enclosing view, {@code null} for none.
	 */
	private record Embedding(FormModel formModel, String attribute, Embedding outer) {
		// Pure data.
	}

}
