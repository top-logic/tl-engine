/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.List;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.basic.config.PolymorphicConfiguration;
import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.AttributeOperations;
import com.top_logic.element.meta.SimpleEditContext;
import com.top_logic.element.meta.form.EditContext;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.LabelDescription;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.form.FieldUnitDisplay;
import com.top_logic.layout.react.control.form.OwnerDependentDisplay;
import com.top_logic.layout.react.control.form.PendingInput;
import com.top_logic.layout.react.control.form.ReactFormFieldControl;
import com.top_logic.layout.react.control.form.ReactTextInputControl;
import com.top_logic.layout.react.control.layout.ReactFormFieldChromeControl;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.view.form.AttributeModeTracker.AttributeMode;
import com.top_logic.layout.view.model.ReadValues;
import com.top_logic.layout.view.model.TracedComputationObserver;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.LabelPosition;
import com.top_logic.model.annotate.LabelPositionAnnotation;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.annotate.RenderWholeLineAnnotation;
import com.top_logic.model.annotate.ui.TLCssClass;
import com.top_logic.model.form.ConstraintValidationListener;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.util.Resources;

/**
 * Per-field session object that bridges a model attribute to a React input control wrapped in
 * {@link ReactFormFieldChromeControl chrome}.
 *
 * <p>
 * Implements {@link FormModelListener} and self-registers on the {@link FormModel}. When the form
 * state changes (object switch, edit mode toggle, apply), pulls the current object and edit mode
 * from the {@link FormModel} and updates the inner control and chrome accordingly.
 * </p>
 *
 * <p>
 * The field follows the model access rights of the current user on the displayed object (see
 * {@link ModelAccessPolicy#onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)}): a
 * value the user may not read is hidden and never sent to the client, a value the user may not
 * write cannot be edited.
 * </p>
 *
 * <p>
 * The static visibility of the attribute is its create visibility
 * ({@link DisplayAnnotations#getCreateVisibility(com.top_logic.model.TLModelPart)}) while the
 * displayed object is a new one that is not stored yet - a transient object or an overlay of one,
 * e.g. the draft of a create dialog -, and its visibility otherwise. A dynamic {@link ModeSelector}
 * of the attribute takes precedence over both. The mode is decided by an
 * {@link AttributeModeTracker}.
 * </p>
 *
 * <p>
 * The fallback value of an attribute with a {@link com.top_logic.model.fallback.StorageWithFallback}
 * is shown as placeholder, see {@link FallbackPlaceholder}.
 * </p>
 *
 * <p>
 * Everything the field computes follows the objects it is computed from: its value, if the attribute
 * is derived or has a fallback and is not editable here, its placeholder, its dynamic mode, its
 * {@link TLUnit unit} and its {@link TLCssClass CSS class}. While the field is displayed, a
 * {@link TracedComputationObserver} runs the computation again when a commit changes one of the
 * attribute values the computation has read. An input of the user is kept.
 * </p>
 *
 * <p>
 * The field follows the rights of the user as well, whatever commit gives or takes them: it is
 * hidden while the user may not read the value, and read-only while the user may not write it. What
 * happens to an input already made is decided by the {@link AttributeModeTracker}.
 * </p>
 *
 * <p>
 * The field lives exactly as long as its {@link #createChromeControl() chrome}: disposing the chrome
 * deregisters the field from the {@link FormModel} and releases its model, so a form that outlives
 * the field (e.g. a field inside a switch or a visible-if within the form) no longer reaches it.
 * </p>
 */
public class AttributeFieldControl implements FormModelListener, FormParticipant {

	private final ReactContext _context;

	private final FormModel _formModel;

	private final FormControl _formControl;

	private final String _attributeName;

	private final ResKey _labelOverride;

	private final boolean _forceReadonly;

	private final LabelPosition _labelPositionOverride;

	private final Boolean _fullLineOverride;

	private final PolymorphicConfiguration<? extends ReactFieldControlProvider> _inputControl;

	/** See {@link #setDebounce(Long)}. */
	private Long _debounce;

	private AttributeFieldModel _model;

	private FieldModelListener _modelListener;

	private ConstraintValidationListener _validationListener;

	private ReactFormFieldChromeControl _chrome;

	private ReactControl _innerControl;

	/**
	 * Computes the value of the field, if it is {@link AttributeFieldModel#isTraced() computed}.
	 * Created with the {@link #_chrome}, as {@link #_unit} and {@link #_attributeCssClass}.
	 */
	private ObservedComputation<Object> _value;

	/** Computes the {@link TLUnit unit} of the field. */
	private ObservedComputation<String> _unit;

	/** Computes the class the {@link #_cssClass} answers for the displayed value. */
	private ObservedComputation<String> _attributeCssClass;

	/** Shows the fallback of the displayed attribute, {@code null} while no value is displayed. */
	private FallbackPlaceholder _fallback;

	/**
	 * The attribute the {@link #_cssClass} was resolved for, {@code null} before the first one.
	 */
	private TLStructuredTypePart _cssClassPart;

	/**
	 * Computes the CSS class the model annotates to the {@link #_cssClassPart displayed attribute}
	 * from the displayed object and its value, {@code null} for an attribute without such a class,
	 * see {@link AnnotationCssClassProvider}.
	 */
	private BiFunction<Object, Object, String> _cssClass;

	private final FormControl.FieldChangeListener _cssClassListener = this::onCssClassDependencyChanged;

	/**
	 * Whether the {@link #_cssClassListener} observes the form, which it does while the displayed
	 * attribute has a {@link #_cssClass class function}.
	 */
	private boolean _cssClassListenerRegistered;

	private final AttributeModeTracker _modeTracker;

	/**
	 * The attributes the {@link TLUnit unit} of the field was last computed from, whose changes in
	 * the form make it compute the unit again.
	 */
	private ReadAttributes _unitDependencies = new ReadAttributes();

	private final FormControl.FieldChangeListener _unitListener = this::onUnitDependencyChanged;

	private boolean _unitListenerRegistered;

	/**
	 * Whether the {@link #getChromeControl() chrome} has been disposed, which ends the life of this
	 * field.
	 */
	private boolean _disposed;

	/**
	 * Creates a new {@link AttributeFieldControl} and registers as listener on the form model.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param formModel
	 *        The form model to observe.
	 * @param formControl
	 *        The concrete form control (for triggering dirty state updates).
	 * @param attributeName
	 *        The name of the model attribute to display.
	 * @param labelOverride
	 *        Optional label override, or {@code null} to derive the label from the model.
	 * @param forceReadonly
	 *        Whether the field should always be read-only regardless of form edit mode.
	 * @param labelPositionOverride
	 *        The {@link LabelPosition} configured in the view, or {@code null} to fall back to a
	 *        {@link LabelPositionAnnotation} on the model attribute.
	 */
	public AttributeFieldControl(ReactContext context, FormModel formModel, FormControl formControl,
			String attributeName, ResKey labelOverride, boolean forceReadonly,
			LabelPosition labelPositionOverride) {
		this(context, formModel, formControl, attributeName, labelOverride, forceReadonly,
			labelPositionOverride, null);
	}

	/**
	 * Creates an {@link AttributeFieldControl} whose field takes a whole row, or shares one, as the
	 * view says rather than as the model attribute says.
	 *
	 * @param fullLineOverride
	 *        What the view decided, or {@code null} to leave the decision to the attribute, see
	 *        {@link AttributeOperations#renderWholeLine(TLStructuredTypePart, com.top_logic.element.meta.form.EditContext)}.
	 */
	public AttributeFieldControl(ReactContext context, FormModel formModel, FormControl formControl,
			String attributeName, ResKey labelOverride, boolean forceReadonly,
			LabelPosition labelPositionOverride, Boolean fullLineOverride) {
		this(context, formModel, formControl, attributeName, labelOverride, forceReadonly,
			labelPositionOverride, fullLineOverride, null);
	}

	/**
	 * Creates an {@link AttributeFieldControl} whose input is the control the display asks for
	 * rather than the one the model attribute implies.
	 *
	 * @param inputControl
	 *        The control editing the attribute here, or {@code null} to let the model decide.
	 *
	 * @implNote The control is resolved through
	 *           {@link FieldControlService#createFieldControl(ReactContext, com.top_logic.model.TLStructuredTypePart, com.top_logic.layout.form.model.FieldModel, PolymorphicConfiguration)},
	 *           its model through
	 *           {@link FieldControlService#createModel(TLObject, TLStructuredTypePart, FormControl, PolymorphicConfiguration)},
	 *           so the model fits the control.
	 */
	public AttributeFieldControl(ReactContext context, FormModel formModel, FormControl formControl,
			String attributeName, ResKey labelOverride, boolean forceReadonly,
			LabelPosition labelPositionOverride, Boolean fullLineOverride,
			PolymorphicConfiguration<? extends ReactFieldControlProvider> inputControl) {
		_inputControl = inputControl;
		_fullLineOverride = fullLineOverride;
		_context = context;
		_formModel = formModel;
		_formControl = formControl;
		_attributeName = attributeName;
		_labelOverride = labelOverride;
		_forceReadonly = forceReadonly;
		_labelPositionOverride = labelPositionOverride;
		_modeTracker = new AttributeModeTracker(formControl, this::onModeDependencyChanged);
		formModel.addFormModelListener(this);
	}

	/**
	 * Sets how long the input waits after the last keystroke before the typed value is written to the
	 * edited object, see {@link FieldSpec#getDebounce()}.
	 *
	 * <p>
	 * Takes effect for the inputs created afterwards, so it is to be set before
	 * {@link #createChromeControl()}.
	 * </p>
	 *
	 * @param debounce
	 *        The delay in milliseconds, or {@code null} for the default behavior of the input.
	 */
	public void setDebounce(Long debounce) {
		_debounce = debounce;
	}

	/**
	 * Creates the chrome-wrapped React control for this field.
	 *
	 * @return The chrome control.
	 */
	public ReactFormFieldChromeControl createChromeControl() {
		TLObject current = _formModel.getCurrentObject();
		if (current == null) {
			_innerControl = newPlaceholder();
			// The view's own decision already applies to the placeholder: a field that will take a
			// whole row should take it before an object is loaded too, or the form re-flows under
			// the reader as soon as one is.
			_chrome = new ReactFormFieldChromeControl(_context, _attributeName,
				false, false, null, null, wirePosition(_labelPositionOverride, false),
				Boolean.TRUE.equals(_fullLineOverride), true, _innerControl);
			initChrome();
			return _chrome;
		}

		TLStructuredTypePart part = resolvePart(current);
		if (part == null || !_modeTracker.checkDisplayable(current, part)) {
			// Attribute not supported by this object's type, or its value must not be shown to the
			// user - hide the field.
			_innerControl = newPlaceholder();
			_chrome = new ReactFormFieldChromeControl(_context, _attributeName,
				false, false, null, null, wirePosition(_labelPositionOverride, false), false, false,
				_innerControl);
			initChrome();
			return _chrome;
		}

		_model = createModel(current, part);
		_formControl.registerParticipant(this);

		addModelListener();

		_innerControl = createInnerControl(part);

		String label = resolveLabel();
		String description = resolveDescription(part);
		boolean dirty = _model.isDirty();
		boolean fullLine = resolveFullLine(part);

		_chrome = new ReactFormFieldChromeControl(_context, label, part.isMandatory(),
			dirty, null, description, null, fullLine, true, _innerControl);
		initChrome();
		// The chrome draws the error of the field's model, also for an input composed of several
		// controls, in which it cannot find the model itself.
		_chrome.setFieldModel(_model);
		_chrome.setTooltipText(description);

		setupMode(part);
		applyMode(_formModel.isEditMode());
		_fallback = createFallback();
		applyUnit();
		applyCssClass();

		return _chrome;
	}

	/**
	 * Completes the {@link #getChromeControl() chrome} just created and ties the lifetime of this
	 * field to it.
	 */
	private void initChrome() {
		_chrome.setAgentName(_attributeName);
		_modeTracker.followCommits(_chrome, _formControl);
		_value = observed(() -> _model != null && _model.isTraced(),
			() -> _model == null ? null : _model.getValue(), this::showValue);
		_unit = observed(() -> _model != null && _innerControl instanceof FieldUnitDisplay,
			this::computeUnit, this::showUnit);
		_attributeCssClass = observed(() -> _model != null && _cssClass != null,
			this::annotatedCssClass, _chrome::setAttributeCssClass);
		_chrome.addCleanupAction(this::dispose);
	}

	private <T> ObservedComputation<T> observed(BooleanSupplier dependsOnModel, Supplier<? extends T> computation,
			Consumer<? super T> display) {
		return new ObservedComputation<>(_chrome, _formControl::getModelScope, dependsOnModel, computation,
			this::checkDisplayable, display);
	}

	private FallbackPlaceholder createFallback() {
		return new FallbackPlaceholder(_model, _innerControl, _chrome, _formControl::getModelScope,
			this::checkDisplayable);
	}

	/**
	 * Ends the life of this field together with its {@link #getChromeControl() chrome}: stops
	 * observing the {@link FormModel} and releases the field model with all listeners it registered
	 * on the form.
	 */
	private void dispose() {
		_disposed = true;
		_formModel.removeFormModelListener(this);
		clearModel();
	}

	@Override
	public void onFormStateChanged(FormModel source) {
		if (_chrome == null || _disposed) {
			// A form notifies a snapshot of its listeners, so a field whose chrome was disposed by
			// the very change being announced can still be reached.
			return;
		}

		TLObject current = source.getCurrentObject();

		if (current == null || !current.tValid()) {
			// The form displays nothing, or an object that is deleted - hide the field. A deleted
			// object must not be dereferenced: an input channel can deliver one, e.g. when the
			// selection it carries is deleted elsewhere.
			_modeTracker.forgetRights();
			hideField();
			return;
		}

		TLStructuredTypePart part = resolvePart(current);

		if (part == null || !_modeTracker.checkDisplayable(current, part)) {
			if (part == null) {
				_modeTracker.forgetRights();
			}
			// Attribute not supported by this object's type, hidden by its static visibility, or the
			// user may not read the value on this object - hide the field together with its value.
			hideField();
			return;
		}

		// Attribute exists - ensure field is visible.
		_chrome.setVisible(true);

		if (_model == null) {
			// First compatible object arrived or re-appearing after hide.
			_model = createModel(current, part);
			_formControl.registerParticipant(this);

			addModelListener();

			_innerControl = createInnerControl(part);

			String description = resolveDescription(part);
			_chrome.setLabel(resolveLabel());
			_chrome.setHelpText(description);
			_chrome.setTooltipText(description);
			_chrome.setFullLine(resolveFullLine(part));
			// The chrome draws the error of the field's model, also for an input composed of
			// several controls, in which it cannot find the model itself.
			_chrome.setFieldModel(_model);
			_chrome.setField(_innerControl);
			// A value displayed again after the user regained the right to read it may be an input.
			_chrome.setDirty(_model.isDirty());

			setupMode(part);
			applyMode(source.isEditMode());
			_fallback = createFallback();
			applyUnit();
			applyCssClass();
			_value.observe();
			return;
		}

		// Rebind existing model to the current object. The observation starts anew below, with what
		// the value is computed from for that object.
		_value.stop();
		if (!_model.keepsInput(current)) {
			_model.setObject(current);
		}
		applyObjectState();
		_formControl.registerParticipant(this);
		_chrome.setDirty(_model.isDirty());

		setupMode(part);
		applyMode(source.isEditMode());
		_fallback.update();
		applyCssClass();

		// Re-wire validation: the overlay changed, so the old listener (bound to the
		// previous overlay by identity) won't match anymore. Remove it and re-create.
		unwireValidation();
		wireValidation();

		_value.observe();
	}

	private void showValue(Object value) {
		if (_model != null) {
			_model.takeComputedValue(value);
		}
	}

	/**
	 * Whether the user may still see the value of the displayed object after a commit, which may have
	 * changed the rights on that object. If not, the field is hidden.
	 */
	private boolean checkDisplayable() {
		if (_disposed || _model == null) {
			return false;
		}
		TLObject object = _model.getObject();
		if (!object.tValid()) {
			// The form stops displaying a deleted object.
			return false;
		}
		if (_modeTracker.checkDisplayable(object, _model.getPart())) {
			return true;
		}
		hideField();
		return false;
	}

	/**
	 * Puts the CSS class the model annotates to the displayed attribute ({@link TLCssClass}) on the
	 * {@link #getChromeControl() chrome}, computed for the displayed object and the value the
	 * attribute has on it - the edited one while the object is edited. A field displaying no value
	 * has no such class.
	 *
	 * <p>
	 * The class is computed again whenever the value of the attribute changes, the form displays
	 * another object or the displayed object is changed, and whenever another attribute is changed
	 * in the form: the class may be computed from any value of the object. A commit changing a value
	 * the class was computed from, of whatever object, makes it computed again as well.
	 * </p>
	 *
	 * <p>
	 * The class stands beside the one the view configures for the field and the one marking the
	 * state of the value, see {@link ReactFormFieldChromeControl#setAttributeCssClass(String)}.
	 * </p>
	 */
	private void applyCssClass() {
		if (_chrome == null) {
			return;
		}
		if (_model != null) {
			TLStructuredTypePart part = _model.getPart();
			if (part != _cssClassPart) {
				_cssClassPart = part;
				_cssClass = AnnotationCssClassProvider.forAttribute(part);
			}
			observeCssClassDependencies(_cssClass != null);
		}
		_attributeCssClass.update();
	}

	private String annotatedCssClass() {
		if (_model == null || _cssClass == null) {
			return null;
		}
		TLObject object = _model.getObject();
		if (object == null || !object.tValid()) {
			return null;
		}
		return _cssClass.apply(object, object.tValue(_model.getPart()));
	}

	/**
	 * Starts or stops following the changes of the other attributes in the form with the CSS class
	 * of the displayed attribute.
	 */
	private void observeCssClassDependencies(boolean observe) {
		if (observe == _cssClassListenerRegistered) {
			return;
		}
		if (observe) {
			_formControl.addFieldChangeListener(_cssClassListener);
		} else {
			_formControl.removeFieldChangeListener(_cssClassListener);
		}
		_cssClassListenerRegistered = observe;
	}

	/**
	 * Computes the CSS class again when another attribute has changed in the form. A change of the
	 * displayed attribute itself is followed by the listener of its model.
	 */
	private void onCssClassDependencyChanged(TLObject changedObject, TLStructuredTypePart changedPart) {
		if (_disposed || _model == null) {
			return;
		}
		if (!isOwnChange(changedObject, changedPart)) {
			applyCssClass();
		}
	}

	/** Whether the given change is the one of the displayed attribute of the displayed object. */
	private boolean isOwnChange(TLObject changedObject, TLStructuredTypePart changedPart) {
		return ReadValues.sameValue(changedObject, changedPart, _model.getObject(), _model.getPart());
	}

	/**
	 * Hides the field and drops what it displayed.
	 *
	 * <p>
	 * A hidden chrome still sends the state of its input to the client. The input displaying the
	 * value of the last object is therefore replaced with an empty placeholder, so that no value
	 * reaches the client that the user may not read. An object displayed later on installs an
	 * input of its own.
	 * </p>
	 */
	private void hideField() {
		_chrome.setVisible(false);
		boolean hadModel = _model != null;
		clearModel();
		applyCssClass();
		if (hadModel) {
			_innerControl = newPlaceholder();
			_chrome.setFieldModel(null);
			_chrome.setField(_innerControl);
			_chrome.setDirty(false);
		}
	}

	/**
	 * An empty input standing in for the field while no value is displayed.
	 */
	private ReactControl newPlaceholder() {
		return new ReactTextInputControl(_context, new AbstractFieldModel(null) {
			// Placeholder model with default state.
		});
	}

	/**
	 * The resolved model attribute part, or {@code null} if not yet resolved.
	 */
	public TLStructuredTypePart getResolvedPart() {
		return _model != null ? _model.getPart() : null;
	}

	/**
	 * The chrome control wrapping the inner input.
	 */
	public ReactFormFieldChromeControl getChromeControl() {
		return _chrome;
	}

	/**
	 * The inner input control.
	 */
	public ReactControl getInnerControl() {
		return _innerControl;
	}

	@Override
	public boolean validate() {
		return _model == null || !_model.hasError();
	}

	/**
	 * The error the field shows, named by the field's label.
	 */
	@Override
	public List<ResKey> visibleErrors() {
		ResKey error = _model == null ? null : _model.getError();
		if (error == null) {
			return List.of();
		}
		Object label = _labelOverride != null ? _labelOverride : MetaLabelProvider.INSTANCE.getLabel(_model.getPart());
		return List.of(com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_FIELD__LABEL_MESSAGE.fill(label, error));
	}

	/**
	 * Lets the input control commit what it holds that is not yet part of the field's value, if it
	 * is a {@link PendingInput}.
	 */
	@Override
	public void commitPendingInput() {
		if (_model != null && _innerControl instanceof PendingInput input) {
			input.commitPendingInput();
		}
	}

	@Override
	public void persist(Transaction tx) {
		// No-op: the main overlay handles primitive attribute changes.
	}

	@Override
	public void onObjectChanged() {
		if (checkDisplayable()) {
			_model.followObject();
			applyObjectState();
			_fallback.update();
			applyCssClass();
		}
	}

	@Override
	public void cancel() {
		// No-op: FormControl discards the overlay, model rebinds on form state change.
	}

	@Override
	public void revealAll() {
		if (_model != null) {
			_model.setRevealed(true);
		}
	}

	/**
	 * Input for an object that was deleted cannot be saved: it is no unsaved change, see
	 * {@link #holdsInput()}.
	 */
	@Override
	public boolean isDirty() {
		return _model != null && _model.isDirty() && _model.getObject().tValid();
	}

	@Override
	public boolean holdsInput() {
		return _model != null && (_model.isDirty() || _model.isEditDropped());
	}

	@Override
	public boolean displays(TLObject object, TLStructuredTypePart part) {
		return _model != null && _model.getObject() == object
			&& _model.getPart().getDefinition() == part.getDefinition();
	}

	@Override
	public Display display(TLObject object, TLStructuredTypePart part) {
		if (!displays(object, part)) {
			return Display.NONE;
		}
		return _model.isEditable() ? Display.EDITABLE : Display.READ_ONLY;
	}

	private void clearModel() {
		_value.stop();
		_unit.stop();
		unwireValidation();
		_modeTracker.detach();
		if (_fallback != null) {
			_fallback.dispose();
			_fallback = null;
		}
		if (_unitListenerRegistered) {
			_formControl.removeFieldChangeListener(_unitListener);
			_unitListenerRegistered = false;
		}
		observeCssClassDependencies(false);
		_unitDependencies = new ReadAttributes();
		if (_model != null) {
			if (_modelListener != null) {
				_model.removeListener(_modelListener);
				_modelListener = null;
			}
			TLObject object = _model.getObject();
			TLStructuredTypePart part = _model.getPart();
			_model.dispose();
			_formControl.unregisterParticipant(this);
			_model = null;
			_formControl.inputsChanged(object, part);
		}
	}

	/**
	 * Creates the {@link AttributeFieldModel} for the given attribute (an
	 * {@link AttributeSelectFieldModel} for option-based attributes), following the control this
	 * field names.
	 */
	private AttributeFieldModel createModel(TLObject object, TLStructuredTypePart part) {
		AttributeFieldModel model =
			FieldControlService.getInstance().createModel(object, part, _formControl, _inputControl);
		model.setRecomputation(() -> _value.update());
		return model;
	}

	/**
	 * Starts tracking the (dynamic) display mode of the attribute, see {@link AttributeModeTracker}.
	 */
	private void setupMode(TLStructuredTypePart part) {
		_modeTracker.attach(part);
	}

	/**
	 * Computes and applies the effective visibility, editability and mandatory state of the field,
	 * see {@link AttributeModeTracker#computeMode(TLObject, boolean, boolean)}.
	 *
	 * <p>
	 * The mode {@link FormVisibility#DISABLED} makes the field non-editable and, while the form is
	 * edited, {@link AttributeFieldModel#isDisabled() disabled}, so that it is presented as an
	 * inactive input.
	 * </p>
	 */
	private void applyMode(boolean editMode) {
		if (_model == null || _chrome == null) {
			return;
		}
		TLStructuredTypePart part = _model.getPart();
		// A part of the form that is not edited with it accepts no input.
		boolean readOnly = _forceReadonly || (!editMode && _formControl.isEditMode());
		AttributeMode mode = _modeTracker.computeMode(_formModel.getCurrentObject(), editMode, readOnly);
		_chrome.setVisible(mode.visible());
		_chrome.setRequired(mode.mandatory());
		_chrome.setLabelPosition(
			wirePosition(legacyLabelPosition(part), mode.editable() || mode.disabled()));
		mode.applyTo(_model);
		_formControl.inputsChanged(_model.getObject(), part);
	}

	/**
	 * The effective model-level {@link LabelPosition}: the view configuration wins, then an
	 * explicit {@link LabelPositionAnnotation} on the attribute. {@code null} means "not
	 * specified" and lets the field inherit the responsive default of the enclosing form layout.
	 */
	private LabelPosition legacyLabelPosition(TLStructuredTypePart part) {
		if (_labelPositionOverride != null) {
			return _labelPositionOverride;
		}
		LabelPositionAnnotation annotation = part.getAnnotation(LabelPositionAnnotation.class);
		if (annotation != null) {
			return annotation.getValue();
		}
		return null;
	}

	/**
	 * Maps a model-level {@link LabelPosition} to the wire-level position understood by the field
	 * chrome, resolving the edit-mode-dependent {@link LabelPosition#ABOVE_INPUT} against the
	 * field's current editability.
	 *
	 * <p>
	 * The chrome hides the label of a {@link LabelPosition#PLACEHOLDER} field, as of a
	 * {@link LabelPosition#HIDE_LABEL} one; the input shows it as its placeholder, see
	 * {@link #labelPlaceholder(LabelPosition, String)}.
	 * </p>
	 */
	public static com.top_logic.layout.react.control.layout.LabelPosition wirePosition(
			LabelPosition position, boolean editable) {
		if (position == null) {
			return null;
		}
		switch (position) {
			case ABOVE:
				return com.top_logic.layout.react.control.layout.LabelPosition.TOP;
			case ABOVE_INPUT:
				return editable ? com.top_logic.layout.react.control.layout.LabelPosition.TOP : null;
			case INLINE:
				return com.top_logic.layout.react.control.layout.LabelPosition.SIDE;
			case AFTER_VALUE:
				return com.top_logic.layout.react.control.layout.LabelPosition.AFTER;
			case HIDE_LABEL:
			case PLACEHOLDER:
				return com.top_logic.layout.react.control.layout.LabelPosition.HIDDEN;
			case DEFAULT:
			default:
				return null;
		}
	}

	/**
	 * The placeholder an input shows for its label at the given position.
	 *
	 * @param position
	 *        The model-level {@link LabelPosition} of the field, {@code null} if not specified.
	 * @param label
	 *        The label of the field.
	 * @return The label for {@link LabelPosition#PLACEHOLDER}, {@code null} for every other
	 *         position.
	 */
	public static String labelPlaceholder(LabelPosition position, String label) {
		return position == LabelPosition.PLACEHOLDER ? label : null;
	}

	/**
	 * Creates the input control of the field, showing its label as placeholder where the
	 * {@link #legacyLabelPosition(TLStructuredTypePart) label position} asks for it.
	 */
	private ReactControl createInnerControl(TLStructuredTypePart part) {
		return FieldControlService.getInstance().createFieldControl(_context, part, _model, _inputControl,
			labelPlaceholder(legacyLabelPosition(part), resolveLabel()), _debounce);
	}

	/**
	 * Follows a change of the mode of the attribute or of the rights of the user on it.
	 */
	private void onModeDependencyChanged() {
		if (_model == null) {
			// The field is hidden, the user may have got the right to read the value.
			onFormStateChanged(_formModel);
			return;
		}
		if (checkDisplayable()) {
			if (_formModel.isEditMode() && !AttributeModeTracker.isWritable(_model.getObject(), _model.getPart())) {
				// Like a value entered, which the tracker drops.
				if (_model.getInputError() != null) {
					_formControl.rights().dropped().addValue(_model.getObject(), _model.getPart());
				}
				_model.discardInput();
			}
			applyMode(_formModel.isEditMode());
			_value.observe();
		}
	}

	/**
	 * Tells the input control what it displays for the object the field is bound to beside the
	 * value: the {@link TLUnit unit} of the value, and the object itself for a display depending on
	 * it, see {@link OwnerDependentDisplay}.
	 *
	 * <p>
	 * Called after the field was bound to another object, or to the same object again after it
	 * changed, and after a change stored to the object while it is edited: what is displayed for
	 * the object may have changed without the value changing. Neither reveals nor changes the
	 * validation state of the field.
	 * </p>
	 */
	private void applyObjectState() {
		applyUnit();
		OwnerDependentDisplay.notifyOwner(_innerControl, _model.getObject());
	}

	/**
	 * Computes the {@link TLUnit unit} of the field for the displayed object and tells the input
	 * control, if it is a {@link FieldUnitDisplay}.
	 *
	 * <p>
	 * While the form is edited, the unit is computed over the values entered in the form, recording
	 * the attributes it reads; a change of one of them computes it again, so the unit follows the
	 * entries before they are stored. It also follows the commits changing a value it was computed
	 * from.
	 * </p>
	 */
	private void applyUnit() {
		_unit.update();
	}

	private String computeUnit() {
		if (_model == null || !(_innerControl instanceof FieldUnitDisplay)) {
			return null;
		}
		TLObject object = _formModel.getCurrentObject();
		if (object != null && !object.tValid()) {
			return null;
		}
		ReadAttributes dependencies = new ReadAttributes();
		OverlayLookup overlays = _formControl.overlays();
		String unit = FieldControlService.traceUnit(_model.getPart(), object,
			ObservedComputation.recordAttributes(dependencies),
			overlays != null ? overlays : AttributeOptions.NO_OVERLAYS);
		_unitDependencies = dependencies;
		if (!dependencies.isEmpty() && !_unitListenerRegistered) {
			_formControl.addFieldChangeListener(_unitListener);
			_unitListenerRegistered = true;
		}
		return unit;
	}

	private void showUnit(String unit) {
		if (_model != null && _innerControl instanceof FieldUnitDisplay display) {
			display.setFieldUnit(unit);
		}
	}

	/**
	 * Computes the unit again when an attribute its last computation read has changed in the form.
	 */
	private void onUnitDependencyChanged(TLObject changedObject, TLStructuredTypePart changedPart) {
		if (_disposed || _model == null) {
			return;
		}
		if (!isOwnChange(changedObject, changedPart) && _unitDependencies.contains(changedPart)) {
			applyUnit();
		}
	}

	/**
	 * Removes the validation listener from the FormValidationModel.
	 */
	private void unwireValidation() {
		if (_validationListener != null) {
			FormValidationModel validationModel = _formControl.getValidationModel();
			if (validationModel != null) {
				validationModel.removeConstraintValidationListener(_validationListener);
			}
			_validationListener = null;
		}
	}

	private void addModelListener() {
		if (_modelListener != null) {
			_model.removeListener(_modelListener);
		}
		_modelListener = new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				AttributeFieldModel model = _model;
				if (model == null) {
					return;
				}
				TLObject object = model.getObject();
				TLStructuredTypePart part = model.getPart();
				if (_chrome != null) {
					_chrome.setDirty(model.isDirty());
				}
				applyCssClass();

				// Reveal validation errors after user interaction.
				model.revealUnlessStoredValue();

				// Trigger constraint validation.
				FormValidationModel validationModel = _formControl.getValidationModel();
				// The overlay the field edits: the form's own, or that of an object nested into it.
				TLObject current = _formModel.getCurrentObject();
				if (validationModel != null && current instanceof TLObjectOverlay overlay) {
					validationModel.onValueChanged(overlay, part);
				}

				// Let option-based fields recompute options that depend on this field. The same values
				// in another order are no change of an unordered attribute.
				if (TLObjectOverlay.isChange(part, newValue, oldValue)) {
					_formControl.notifyFieldChanged(object, part);
				}

				// At last: the change may let the form model turn to another object.
				_formControl.updateDirtyState();
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Handled by the ReactFormFieldControl via its own FieldModel listener.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				if (_chrome == null) {
					return;
				}
				// The error and the warnings are drawn by the chrome itself, which follows its own
				// field - see ReactFormFieldChromeControl#followField(). The required marker is the
				// one applyMode() computed from the mode of the field, which a validation change
				// does not touch. What the user sees changed, so commands gated on visible errors
				// must re-evaluate. An input that was rejected is an unsaved change.
				_chrome.setDirty(_model.isDirty());
				_formControl.fireValidityChanged();
			}
		};
		_model.addListener(_modelListener);

		wireValidation();
	}

	/**
	 * Registers the validation listener on the {@link FormValidationModel} if available and not
	 * yet registered. Reads initial validation state.
	 */
	private void wireValidation() {
		if (_validationListener != null || _model == null) {
			return; // Already wired or no model.
		}
		FormValidationModel validationModel = _formControl.getValidationModel();
		if (validationModel == null) {
			return; // Not in edit mode yet.
		}

		TLStructuredTypePart part = _model.getPart();
		TLObject overlay = _formModel.getCurrentObject();

		// Read initial validation state.
		_model.applyValidationResult(validationModel.getValidation(overlay, part));

		// Listen for future changes.
		_validationListener = (changedOverlay, attr, result) -> {
			if (changedOverlay == overlay && attr.equals(part)) {
				_model.applyValidationResult(result);
			}
		};
		validationModel.addConstraintValidationListener(_validationListener);
	}

	private TLStructuredTypePart resolvePart(TLObject obj) {
		TLStructuredType type = obj.tType();
		return type.getPart(_attributeName);
	}

	private String resolveLabel() {
		if (_labelOverride != null) {
			return Resources.getInstance().getString(_labelOverride);
		}
		if (_model != null) {
			return MetaLabelProvider.INSTANCE.getLabel(_model.getPart());
		}
		return _attributeName;
	}

	/**
	 * The {@link LabelDescription description} of the attribute's label, {@code null} when the
	 * label has none.
	 *
	 * <p>
	 * The description is offered twice: as the tooltip of the field label, where the reader looks
	 * for it, and as the text the help icon unfolds.
	 * </p>
	 */
	private static String resolveDescription(TLStructuredTypePart part) {
		return LabelDescription.description(TLModelI18N.getI18NKey(part));
	}

	/**
	 * Whether the field takes a whole row: as the view says, else as the attribute says, else as
	 * its {@link ReactFormFieldControl#prefersWholeLine() control prefers}.
	 */
	private boolean resolveFullLine(TLStructuredTypePart part) {
		if (_fullLineOverride != null) {
			return _fullLineOverride.booleanValue();
		}
		EditContext editContext = SimpleEditContext.createContext(part);
		RenderWholeLineAnnotation annotation = editContext.getAnnotation(RenderWholeLineAnnotation.class);
		if (annotation != null) {
			return annotation.getValue();
		}
		return AttributeOperations.renderWholeLine(part, editContext)
			|| (_innerControl instanceof ReactFormFieldControl field && field.prefersWholeLine());
	}
}
