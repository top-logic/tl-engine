/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.Objects;

import com.top_logic.base.security.util.Secret;
import com.top_logic.basic.col.Sink;
import com.top_logic.layout.form.model.AbstractFieldModel;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.model.ReadValues;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.TLType;
import com.top_logic.model.annotate.DisplayAnnotations;
import com.top_logic.model.annotate.DynamicVisibility;
import com.top_logic.model.annotate.ModeSelector;
import com.top_logic.model.fallback.StorageWithFallback;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.TracingScope;
import com.top_logic.model.form.definition.FormVisibility;
import com.top_logic.model.util.Pointer;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;

/**
 * Display mode of a model attribute of an edited object, for any display of the attribute: a field
 * of a {@link FormControl}, the cell of a row edited in a table.
 *
 * <p>
 * The mode of the attribute is decided by
 * </p>
 * <ul>
 * <li>a dynamic {@link ModeSelector} of the attribute (see {@link DynamicVisibility}), which takes
 * precedence over the static annotations,</li>
 * <li>otherwise its static visibility: the create visibility
 * ({@link DisplayAnnotations#getCreateVisibility(com.top_logic.model.TLModelPart)}) on a
 * {@link #isNewObject(TLObject) new object}, its visibility on any other,</li>
 * <li>the access rights of the current user (see
 * {@link ModelAccessPolicy#onAttribute(BoundCommandGroup, TLObject, TLStructuredTypePart)}): a value
 * the user may not read is not {@link #isDisplayable(TLObject, TLStructuredTypePart) displayable},
 * a value the user may not write is read-only while the object is edited.</li>
 * </ul>
 *
 * <p>
 * Between {@link #attach(TLStructuredTypePart)} and {@link #detach()}, the tracker observes the
 * {@link AttributeChanges changes} of the edited object - the fields of a form, the cells of a row
 * - and calls back its owner when an attribute changes that the last {@link #computeMode(TLObject,
 * boolean, boolean) computed} dynamic mode depends on, so that the owner recomputes and applies the
 * mode. A change of the attribute itself calls back no one, neither does a change of the
 * {@link StorageWithFallback#getStorageAttr() storage attribute} holding its explicit value: the own
 * input does not change the mode of its field.
 * </p>
 *
 * <p>
 * A tracker that {@link #followCommits(ReactControl, FormControl) follows the commits} also calls
 * back its owner when a stored change of any object the dynamic mode was computed from changes the
 * mode, and when a commit gives or takes a right the display depends on: the right to read the value
 * the owner asked for last (see {@link #checkDisplayable(TLObject, TLStructuredTypePart)}), and the
 * right to write it, once it has limited or allowed an edit of the displayed object. An input in the
 * edited object that the user may not write any longer is dropped then: the user could neither save
 * nor take back an input of a value displayed read-only or not at all. The user is told what was
 * dropped, see {@link RightsRecheck}.
 * An input the user may still write stays and is saved, also while its value is not displayed.
 * </p>
 */
public class AttributeModeTracker {

	/**
	 * The effective display mode of an attribute.
	 *
	 * @param visible
	 *        Whether the attribute is shown.
	 * @param editable
	 *        Whether the value can be edited right now: never outside editing.
	 * @param mandatory
	 *        Whether a value is required.
	 * @param disabled
	 *        Whether the value is presented as an inactive input: only while editing, for the mode
	 *        {@link FormVisibility#DISABLED}.
	 */
	public record AttributeMode(boolean visible, boolean editable, boolean mandatory, boolean disabled) {

		/**
		 * Applies the editability of this mode to the given field model - editable, or presented as
		 * an inactive input, or neither - and whether a value is required, which the input of the
		 * field shows (e.g. by offering no button that empties it).
		 */
		public void applyTo(AbstractFieldModel model) {
			model.setDisabled(disabled());
			model.setEditable(editable());
			model.setMandatory(mandatory());
		}
	}

	private final AttributeChanges _changes;

	private final Runnable _onModeDependencyChanged;

	private final FormControl.FieldChangeListener _fieldListener = this::onFieldChanged;

	/** Removes {@link #_fieldListener}, {@code null} while it is not registered. */
	private Runnable _unobserve;

	private TLStructuredTypePart _part;

	private ModeSelector _modeSelector;

	private ReadAttributes _dependencies = new ReadAttributes();

	/** Keeps the {@link #_dynamicMode} up to date with commits, {@code null} if not requested. */
	private ObservedComputation<FormVisibility> _observation;

	/** The object the {@link #_dynamicMode} was last requested for. */
	private TLObject _object;

	/** Whether the {@link #_object} was edited when the {@link #_dynamicMode} was last requested. */
	private boolean _editMode;

	/** The dynamic mode the owner was last told. */
	private FormVisibility _dynamicMode = FormVisibility.DEFAULT;

	/** Whether the owner is requesting the {@link #_dynamicMode} right now. */
	private boolean _computing;

	/**
	 * The object the rights of the user were last asked for, {@code null} for none.
	 */
	private TLObject _rightsObject;

	/** The attribute of {@link #_rightsObject} the rights of the user were last asked for. */
	private TLStructuredTypePart _rightsPart;

	/**
	 * Whether the user may read the {@link #_rightsPart}, {@code null} if it is not displayed
	 * whatever the user may read.
	 */
	private Boolean _readable;

	/**
	 * Whether the user may write the {@link #_rightsPart}, {@code null} while nothing depends on
	 * it.
	 */
	private Boolean _writable;

	/** Receives the input dropped by {@link #recheckRights()}, {@code null} if it is not called. */
	private DroppedInputs _dropped;

	/**
	 * Creates an {@link AttributeModeTracker} for an attribute of the object of a form.
	 *
	 * @param formControl
	 *        The form whose fields the mode may depend on.
	 * @param onModeDependencyChanged
	 *        Called when a field changes that the dynamic mode of the attribute depends on.
	 */
	public AttributeModeTracker(FormControl formControl, Runnable onModeDependencyChanged) {
		this(AttributeChanges.of(formControl), onModeDependencyChanged);
	}

	/**
	 * Creates an {@link AttributeModeTracker}.
	 *
	 * @param changes
	 *        The edit of the object whose attributes the mode may depend on.
	 * @param onModeDependencyChanged
	 *        Called when an attribute changes that the dynamic mode of the attribute depends on.
	 */
	public AttributeModeTracker(AttributeChanges changes, Runnable onModeDependencyChanged) {
		_changes = changes;
		_onModeDependencyChanged = onModeDependencyChanged;
	}

	/**
	 * Makes this tracker call back its owner also when a commit changes the dynamic mode of the
	 * attribute or the rights of the user its display depends on.
	 *
	 * <p>
	 * The objects the {@link ModeSelector} reads are observed while the given control is displayed.
	 * An attribute without a {@link ModeSelector} causes no such observation. The rights are checked
	 * by the single observation the form has for all its attributes, see
	 * {@link FormControl#rights()}.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the attribute. This tracker must not outlive it.
	 * @param form
	 *        The form displaying the attribute, whose {@link FormControl#getModelScope() model scope}
	 *        reports the stored changes.
	 */
	public void followCommits(ReactControl control, FormControl form) {
		_observation =
			new ObservedComputation<>(control, form::getModelScope, () -> _modeSelector != null && _object != null,
				this::selectMode, () -> true, this::onDynamicMode);
		_dropped = form.rights().dropped();
		control.addCleanupAction(form.rights().follow(this::recheckRights));
	}

	/**
	 * Whether the given attribute {@link #isDisplayable(TLObject, TLStructuredTypePart) can be
	 * displayed} on the given object. A tracker that {@link #followCommits(ReactControl,
	 * FormControl) follows the commits} calls back its owner when a commit changes the answer, also
	 * while it is {@link #detach() detached}: an owner displaying nothing waits for the right to
	 * display the value.
	 */
	public boolean checkDisplayable(TLObject object, TLStructuredTypePart part) {
		if (object != _rightsObject || part != _rightsPart) {
			_rightsObject = object;
			_rightsPart = part;
			_writable = null;
		}
		_readable = isStaticallyHidden(object, part) ? null : Boolean.valueOf(isReadable(object, part));
		return Boolean.TRUE.equals(_readable);
	}

	/**
	 * Forgets the object the rights of the user were last asked for, as its owner displays none.
	 */
	public void forgetRights() {
		_rightsObject = null;
		_rightsPart = null;
		_readable = null;
		_writable = null;
	}

	/**
	 * Compares the rights of the user with those the display was decided by, after a commit that may
	 * have changed them. If they differ, the owner is called back and an input the user may not write
	 * any longer is dropped.
	 *
	 * @return Whether the rights changed.
	 */
	boolean recheckRights() {
		TLObject object = _rightsObject;
		TLStructuredTypePart part = _rightsPart;
		if (object == null || !object.tValid()) {
			return false;
		}
		Boolean readable = _readable == null ? null : Boolean.valueOf(isReadable(object, part));
		Boolean writable = _writable == null ? null : Boolean.valueOf(isWritable(object, part));
		if (Objects.equals(readable, _readable) && Objects.equals(writable, _writable)) {
			return false;
		}
		_readable = readable;
		_writable = writable;
		TLObjectOverlay forbidden =
			Boolean.FALSE.equals(writable) && object instanceof TLObjectOverlay overlay ? overlay : null;
		boolean displayed = Boolean.TRUE.equals(readable);
		if (forbidden != null && displayed) {
			// The owner displays the stored value.
			dropInput(forbidden, part, part, _dropped);
		}
		_onModeDependencyChanged.run();
		if (forbidden != null && !displayed) {
			// Only now that the owner displays no value any longer, the stored value may take the place
			// of the input.
			dropInput(forbidden, part, part, _dropped);
		}
		return true;
	}

	/**
	 * Drops the input the given overlay holds for the given attribute, as the user may not write it.
	 *
	 * @param enteredPart
	 *        The attribute the user knows the input by, the given one or the attribute with fallback
	 *        whose explicit value it holds.
	 * @param dropped
	 *        Receives the input, if its value is not the stored one.
	 */
	static void dropInput(TLObjectOverlay overlay, TLStructuredTypePart part, TLStructuredTypePart enteredPart,
			DroppedInputs dropped) {
		if (holdsInput(overlay, part)) {
			if (overlay.isModified(part)) {
				dropped.addValue(overlay, part, enteredPart);
			}
			overlay.revert(part);
		}
	}

	/**
	 * Whether the given overlay holds an input for the given attribute.
	 */
	static boolean holdsInput(TLObjectOverlay overlay, TLStructuredTypePart part) {
		// The buffers of rows edited in a table stand in for the referenced objects without being an
		// input.
		return part instanceof TLReference ? overlay.isModified(part) : overlay.isChanged(part);
	}

	/**
	 * Starts tracking the mode of the given attribute.
	 *
	 * <p>
	 * May be called again to switch to another attribute (e.g. the same-named attribute of another
	 * object's type) without a {@link #detach()} in between.
	 * </p>
	 */
	public void attach(TLStructuredTypePart part) {
		_part = part;
		_modeSelector = DynamicVisibility.modeSelector(part);
		if (_modeSelector != null && _unobserve == null) {
			_unobserve = _changes.observe(_fieldListener);
		}
	}

	/**
	 * Stops tracking and releases the listener on the {@link AttributeChanges changes} of the
	 * object.
	 *
	 * <p>
	 * The changes are announced to a snapshot of the listeners, so a detached tracker may still be
	 * notified by a change in progress; it ignores such a notification.
	 * </p>
	 */
	public void detach() {
		if (_unobserve != null) {
			_unobserve.run();
			_unobserve = null;
		}
		_part = null;
		_modeSelector = null;
		_dependencies = new ReadAttributes();
		_object = null;
		_dynamicMode = FormVisibility.DEFAULT;
		if (_observation != null) {
			_observation.stop();
		}
	}

	/**
	 * The attribute tracked, {@code null} while detached.
	 */
	public TLStructuredTypePart getPart() {
		return _part;
	}

	/**
	 * Computes the effective mode of the {@link #attach(TLStructuredTypePart) attached} attribute on
	 * the given object and records the dependencies of a dynamic {@link ModeSelector}.
	 *
	 * <p>
	 * While the attribute is edited, the right to write it caps the mode: a refused write makes an
	 * editable attribute read-only, whether the refusal depends on the object or not. A mode that
	 * does not let the attribute be edited anyway stays as it is.
	 * </p>
	 *
	 * <p>
	 * An attribute holding a {@link Secret} is never edited, see
	 * {@link #isNeverEditable(TLStructuredTypePart)}.
	 * </p>
	 *
	 * <p>
	 * A value is required only where the user can enter one, by the rule the {@link FormControl form}
	 * demands values with, see {@link #isInputPermitted(TLObject, TLStructuredTypePart)}.
	 * </p>
	 *
	 * @param object
	 *        The displayed object: the object of the form, the row of the table.
	 * @param editMode
	 *        Whether the object is edited.
	 * @param readOnly
	 *        Whether the caller presents the attribute read-only even while the object is edited.
	 * @return The effective mode.
	 */
	public AttributeMode computeMode(TLObject object, boolean editMode, boolean readOnly) {
		TLStructuredTypePart part = _part;
		boolean visible;
		boolean editable;
		boolean mandatory;
		boolean disabled = false;
		FormVisibility mode = computeDynamicMode(object, editMode);
		switch (mode) {
			case HIDDEN:
			case READ_ONLY:
				editable = false;
				break;
			case DISABLED:
				editable = false;
				disabled = true;
				break;
			case EDITABLE:
			case MANDATORY:
				editable = true;
				break;
			case DEFAULT:
			default:
				editable = isStaticallyEditable(object, part);
				break;
		}
		visible = DynamicVisibility.isVisible(mode, object, part);
		mandatory = DynamicVisibility.isMandatory(mode, object, part);
		if (isNeverEditable(part)) {
			// Also against a dynamic mode.
			editable = false;
			mandatory = false;
		}
		if (readOnly) {
			// The user can enter no value here.
			mandatory = false;
		}
		boolean editing = editMode && !readOnly;
		if (editing && editable) {
			// The access rights cap the mode of the model: a value the user may not write on this
			// object is read-only.
			boolean writable = isWritable(object, part);
			if (object == _rightsObject && part == _rightsPart) {
				_writable = Boolean.valueOf(writable);
			}
			if (!writable) {
				editable = false;
				mandatory = false;
			}
		}
		// A disabled attribute is presented as an inactive input only while editing; otherwise it
		// shows its value like any other.
		return new AttributeMode(visible, editing && editable, mandatory, editing && disabled);
	}

	/**
	 * Computes the mode the dynamic {@link ModeSelector} of the {@link #attach(TLStructuredTypePart)
	 * attached} attribute selects on the given object and records its dependencies.
	 *
	 * @param object
	 *        The displayed object.
	 * @param editMode
	 *        Whether the object is edited.
	 * @return The selected mode, {@link FormVisibility#DEFAULT} for an attribute without a
	 *         {@link ModeSelector}: its static visibility applies.
	 */
	public FormVisibility computeDynamicMode(TLObject object, boolean editMode) {
		_object = object;
		_editMode = editMode;
		if (_observation == null) {
			_dynamicMode = selectMode();
		} else {
			_computing = true;
			try {
				_observation.update();
			} finally {
				_computing = false;
			}
		}
		return _dynamicMode;
	}

	/**
	 * The mode the {@link ModeSelector} computes from the values entered in the form, also those of
	 * other edited objects.
	 *
	 * <p>
	 * The mode depends on what the computation reads and on what the {@link ModeSelector} reports in
	 * addition. Both are reported to the scope of the {@link #_observation} as well.
	 * </p>
	 */
	private FormVisibility selectMode() {
		if (_modeSelector == null) {
			return FormVisibility.DEFAULT;
		}
		if (_object instanceof TLObject object && !object.tValid()) {
			// Nothing to decide for an object just deleted.
			return _dynamicMode;
		}
		ReadAttributes dependencies = new ReadAttributes();
		Sink<Pointer> trace = ObservedComputation.recordAttributes(dependencies);
		OverlayLookup formOverlays = _changes.overlays();
		OverlayLookup overlays = formOverlays != null ? formOverlays : AttributeOptions.NO_OVERLAYS;
		FormVisibility mode;
		try (TracingScope scope = TracingScope.open(trace, overlays)) {
			mode = _modeSelector.getMode(_object, _part, _editMode);
		}
		_modeSelector.traceDependencies(_object, _part, _editMode, trace, overlays);
		_dependencies = dependencies;
		return mode;
	}

	private void onDynamicMode(FormVisibility mode) {
		if (_computing) {
			_dynamicMode = mode;
		} else if (mode != _dynamicMode) {
			// The owner computes the mode again, which also decides the rights of the user.
			_onModeDependencyChanged.run();
		}
	}

	private void onFieldChanged(TLObject changedObject, TLStructuredTypePart changedPart) {
		if (_part == null || _modeSelector == null) {
			// Detached, notified from a snapshot of the listeners.
			return;
		}
		if (ReadValues.sameObject(changedObject, _object) && (ReadValues.sameAttribute(changedPart, _part)
			|| FallbackPlaceholder.isStorageAttribute(_object.tType(), changedPart, _part))) {
			// The own input does not change the mode of its field, which could lock it while typing.
			return;
		}
		if (_dependencies.contains(changedPart)) {
			_onModeDependencyChanged.run();
		}
	}

	/**
	 * Whether the given attribute can be displayed on the given object at all, before a dynamic
	 * mode is considered: it is not hidden by its static visibility (its create visibility on a
	 * {@link #isNewObject(TLObject) new object}), and the current user may read its value.
	 */
	public static boolean isDisplayable(TLObject object, TLStructuredTypePart part) {
		return !isStaticallyHidden(object, part) && isReadable(object, part);
	}

	/**
	 * Whether the attribute is hidden by its static visibility on the given object: its create
	 * visibility on a {@link #isNewObject(TLObject) new object}.
	 */
	public static boolean isStaticallyHidden(TLObject object, TLStructuredTypePart part) {
		return DynamicVisibility.isStaticallyHidden(object, part);
	}

	/**
	 * Whether the attribute can be edited by its static visibility on the given object: its create
	 * visibility on a {@link #isNewObject(TLObject) new object}. Without a visibility annotation, a
	 * derived attribute cannot. An attribute that is {@link #isNeverEditable(TLStructuredTypePart)
	 * never edited} cannot either.
	 */
	public static boolean isStaticallyEditable(TLObject object, TLStructuredTypePart part) {
		if (isNeverEditable(part)) {
			return false;
		}
		return isNewObject(object) ? DisplayAnnotations.isEditableInCreate(part) : DisplayAnnotations.isEditable(part);
	}

	/**
	 * Whether the given attribute is never edited, whatever its visibility says: an attribute
	 * holding a {@link Secret} (see {@link Secret#isSecretType(TLType)}). Nothing outside Java
	 * creates a secret, so an input could only produce a value the attribute rejects.
	 */
	public static boolean isNeverEditable(TLStructuredTypePart part) {
		return Secret.isSecretType(part.getType());
	}

	/**
	 * Whether the current user has the right to enter a value for the given attribute of the given
	 * object: a value the user may not read has no input either.
	 */
	public static boolean isInputPermitted(TLObject object, TLStructuredTypePart part) {
		return !isNeverEditable(part) && isReadable(object, part) && isWritable(object, part);
	}

	/**
	 * Whether the current user may see the value of the given attribute of the given object.
	 */
	public static boolean isReadable(TLObject object, TLStructuredTypePart part) {
		return ModelAccessPolicy.onAttribute(SimpleBoundCommandGroup.READ, object, part).isExecutable();
	}

	/**
	 * Whether the current user may change the value of the given attribute of the given object.
	 */
	public static boolean isWritable(TLObject object, TLStructuredTypePart part) {
		return ModelAccessPolicy.onAttribute(SimpleBoundCommandGroup.WRITE, object, part).isExecutable();
	}

	/**
	 * Whether the given object is a new object that is not stored yet: a transient object, or an
	 * overlay (of overlays) of one. An overlay of a stored object edits that object.
	 */
	public static boolean isNewObject(TLObject object) {
		return DynamicVisibility.isNewObject(object);
	}

}
