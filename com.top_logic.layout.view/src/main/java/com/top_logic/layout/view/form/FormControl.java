/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;

import com.top_logic.base.locking.handler.LockHandler;
import com.top_logic.basic.StringServices;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.listener.Registration;
import com.top_logic.basic.sql.CommitContext;
import com.top_logic.knowledge.service.AfterCommitAction;
import com.top_logic.knowledge.service.CommitHandler;
import com.top_logic.knowledge.service.Committable;
import com.top_logic.knowledge.service.CommittableAdapter;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.knowledge.service.UpdateEvent;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.CommandErrors;
import com.top_logic.layout.react.control.CorrectableInput;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactFormLayoutControl;
import com.top_logic.tool.boundsec.BoundCommandGroup;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.layout.react.control.overlay.DirtyConfirmDialogControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.channel.ChannelNotificationScope;
import com.top_logic.layout.view.channel.DirtyChannel;
import com.top_logic.layout.view.command.ViewExecutabilityRule;
import com.top_logic.tool.execution.ExecutableState;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.layout.view.channel.ViewChannel.VetoListener;
import com.top_logic.layout.view.model.AnyChangeObserver;
import com.top_logic.layout.view.model.RowSourceObserver;
import com.top_logic.element.meta.form.validation.AttributeInputs;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.model.TLFormObjectBase;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.annotate.AttributeValueListener;
import com.top_logic.model.annotate.TLValueListeners;
import com.top_logic.model.form.ConstraintValidationListener;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.SeenRevision;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.util.error.TopLogicException;
import com.top_logic.layout.view.ViewMessages;
import com.top_logic.layout.view.command.ViewCommitMessage;
import com.top_logic.util.Resources;

/**
 * Session-scoped form control managing the editing lifecycle (view/edit mode, locking, KB
 * transactions).
 *
 * <p>
 * Implements {@link FormModel} so that field controls can observe form state changes via
 * {@link FormModelListener}. Every state transition (enter/exit edit mode, apply, input change)
 * follows the same pattern: update internal state, then {@link #fireFormStateChanged()}. A transition
 * that changes the mode writes the {@link #setEditModeChannel(ViewChannel) edit-mode channel} last,
 * so that content built in reaction to the channel finds the form in its final state.
 * </p>
 *
 * <p>
 * The control provides four commands: edit, apply, save, and cancel. In view mode, the current
 * object is presented read-only. Entering edit mode creates a {@link TLObjectOverlay}, acquires a
 * lock on the object via the configured {@link LockHandler}, and fires a state change so that
 * listening field controls can switch to editable state.
 * </p>
 *
 * <p>
 * A value written to the overlay - by a field the user edits, or by code such as an
 * {@link AttributeValueListener} - is followed by the form: the field of the written attribute
 * shows the value (see {@link AttributeFieldModel}), and for an attribute without a field the form
 * itself announces the change (dirty state, constraint validation,
 * {@link #notifyFieldChanged(TLObject, TLStructuredTypePart)}).
 * </p>
 *
 * <p>
 * When the overlay - or the overlay of a row of a composition table in the form - receives a
 * changed value of an attribute, the form calls the {@link AttributeValueListener}s annotated to
 * it (see {@link TLValueListeners}) through its {@link #getValueListenerDispatch() dispatch}. The
 * listeners do not run when the edit session starts, when an attribute's change is discarded, or
 * while the form stores its changes.
 * </p>
 *
 * <p>
 * A form may edit on top of the {@link EditLevel} its object is edited in, see
 * {@link #setParentLevel(EditLevel)}: the form displaying the {@link TLAttributeView} of an attribute
 * of a table row in a dialog, whose object is the buffer of the row. Its edit session holds its
 * changes on a level of its own, and storing it confirms that level into the level of the row
 * instead of writing anything to the knowledge base.
 * </p>
 */
public class FormControl extends ReactFormLayoutControl implements FormModel, ModelListener, StateHandler, CorrectableInput {

	/** State key for the current edit mode. */
	private static final String EDIT_MODE = "editMode";

	/** State key for the dirty flag. */
	private static final String DIRTY = "dirty";

	/** State key for the overall form validity. */
	private static final String VALID = "valid";

	/** Command entering edit mode, see {@link #handleEdit()}. */
	public static final String CMD_EDIT = "formEdit";

	/** Command applying the changes of the edit session, see {@link #handleApply()}. */
	public static final String CMD_APPLY = "formApply";

	/** Command saving the changes and leaving edit mode, see {@link #handleSave()}. */
	public static final String CMD_SAVE = "formSave";

	/** Command discarding the changes and leaving edit mode, see {@link #handleCancel()}. */
	public static final String CMD_CANCEL = "formCancel";

	private TLObject _currentObject;

	private TLObjectOverlay _overlay;

	/** See {@link #setParentLevel(EditLevel)}. */
	private EditLevel _parentLevel;

	/** The level holding {@link #_overlay}, {@code null} for a form stored on its own. */
	private EditLevel _level;

	/** See {@link #rowLevel()}, {@code null} until asked for in the current edit session. */
	private EditLevel _rowLevel;

	/** Tells the editors in this form that the form edits, checks and stores its {@link #_overlay}. */
	private final EditLevel.Listener _overlayHolder = new EditLevel.Listener() {
		@Override
		public void onBufferChanged(TLObject buffer, Collection<TLStructuredTypePart> parts) {
			// The fields follow the values of the overlay.
		}

		@Override
		public boolean holds(TLObject buffer) {
			return buffer == _overlay;
		}
	};

	/** See {@link #setOuterEdit(OuterEdit)}. */
	private OuterEdit _outerEdit;

	/** The locks of a form that does not edit on top of its {@link #_outerEdit}. */
	private EditLocks _ownLocks;

	/** Tells the {@link #_outerEdit} that the edit on top of it is over, {@code null} for none. */
	private Runnable _onOuterEditLeft;

	/** Ends the edit session when the {@link #_outerEdit} it edits on top of ends. */
	private final EditLevel.Listener _outerEditListener = new EditLevel.Listener() {
		@Override
		public void onBufferChanged(TLObject buffer, Collection<TLStructuredTypePart> parts) {
			// Only the end of the edit matters.
		}

		@Override
		public void onEnded() {
			onOuterEditEnded();
		}
	};

	/** See {@link #addInputListener(Runnable)}. */
	private final List<Runnable> _inputListeners = new ArrayList<>();

	private boolean _editMode;

	private boolean _autoEditMode;

	/** The locks of the objects edited in the current edit session. */
	private EditLocks _locks;

	private ViewChannel _inputChannel;

	private ViewChannel _editModeChannel;

	private ViewChannel _dirtyChannel;

	private FormValidationModel _validationModel;

	private ConstraintValidationListener _validityListener;

	/** The overlay of a deleted object whose edit session is being ended, see {@link #endDeleted()}. */
	private TLObjectOverlay _ending;

	/** Whether {@link #inputLost()} only records the loss in {@link #_inputLost}. */
	private boolean _collectingLosses;

	private boolean _inputLost;

	private final List<FormModelListener> _formModelListeners = new ArrayList<>();

	private final List<FormParticipant> _participants = new ArrayList<>();

	private final List<FieldChangeListener> _fieldChangeListeners = new ArrayList<>();

	/** The actions waiting for the input to be correct, see {@link #whenCorrected(Runnable)}. */
	private final List<Runnable> _whenCorrected = new ArrayList<>();

	private final TLObjectOverlay.ValueChangeListener _overlayListener = this::onOverlayValueChanged;

	private final ValueListenerDispatch _valueListenerDispatch = new ValueListenerDispatch();

	/** The registration on the {@link #_inputChannel}, {@link Registration#NONE} without one. */
	private Registration _inputRegistration = Registration.NONE;

	/** The registration on the {@link #_editModeChannel}, {@link Registration#NONE} without one. */
	private Registration _editModeRegistration = Registration.NONE;

	private VetoListener _inputVeto;

	private DirtyChannel _scopeDirtyChannel;

	/** See {@link #setTitle(ResKey)}. */
	private ResKey _title;

	/**
	 * Guard flag to prevent re-entrant loops when publishing to and reacting from the edit mode
	 * channel.
	 */
	private boolean _updatingEditMode;

	private final String _noModelMessage;

	private ModelScope _modelScope;

	/**
	 * The registration of this control as {@link ModelListener} for its current object in
	 * {@link #_modelScope}, not {@link Registration#isActive() active} if not registered.
	 */
	private Registration _modelRegistration = Registration.NONE;

	/** See {@link #rights()}. */
	private final RightsRecheck _rights = new RightsRecheck(getReactContext());

	/** Calls {@link #recheckRights()} after each commit, while this form is displayed. */
	private final AnyChangeObserver _rightsObserver = new AnyChangeObserver(this::recheckRights);

	/**
	 * The {@link #editPermission() edit permission} announced last, {@code null} if it is unknown.
	 */
	private ExecutableState _announcedPermission;

	/** Whether this control was {@link #detach() detached} and has not been attached again. */
	private boolean _suspended;

	/** The state of the objects this control was built from. */
	private final SeenRevision _builtFrom = new SeenRevision();

	/**
	 * Whether this form enters edit mode by itself the next time it is displayed.
	 *
	 * @see #enterEditModeWhenDisplayed()
	 */
	private boolean _resumeEditMode;

	/** The {@link #editedBuffers()} while the changes are checked, {@code null} otherwise. */
	private BufferSave _checkedBuffers;

	/** The store in progress, {@code null} while the form stores nothing. */
	private Store _activeStore;

	/**
	 * The store of the input of the current edit session in a transaction whose commit is still
	 * ahead, {@code null} when there is none.
	 *
	 * <p>
	 * Within that transaction the base objects hold the stored values, so comparing the buffers
	 * with them does not tell that the input is unsaved. The form therefore reports
	 * {@link #isDirty() unsaved changes} by itself for as long as the transaction is open and the
	 * edit session goes on. The mark takes part in the transaction as {@link Committable}: it is
	 * dropped when the outermost transaction is committed, and when it is rolled back or its commit
	 * fails - which takes the values out of the base objects again, so that the buffers tell what
	 * is unsaved. Storing the edit session again within the transaction continues this store, which
	 * knows the objects created for the new objects of the session.
	 * </p>
	 */
	private Store _uncommittedStore;

	private ViewExecutabilityRule _editRule = ViewExecutabilityRule.ALWAYS_EXECUTABLE;

	private BoundCommandGroup _editOperation = SimpleBoundCommandGroup.WRITE;

	/**
	 * The only attribute this form edits, {@code null} for a form editing the object as a whole, see
	 * {@link #setEditedAttribute(TLStructuredTypePart)}.
	 */
	private TLStructuredTypePart _editedAttribute;

	/** See {@link #setCommitMessage(WithCommitMessage)}. */
	private WithCommitMessage _commitMessage;

	/**
	 * Creates a new {@link FormControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param initialObject
	 *        The initial object to display, may be {@code null}.
	 * @param noModelMessage
	 *        The message to display when no object is available.
	 * @param lockHandler
	 *        The {@link LockHandler} for acquiring/releasing locks during editing, owned by this
	 *        control alone. A handler that holds the lock it acquired serves a form that locks a
	 *        single object only.
	 *
	 * @see #FormControl(ReactContext, TLObject, String, Supplier)
	 */
	public FormControl(ReactContext context, TLObject initialObject, String noModelMessage, LockHandler lockHandler) {
		this(context, initialObject, noModelMessage, () -> lockHandler);
	}

	/**
	 * Creates a {@link FormControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param initialObject
	 *        The initial object to display, may be {@code null}.
	 * @param noModelMessage
	 *        The message to display when no object is available.
	 * @param lockHandlers
	 *        Creates the {@link LockHandler} of each lock acquired during editing: of the object of the
	 *        form, and of each further object edited in an {@link ObjectFieldsControl} that is not
	 *        protected by that lock.
	 */
	public FormControl(ReactContext context, TLObject initialObject, String noModelMessage,
			Supplier<? extends LockHandler> lockHandlers) {
		super(context, initialObject, List.of());
		_currentObject = initialObject;
		_noModelMessage = noModelMessage;
		_ownLocks = new EditLocks(lockHandlers);
		_locks = _ownLocks;
		_editMode = false;
		showEditMode(false);
		putState(DIRTY, Boolean.FALSE);
		updateNoModelMessage();
		FormLayoutEditModeBinding.bind(this, this);
	}

	/**
	 * Tells the client whether the form is being edited.
	 *
	 * <p>
	 * Outside edit mode the form's grid is {@link #setReadOnly(boolean) read-only}: its
	 * fields show their values only, without the required marker, help and messages that belong to
	 * editing.
	 * </p>
	 */
	private void showEditMode(boolean editMode) {
		putState(EDIT_MODE, Boolean.valueOf(editMode));
		setReadOnly(!editMode);
	}

	@Override
	public TLObject getCurrentObject() {
		if (_editMode && _overlay != null) {
			return _overlay;
		}
		return _currentObject;
	}

	/**
	 * The current overlay, or {@code null} if not in edit mode.
	 */
	public TLObjectOverlay getOverlay() {
		return _overlay;
	}

	/**
	 * Makes this form edit on top of the level its object is edited in.
	 *
	 * <p>
	 * The object of the form is then a buffer of the given level - the buffer of a row of a table,
	 * say. An edit session buffers the object on a {@link EditLevel#nested() nested} level, the
	 * {@link #editLevel()} of the form, which buffers the rows of the composition tables in the form
	 * as well (see {@link RowSetOwner#level()}). Storing the edit session - {@link #executeApply()},
	 * {@link #executeSave()}, {@link #executeStoreState()} - validates it and
	 * {@link EditLevel#commit(TLObjectOverlay, Collection) confirms} that level into the given one,
	 * with the {@link FormParticipant#levelBuffers() buffers its participants edit along}: nothing is
	 * written to the knowledge base, the object is not locked, and the write rights are checked when the
	 * root level is stored. Cancelling drops the level.
	 * </p>
	 *
	 * @param parentLevel
	 *        The level the object of the form is edited in, {@code null} for a form that stores its
	 *        object itself.
	 */
	public void setParentLevel(EditLevel parentLevel) {
		_parentLevel = parentLevel;
	}

	/**
	 * As {@link #setParentLevel(EditLevel)}, for an object that is a row of the given owner.
	 *
	 * <p>
	 * The further objects this form edits in an {@link ObjectFieldsControl} are locked with the edit
	 * of the row: from the start of the edit session until the edit of the owner ends, also if this
	 * form is cancelled. An object someone else has locked is displayed read-only, while the rest of
	 * the form is edited.
	 * </p>
	 *
	 * @param rowOwner
	 *        The owner of the row set the object of the form is a row of, {@code null} if there is none.
	 */
	public void setParentLevel(EditLevel parentLevel, RowSetOwner rowOwner) {
		setParentLevel(parentLevel);
		EditLocks outer = rowOwner == null ? null : rowOwner.locks();
		if (outer != null) {
			_locks = new EditLocks(outer);
		}
	}

	/**
	 * Lets this form edit on top of the edit it is displayed in a dialog of.
	 *
	 * <p>
	 * When the object of the form is a buffer of that edit as an edit session starts, the form edits
	 * on top of the {@link OuterEdit#level() level} of the buffer, see
	 * {@link #setParentLevel(EditLevel)}: its changes go to the buffer. The stored object is locked
	 * for the dialog, unless the outer edit has locked it: until the edit session ends without
	 * changes being stored, otherwise until the outer edit ends. When the outer edit ends before the
	 * session, the session ends as well, and the user is told if input is lost.
	 * </p>
	 *
	 * <p>
	 * Any other object is edited as without an outer edit.
	 * </p>
	 *
	 * @param outerEdit
	 *        The edit the dialog was opened from, {@code null} for none.
	 */
	public void setOuterEdit(OuterEdit outerEdit) {
		_outerEdit = outerEdit;
	}

	/**
	 * Decides whether the edit session about to start is one on top of the {@link #_outerEdit}.
	 *
	 * @throws TopLogicException
	 *         If the object is a buffer of an outer edit that has ended: nothing would store its changes.
	 */
	private void followOuterEdit() throws TopLogicException {
		if (_outerEdit == null) {
			return;
		}
		EditLevel level = _outerEdit.level();
		_parentLevel = level == null ? null : level.levelOf(_currentObject);
		EditLocks outerLocks = _parentLevel == null ? null : _outerEdit.locks();
		_locks = outerLocks == null ? _ownLocks : new EditLocks(outerLocks);
		if (_parentLevel == null && TLFormObjectBase.editedObject(_currentObject) != _currentObject) {
			throw new TopLogicException(com.top_logic.layout.view.I18NConstants.ERROR_OUTER_EDIT_ENDED);
		}
	}

	/**
	 * Locks the stored object of the buffer this form edits on top of the {@link #_outerEdit}, and
	 * observes that edit.
	 *
	 * @throws TopLogicException
	 *         If someone else has locked the object.
	 */
	private void enterOuterEdit() throws TopLogicException {
		EditLocks outerLocks = _outerEdit.locks();
		if (outerLocks != null) {
			TLObject stored = TLFormObjectBase.editedObject(_currentObject);
			if (!stored.tTransient()) {
				_locks.lockEdited(stored);
			}
			_onOuterEditLeft = outerLocks.openDialog();
		}
		_parentLevel.addListener(_outerEditListener);
	}

	private void leaveOuterEdit() {
		if (_parentLevel != null) {
			_parentLevel.removeListener(_outerEditListener);
		}
		if (_onOuterEditLeft != null) {
			_onOuterEditLeft.run();
			_onOuterEditLeft = null;
		}
	}

	private void onOuterEditEnded() {
		if (!_editMode) {
			return;
		}
		boolean inputLost = losesInput();
		// There is nothing left the form could go on editing on top of, so nobody can refuse this.
		discardEditSession();
		fireFormStateChanged();
		reportEditLost();
		if (inputLost) {
			ViewMessages.info(getReactContext(), com.top_logic.layout.view.I18NConstants.INPUT_LOST_EDIT_ENDED);
		}
	}

	/**
	 * The level holding the {@link #getOverlay() overlay} of an edit session of a form editing on
	 * top of the {@link #setParentLevel(EditLevel) level of its object}.
	 *
	 * @return {@code null} outside edit mode and for a form that stores its object itself.
	 */
	public EditLevel editLevel() {
		return _level;
	}

	/**
	 * The level the editors in this form buffer the objects they edit along with the object of the
	 * form: the rows of its tables, for instance.
	 *
	 * <p>
	 * All editors of the current edit session share it, so that they edit each object through one
	 * buffer: a table and the field of the same composition show the same rows, and a row added in
	 * one is a row of the other. For a form editing on top of the level of its object, this is the
	 * {@link #editLevel()}. For a form that stores its object itself, it is a root level created
	 * for the edit session when first asked for, whose buffers the participants store through the
	 * {@link #bufferSave() save of the form}; the next edit session gets a new one. Either way, the
	 * {@link #getOverlay() overlay} is the buffer of the object of the form.
	 * </p>
	 *
	 * @return {@code null} outside edit mode.
	 */
	public EditLevel rowLevel() {
		if (_level != null) {
			return _level;
		}
		if (_overlay == null) {
			return null;
		}
		if (_rowLevel == null) {
			_rowLevel = new EditLevel();
			_rowLevel.adopt(_overlay);
			connect(_rowLevel, _validationModel);
		}
		return _rowLevel;
	}

	/**
	 * Lets the checks of the form see what is edited on the given level, and the checks of a dialog
	 * on top of the level what is edited in the form.
	 */
	private void connect(EditLevel level, FormValidationModel validationModel) {
		level.addListener(_overlayHolder);
		level.setValidation(validationModel);
		validationModel.addEdits(level);
	}

	/**
	 * The buffers the values of the form are computed from: those of the form itself, and for a form
	 * editing on top of the {@link #setParentLevel(EditLevel) level of its object} those of the
	 * levels below as well.
	 *
	 * @return {@code null} outside edit mode.
	 */
	public OverlayLookup overlays() {
		return _level != null ? _level : _validationModel;
	}

	/**
	 * The current validation model, or {@code null} if not in edit mode.
	 */
	public FormValidationModel getValidationModel() {
		return _validationModel;
	}

	@Override
	public boolean isEditMode() {
		return _editMode;
	}

	/**
	 * Sets the rule deciding whether this form offers editing its object, evaluated against the
	 * displayed object.
	 *
	 * @param rule
	 *        The rule, {@link ViewExecutabilityRule#ALWAYS_EXECUTABLE} to offer editing to everyone
	 *        who sees the form.
	 *
	 * @see #editPermission()
	 */
	public void setEditRule(ViewExecutabilityRule rule) {
		_editRule = rule;
		fireFormStateChanged();
	}

	/**
	 * Sets the operation the current user needs on the displayed object to edit it.
	 *
	 * @param operation
	 *        The operation, {@link SimpleBoundCommandGroup#WRITE} by default; {@code null} for an
	 *        operation that is not registered, which refuses editing.
	 *
	 * @see #editPermission()
	 */
	public void setEditOperation(BoundCommandGroup operation) {
		_editOperation = operation;
		fireFormStateChanged();
	}

	/**
	 * Makes this form edit its object for the value of the given attribute only: the
	 * {@link #setEditOperation(BoundCommandGroup) edit operation} is then asked for on that
	 * attribute instead of on the object as a whole.
	 *
	 * <p>
	 * For a form opened from a place that edits a single attribute, e.g. the dialog of a table
	 * cell. Another attribute displayed in the form is an input only where the user may write it,
	 * as in any other form.
	 * </p>
	 *
	 * @param attribute
	 *        The attribute of the displayed object, {@code null} to ask for the right on the object.
	 *
	 * @see #editPermission()
	 */
	public void setEditedAttribute(TLStructuredTypePart attribute) {
		_editedAttribute = attribute;
		fireFormStateChanged();
	}

	/**
	 * Sets the message annotated to the changes this form stores.
	 *
	 * <p>
	 * The message is filled with the label the stored object has before the change. It applies to
	 * the object of the form and to an object {@link #storeAlong(TLObjectOverlay) stored along}
	 * with it. Within an outer transaction, the message of that transaction is used instead.
	 * </p>
	 *
	 * @param commitMessage
	 *        The configuration of the message, {@code null} for the default message naming the
	 *        stored object.
	 */
	public void setCommitMessage(WithCommitMessage commitMessage) {
		_commitMessage = commitMessage;
	}

	/**
	 * Whether the current user may edit the displayed object here.
	 *
	 * <p>
	 * The permission alone, independent of the form's lifecycle state: a form already in edit mode
	 * still reports the permission that got it there. The Edit command combines this with its state
	 * condition, and {@link #enterEditMode()} refuses a transition the permission denies — so the same
	 * decision governs the button, a command a client sends directly, the initial edit mode, an object
	 * switch of an auto-edit form, and the edit-mode channel.
	 * </p>
	 *
	 * <p>
	 * The permission combines the {@link #setEditRule(ViewExecutabilityRule) configured rule} with
	 * the {@link #setEditOperation(BoundCommandGroup) edit operation} on the displayed object, see
	 * {@link ModelAccessPolicy#onEdit(BoundCommandGroup, TLObject)}, or on the
	 * {@link #setEditedAttribute(TLStructuredTypePart) single attribute} the form edits: editing is
	 * offered only where both allow it. Of two
	 * refusals, the stronger one wins (a hidden command beats a disabled one, see
	 * {@link ExecutableState#combine(ExecutableState)}); of two equally strong refusals, the one of
	 * the model right gives the reason. A transient draft (e.g. of a create dialog) is not refused
	 * by the model right: its creation was checked when it was created.
	 * </p>
	 */
	public ExecutableState editPermission() {
		if (_currentObject == null || !_currentObject.tValid()) {
			// Nothing to edit, and a deleted object has no rights to ask for.
			return _editRule.isExecutable(getCurrentObject());
		}
		ExecutableState right = _editOperation == null
			? ExecutableState.NOT_EXEC_HIDDEN
			: _editedAttribute == null
				? ModelAccessPolicy.onEdit(_editOperation, _currentObject)
				: ModelAccessPolicy.onAttribute(_editOperation, _currentObject, _editedAttribute);
		return right.combine(_editRule.isExecutable(getCurrentObject()));
	}

	@Override
	public FormControl getFormControl() {
		return this;
	}

	@Override
	public FormControl getCommandForm() {
		return this;
	}

	@Override
	public void addFormModelListener(FormModelListener listener) {
		_formModelListeners.add(listener);
	}

	@Override
	public void removeFormModelListener(FormModelListener listener) {
		_formModelListeners.remove(listener);
	}

	/**
	 * Registers a {@link FormParticipant} to participate in the form's editing lifecycle.
	 *
	 * @param participant
	 *        The participant to register.
	 */
	public void registerParticipant(FormParticipant participant) {
		if (!_participants.contains(participant)) {
			_participants.add(participant);
		}
	}

	/**
	 * Unregisters a {@link FormParticipant}.
	 *
	 * @param participant
	 *        The participant to unregister.
	 */
	public void unregisterParticipant(FormParticipant participant) {
		_participants.remove(participant);
	}

	/**
	 * Listener notified when a value edited in this form changes: that of a field, or that of a row
	 * of a table in the form.
	 *
	 * <p>
	 * Used by option-based fields whose options depend on other fields, so that they can recompute
	 * their options when a dependency changes.
	 * </p>
	 */
	public interface FieldChangeListener {

		/**
		 * Called after a field value changed.
		 *
		 * @param object
		 *        The object whose value changed, as it is edited in the form: its overlay or
		 *        buffer. The object itself while the form is not edited.
		 * @param part
		 *        The attribute whose field changed.
		 */
		void onFieldChanged(TLObject object, TLStructuredTypePart part);
	}

	/**
	 * Registers a {@link FieldChangeListener}.
	 */
	public void addFieldChangeListener(FieldChangeListener listener) {
		_fieldChangeListeners.add(listener);
	}

	/**
	 * Unregisters a {@link FieldChangeListener}.
	 */
	public void removeFieldChangeListener(FieldChangeListener listener) {
		_fieldChangeListeners.remove(listener);
	}

	/**
	 * Notifies all {@link FieldChangeListener}s that a value of the given attribute changed in the
	 * form: that of a field, or that of a row or another object edited with the object of the form.
	 *
	 * @param object
	 *        The object whose value changed, as it is edited in the form, see
	 *        {@link FieldChangeListener#onFieldChanged(TLObject, TLStructuredTypePart)}.
	 * @param part
	 *        The attribute whose value changed.
	 */
	public void notifyFieldChanged(TLObject object, TLStructuredTypePart part) {
		if (_fieldChangeListeners.isEmpty()) {
			return;
		}
		for (FieldChangeListener listener : new ArrayList<>(_fieldChangeListeners)) {
			listener.onFieldChanged(object, part);
		}
	}

	/**
	 * Follows a value change of the {@link #getOverlay() overlay}.
	 *
	 * <p>
	 * An attribute without a field displaying it is announced by the form: the field of a displayed
	 * attribute announces its change itself.
	 * </p>
	 */
	private void onOverlayValueChanged(TLObjectOverlay overlay, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		if (overlay != _overlay) {
			return;
		}
		if (!isDisplayed(overlay, part)) {
			updateDirtyState();
			if (_validationModel != null) {
				_validationModel.onValueChanged(overlay, part);
			}
			notifyFieldChanged(overlay, part);
		}
		_valueListenerDispatch.valueChanged(overlay, part, oldValue, newValue);
	}

	/**
	 * The dispatch calling the {@link AttributeValueListener}s for the changes of the overlays
	 * edited in this form.
	 */
	public ValueListenerDispatch getValueListenerDispatch() {
		return _valueListenerDispatch;
	}

	/**
	 * Whether a field of a participant shows the given attribute of the given object and announces
	 * its changes itself, see {@link FormParticipant#displays(TLObject, TLStructuredTypePart)}.
	 */
	public boolean isDisplayed(TLObject object, TLStructuredTypePart part) {
		for (FormParticipant participant : _participants) {
			if (participant.displays(object, part)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Announces that a participant {@link FormParticipant#display(TLObject, TLStructuredTypePart)
	 * displays} the given attribute of the given object in another way, or not any longer.
	 */
	public void inputsChanged(TLObject object, TLStructuredTypePart part) {
		if (_validationModel != null) {
			_validationModel.inputsChanged(object, part);
		}
	}

	/**
	 * Makes hidden validation errors visible on all registered participants.
	 */
	public void revealAllValidation() {
		for (FormParticipant participant : _participants) {
			participant.revealAll();
		}
		fireValidityChanged();
	}

	/**
	 * Whether any participant reports a validation error that is visible to the user.
	 *
	 * <p>
	 * Unlike {@link #hasErrors()}, an error that is still hidden (not yet
	 * {@link FormParticipant#revealAll() revealed}, because the user has neither touched the field
	 * nor attempted to save) does not count: a command must stay available as long as the user
	 * cannot see what is wrong.
	 * </p>
	 */
	public boolean hasVisibleErrors() {
		for (FormParticipant participant : _participants) {
			if (!participant.validate()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Sets the input channel that provides the object to display.
	 *
	 * @param channel
	 *        The input channel.
	 */
	public void setInputChannel(ViewChannel channel) {
		_inputRegistration.dispose();
		_inputRegistration = Registration.NONE;
		_inputChannel = channel;
		if (_inputChannel != null) {
			_inputRegistration = _inputChannel.addListener(this::handleInputChanged);
		}
	}

	/**
	 * Sets the optional edit mode channel. When set, the form both publishes edit mode changes to
	 * this channel and reacts to external changes from it.
	 *
	 * <p>
	 * The form publishes a mode once the transition is complete: a listener finds the edit session set
	 * up when the channel becomes {@code true}, and the form displaying its next object - if the edit
	 * ended because the object changed - when it becomes {@code false}.
	 * </p>
	 *
	 * <p>
	 * When the channel value changes from outside (i.e., not triggered by this control):
	 * <ul>
	 * <li>If the channel becomes {@code true} and the form is not in edit mode, it
	 * {@link #enterEditMode() enters edit mode}; if that transition is refused, the form resets the
	 * channel to {@code false}.</li>
	 * <li>If the channel becomes {@code false} and the form is in edit mode, it cancels editing.</li>
	 * </ul>
	 * </p>
	 *
	 * @param channel
	 *        The edit mode channel, may be {@code null}.
	 */
	public void setEditModeChannel(ViewChannel channel) {
		_editModeRegistration.dispose();
		_editModeRegistration = Registration.NONE;
		_editModeChannel = channel;
		if (_editModeChannel != null) {
			_editModeRegistration = _editModeChannel.addListener(this::handleEditModeChannelChanged);
		}
	}

	/**
	 * Sets the optional dirty channel. When set, the form publishes dirty state changes to this
	 * channel.
	 *
	 * @param channel
	 *        The dirty channel, may be {@code null}.
	 */
	public void setDirtyChannel(ViewChannel channel) {
		_dirtyChannel = channel;
	}

	/**
	 * Sets the {@link ModelScope} this control should observe for changes to its current object.
	 *
	 * <p>
	 * Listener registration happens via {@link #onAttach()}/{@link #onDetach()} hooks, so the
	 * listener is active only while this control is displayed.
	 * </p>
	 *
	 * @param scope
	 *        The model scope to observe.
	 */
	public void setModelScope(ModelScope scope) {
		if (_modelScope == scope) {
			return;
		}
		deregisterModelListener();
		_rightsObserver.detach();
		_modelScope = scope;
		registerModelListener();
		if (isAttached()) {
			_rightsObserver.attach(scope);
		}
	}

	/**
	 * The {@link ModelScope} the changes of the model are observed in, also by the fields of this
	 * form.
	 *
	 * @return {@code null} for a form built outside a browser window and for a disposed one.
	 *
	 * @see #setModelScope(ModelScope)
	 */
	public ModelScope getModelScope() {
		return _modelScope;
	}

	/**
	 * Starts observing the current object, and catches up with the changes it missed when this
	 * control resumes.
	 *
	 * <p>
	 * A control that is displayed again after a {@link #detach()} (a hidden sidebar section or tab
	 * keeps its content for re-use) did not observe its object while it was hidden. What it displays
	 * is therefore treated as unknown and the control reacts as to a change of its object, see
	 * {@link #catchUp()}. The first attach is silent where the fields were just built from the object;
	 * a form built before its page is displayed catches up as well, if objects were
	 * {@link SeenRevision#isOutdated() stored} since.
	 * This is the resume behavior of {@link RowSourceObserver} for element lists.
	 * </p>
	 */
	@Override
	protected void onAttach() {
		registerModelListener();
		_rightsObserver.attach(_modelScope);
		if (_suspended || _builtFrom.isOutdated()) {
			_suspended = false;
			catchUp();
		}
		if (_resumeEditMode || _autoEditMode) {
			_resumeEditMode = false;
			enterEditModeByItself();
		}
	}

	/**
	 * Stops observing the current object while this control is not displayed, and gives up the edit
	 * session of a form that entered it by itself.
	 *
	 * <p>
	 * A form holds the lock of its object only while it is displayed, whatever stops displaying it:
	 * a tab or sidebar item left, a unit hidden by its condition, a dialog closed. A form in edit
	 * mode leaves it here, releasing the lock, and enters it again when it is displayed again (as
	 * does a form {@link #setAutoEditMode(boolean) editable whenever an object is available}) - so
	 * another form displayed in its place may edit the same object meanwhile. Cancelling the edit
	 * while the form is hidden ends that: it is displayed in view mode. A form that still {@link #isDirty() holds unsaved
	 * changes} keeps them and its lock: the container hiding it asks the user to save or discard
	 * before it does (see the veto of its
	 * {@link com.top_logic.layout.react.dirty.DirtyChannel dirty channel}), and nothing typed is
	 * dropped because a form went out of view another way.
	 * </p>
	 *
	 * @see #onAttach()
	 */
	@Override
	protected void onDetach() {
		deregisterModelListener();
		_rightsObserver.detach();
		_suspended = true;
		if (_editMode && !_currentObject.tTransient() && !_currentObject.tValid()) {
			// Deleted in the current interaction, before the event told this form.
			onCurrentObjectDeleted();
		} else if (_editMode && !isDirty()) {
			_resumeEditMode = true;
			boolean inputLost = losesInputOfDeleted();
			discardEditSession();
			fireFormStateChanged();
			reportHidden();
			if (inputLost) {
				inputLost();
			}
		}
	}

	/**
	 * Registers this control as {@link ModelListener} for its current object, if displayed and not
	 * yet registered.
	 *
	 * <p>
	 * A transient object is not observed: its changes are not reported by a {@link ModelScope}.
	 * </p>
	 */
	private void registerModelListener() {
		if (!isAttached() || _modelRegistration.isActive() || _modelScope == null || _currentObject == null
			|| _currentObject.tTransient()) {
			return;
		}
		_modelRegistration = _modelScope.addModelListener(_currentObject, this);
	}

	/**
	 * Removes the registration made by {@link #registerModelListener()}, if any.
	 */
	private void deregisterModelListener() {
		_modelRegistration.dispose();
		_modelRegistration = Registration.NONE;
	}

	/**
	 * The checks of the rights the parts of this form depend on, run after each commit while the form
	 * is displayed.
	 *
	 * <p>
	 * The form notices a change of the rights before the displays follow the changed values, so that
	 * no value reaches the client that the same commit has withdrawn from the user.
	 * </p>
	 */
	RightsRecheck rights() {
		return _rights;
	}

	/**
	 * Checks the rights of the user on the displayed objects again: those on the displayed
	 * attributes, and the {@link #editPermission() permission to edit} the object.
	 */
	private void recheckRights() {
		boolean changed = _rights.recheck();
		if (_validationModel != null) {
			// Also for attributes no part of the form displays.
			_validationModel.inputsChanged();
		}
		if (changed && _editMode) {
			// An input may have been dropped.
			fireValidityChanged();
		}
		recheckEditPermission();
	}

	private void recheckEditPermission() {
		if (_editMode || _currentObject == null || !_currentObject.tValid()) {
			return;
		}
		ExecutableState permission = editPermission();
		if (permission.equals(_announcedPermission)) {
			return;
		}
		_announcedPermission = permission;
		for (FormModelListener listener : new ArrayList<>(_formModelListeners)) {
			listener.onEditPermissionChanged(this);
		}
	}

	@Override
	public void notifyChange(ModelChangeEvent event) {
		if (_currentObject == null) {
			return;
		}
		switch (event.getChange(_currentObject)) {
			case DELETED:
				onCurrentObjectChanged(true);
				break;
			case CREATED:
				// The object was displayed before its creation was delivered and may have changed since.
			case UPDATED:
				onCurrentObjectChanged(false);
				break;
			case NONE:
				break;
		}
	}

	/**
	 * Reacts to changes of the current object that happened while this control was not displayed.
	 *
	 * <p>
	 * Which changes happened is unknown, so the current object is treated as changed whenever it is
	 * one a {@link ModelScope} reports changes of: the values shown may stem from the object as well
	 * as from objects associated with it, so no property of the object itself tells whether the
	 * display is still current. A persistent object that is no longer {@link TLObject#tValid()
	 * valid} was deleted meanwhile. A transient object is not observed while displayed either (see
	 * {@link #registerModelListener()}), so there is nothing to catch up with.
	 * </p>
	 */
	private void catchUp() {
		if (_currentObject == null || _currentObject.tTransient()) {
			return;
		}
		onCurrentObjectChanged(!_currentObject.tValid());
	}

	/**
	 * Updates the display after the current object may have changed.
	 *
	 * @param deleted
	 *        Whether the current object was deleted.
	 */
	private void onCurrentObjectChanged(boolean deleted) {
		if (deleted) {
			onCurrentObjectDeleted();
		} else if (_editMode) {
			followStoredChanges();
		} else {
			fireFormStateChanged();
		}
	}

	/**
	 * Makes the edit session show a change stored to the edited object by someone else than this
	 * form.
	 *
	 * <p>
	 * The participants show the stored values wherever the user has not changed anything, see
	 * {@link FormParticipant#onObjectChanged()}. The user's changes stay in the overlay and are
	 * written by the next save.
	 * </p>
	 */
	private void followStoredChanges() {
		reportLossOnce(() -> {
			for (FormParticipant participant : new ArrayList<>(_participants)) {
				participant.onObjectChanged();
			}
		});
		fireValidityChanged();
	}

	/**
	 * Ends the edit session and displays no object any more, because the current one was deleted.
	 * The user is told when input is lost.
	 */
	private void onCurrentObjectDeleted() {
		boolean inputLost = losesInput();
		dropCurrentObject();
		if (inputLost) {
			inputLost();
		}
	}

	/**
	 * Ends the edit session, dropping its input, and displays no object any more.
	 */
	private void dropCurrentObject() {
		boolean wasEditing = _editMode;
		if (wasEditing) {
			discardEditSession();
		}
		deregisterModelListener();
		_currentObject = null;
		updateNoModelMessage();
		fireFormStateChanged();
		if (wasEditing) {
			reportEditLost();
		}
	}

	/**
	 * Makes the form enter edit mode whenever an object becomes available.
	 *
	 * <p>
	 * Set for forms configured with {@code initial-edit-mode} (and no edit-mode channel): such a
	 * form is editable not only for its first object, but also after its input channel switches to
	 * another object (e.g. a new-entry form whose channel is re-filled with a fresh transient
	 * object after each submit). Each entry is subject to the check of {@link #enterEditMode()}, so an
	 * object the {@link #editPermission() edit permission} denies is displayed in view mode.
	 * </p>
	 *
	 * @param autoEditMode
	 *        Whether to re-enter edit mode on every object switch.
	 */
	public void setAutoEditMode(boolean autoEditMode) {
		_autoEditMode = autoEditMode;
	}

	/**
	 * Enters edit mode by acquiring a lock on a persistent object, creating an overlay, notifying
	 * listeners, and finally writing the {@link #setEditModeChannel(ViewChannel) edit-mode channel}.
	 *
	 * <p>
	 * Every transition into edit mode goes through this method, so it is the single place that checks
	 * the {@link #editPermission() edit permission}. It refuses the transition when the form displays
	 * no object, is already in edit mode, or the permission is denied for the displayed object. A
	 * refused transition acquires no lock and creates no overlay; instead, the form writes its actual
	 * mode to the {@link #setEditModeChannel(ViewChannel) edit-mode channel}, so that the channel
	 * always mirrors the form's mode — a channel set to {@code true} while the transition is refused
	 * is reset to {@code false}.
	 * </p>
	 *
	 * <p>
	 * The write-back is {@link ChannelNotificationScope#afterNotification(Runnable) deferred} until
	 * the channel notification in progress has completed (it runs immediately outside any
	 * notification). Writing from inside the notification would let the channel's remaining
	 * listeners receive the outer, outdated value after the reset, so that a listener following the
	 * reported values would end up with the refused mode.
	 * </p>
	 *
	 * <p>
	 * When unsaved changes elsewhere depend on the edit-mode channel, the user is asked before the
	 * lock is acquired. A write the channel refuses in any other way ends the edit session again.
	 * </p>
	 *
	 * @return Whether this call started an edit session.
	 * @throws TopLogicException
	 *         If someone else holds the lock of the displayed object, or of another object edited in
	 *         the form. The form holds no lock then and stays in view mode.
	 * @throws ChannelVetoException
	 *         If the user has to decide about unsaved changes first. The form stays in view mode, and
	 *         enters edit mode once they are saved or discarded.
	 *
	 * @see #enterEditModeByItself()
	 */
	public boolean enterEditMode() {
		return enterEditMode(false);
	}

	/**
	 * Starts editing on request of the user, as the Edit button does: {@link #enterEditMode()
	 * enters edit mode} and moves the keyboard focus to the first input field of the form, so that
	 * the user types right away.
	 *
	 * <p>
	 * A transition the form does by itself or on behalf of a command leaves the focus where it is,
	 * see {@link #enterEditModeByItself()} and {@link #enterEditMode()}.
	 * </p>
	 *
	 * @return Whether this call started an edit session.
	 * @throws TopLogicException
	 *         If someone else holds the lock of the displayed object, or of another object edited in
	 *         the form. The form holds no lock then and stays in view mode.
	 */
	public boolean executeEdit() {
		boolean entered;
		try {
			entered = enterEditMode();
		} catch (ChannelVetoException ex) {
			throw ex.withContinuation(this::executeEdit);
		}
		if (entered) {
			requestFocus();
		}
		return entered;
	}

	/**
	 * Enters edit mode without the user having asked for it, e.g. when the form is displayed with
	 * its edit-mode channel set or switches to another object of a form that is
	 * {@link #setAutoEditMode(boolean) editable whenever an object is available}.
	 *
	 * <p>
	 * Behaves like {@link #enterEditMode()}, except when someone else holds the lock of the displayed
	 * object: then the form stays in view mode, resets its
	 * {@link #setEditModeChannel(ViewChannel) edit-mode channel} to {@code false}, and tells the user
	 * in passing that the object is shown read-only and why (the details of the lock conflict, which
	 * name the holder of the lock where the application reports it), instead of failing. Likewise, it
	 * asks the user about unsaved changes depending on the edit-mode channel itself, and stays in view
	 * mode until they are saved or discarded.
	 * </p>
	 *
	 * @return Whether this call started an edit session.
	 */
	public boolean enterEditModeByItself() {
		return enterEditMode(true);
	}

	/**
	 * Enters edit mode by itself while this form is displayed: now, if it is displayed, otherwise
	 * when it is displayed next.
	 *
	 * <p>
	 * The edit session - and the lock of the object - then lasts as long as the form is displayed
	 * (see {@link #onDetach()}): two forms on the same object, displayed one at a time - on two tabs,
	 * say - each edit it while it is the one shown.
	 * </p>
	 *
	 * @see #enterEditModeByItself()
	 */
	public void enterEditModeWhenDisplayed() {
		if (isAttached()) {
			_resumeEditMode = false;
			enterEditModeByItself();
		} else {
			_resumeEditMode = true;
		}
	}

	private boolean enterEditMode(boolean yieldToLock) {
		if (_editMode || _currentObject == null || !editPermission().isExecutable()) {
			ChannelNotificationScope.current().afterNotification(this::updateEditModeChannel);
			return false;
		}

		// Before anything is prepared for the edit: a question leaves the form as it is.
		try {
			askEditMode(true, yieldToLock ? this::enterEditModeWhenDisplayed : this::enterEditMode);
		} catch (ChannelVetoException ex) {
			if (!yieldToLock) {
				throw ex;
			}
			DirtyConfirmDialogControl.openDialog(getReactContext(), ex);
			return false;
		}

		// Acquire lock first -- if this fails, no overlay is created.
		try {
			acquireLocks();
		} catch (TopLogicException ex) {
			if (!yieldToLock) {
				throw ex;
			}
			ChannelNotificationScope.current().afterNotification(this::updateEditModeChannel);
			ViewMessages.lockConflict(getReactContext(),
				com.top_logic.layout.view.I18NConstants.FORM_SHOWN_READ_ONLY, ex);
			return false;
		}

		beginEditSession();
		// Content built in reaction to the channel edits the overlay of the session.
		try {
			updateEditModeChannel();
		} catch (RuntimeException ex) {
			if (_editMode && !channelShowsMode()) {
				// Refused: back to view mode, giving the lock back.
				discardEditSession();
				fireFormStateChanged();
			}
			throw ex;
		}
		return true;
	}

	/**
	 * Locks the object of the form, and the further objects edited in it, or none of them.
	 *
	 * <p>
	 * A transient object (e.g. the draft of a create dialog) is invisible to other sessions and needs
	 * no lock, nor does an object edited on top of another level, whose edit holds the lock. There,
	 * the further objects are locked one by one when they are displayed: a conflict does not keep the
	 * object of the form from being edited. In a dialog, the stored object is locked through the
	 * {@link #setOuterEdit(OuterEdit) outer edit}.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If someone else has locked one of the objects, or the outer edit has ended.
	 */
	private void acquireLocks() throws TopLogicException {
		followOuterEdit();

		Map<Object, TLObject> locked = new LinkedHashMap<>();
		if (_parentLevel == null) {
			if (!_currentObject.tTransient()) {
				locked.put(this, _currentObject);
			}
			locked.putAll(lockedObjectFields());
		}
		acquireLocks(locked);
		if (_outerEdit != null && _parentLevel != null) {
			enterOuterEdit();
		}
	}

	/**
	 * Starts editing the locked objects, without telling the {@link #setEditModeChannel(ViewChannel)
	 * edit-mode channel}.
	 */
	private void beginEditSession() {
		_editMode = true;
		showEditMode(true);

		if (_inputChannel != null && _inputVeto == null) {
			// The form blocks any object switch while it holds unsaved changes, independent of
			// which object would come next.
			_inputVeto = new VetoListener() {
				@Override
				public List<StateHandler> checkVeto(ViewChannel sender, Object oldValue, Object newValue) {
					return checkDirty(sender);
				}

				@Override
				public List<StateHandler> checkDirty(ViewChannel sender) {
					// The switch ends the edit session, which writes the edit-mode channel. What
					// depends on that is settled first, so that this form can leave edit mode.
					List<StateHandler> result = new ArrayList<>(objectionsToEditMode(false));
					if (isDirty()) {
						result.add(FormControl.this);
					}
					return result;
				}
			};
			_inputChannel.addVetoListener(_inputVeto);
		}

		setupEditSession();
	}

	/** The further objects to lock for an edit of the form, by the control editing them. */
	private Map<ObjectFieldsControl, TLObject> lockedObjectFields() {
		Map<ObjectFieldsControl, TLObject> result = new LinkedHashMap<>();
		for (FormModelListener listener : new ArrayList<>(_formModelListeners)) {
			if (listener instanceof ObjectFieldsControl fields) {
				fields.collectLocked(_currentObject, result);
			}
		}
		return result;
	}

	/**
	 * Acquires all given locks, or none of them.
	 *
	 * @param locked
	 *        The objects to lock by their holder. If there are several, the conflict names the one it
	 *        is about.
	 */
	private void acquireLocks(Map<Object, TLObject> locked) {
		boolean success = false;
		try {
			locked.forEach((holder, object) -> {
				try {
					_locks.acquire(holder, object);
				} catch (TopLogicException ex) {
					throw locked.size() == 1 ? ex : ViewMessages.namingObject(ex, object);
				}
			});
			success = true;
		} finally {
			if (!success) {
				_locks.releaseAll();
				// The fields have prepared themselves for the edit.
				for (FormModelListener listener : new ArrayList<>(_formModelListeners)) {
					if (listener instanceof ObjectFieldsControl fields) {
						fields.onFormStateChanged(this);
					}
				}
			}
		}
	}

	/** The locks of the objects edited in the current edit session. */
	EditLocks locks() {
		return _locks;
	}

	/**
	 * Applies overlay changes to the knowledge base without leaving edit mode.
	 *
	 * <p>
	 * {@link #executeStoreState() Stores} the changes and continues editing in a fresh edit session.
	 * </p>
	 */
	public void executeApply() {
		if (!_editMode || _overlay == null) {
			return;
		}
		if (endDeleted()) {
			return;
		}
		commitPendingInput();
		if (!_overlay.isDirty() && !hasParticipantChanges()) {
			return;
		}

		executeStoreState();
	}

	/**
	 * Validates the form and stores all its changes.
	 *
	 * <p>
	 * This is the single path storing form state: {@link #executeApply()}, {@link #executeSave()}
	 * and the {@link com.top_logic.layout.view.command.StoreFormStateAction} all go through this
	 * method. It runs in this order:
	 * </p>
	 * <ol>
	 * <li>Lets all participants {@link FormParticipant#commitPendingInput() commit} input not yet
	 * part of their values.</li>
	 * <li>{@link #validateOrThrow() Validates} all participants.</li>
	 * <li>{@link #checkWriteRights() Checks the write rights} of all changes.</li>
	 * <li>For a persistent base object, opens a KB transaction, lets every participant
	 * {@link FormParticipant#announceBuffers(BufferSave) announce} the buffers it stores, and then
	 * lets every participant {@link FormParticipant#persist(Transaction) persist} its KB-specific
	 * changes (e.g. a composition table creates its new rows and stores its changed rows).</li>
	 * <li>Lets every participant {@link FormParticipant#applyState() apply} its state.</li>
	 * <li>Stores the overlay through the {@link BufferSave} of this save: writes the attributes it
	 * changed into the base object, with each new (transient) object it holds - a row a table created
	 * for it, or a keyword the user created by typing its name into a select - written as its
	 * persistent object, which is created unless a participant created it already. Then commits the
	 * transaction.</li>
	 * </ol>
	 *
	 * <p>
	 * KB transactions nest: when called within an open transaction (e.g. from an action inside a
	 * {@link com.top_logic.layout.view.command.WithTransactionAction}), the transaction of this
	 * method joins the outer one and the outer transaction decides whether the changes are
	 * committed. Without an outer transaction, the changes are committed by this method.
	 * </p>
	 *
	 * <p>
	 * Storing leaves the editing state as it is: the overlay and the buffers of the participants
	 * keep their values, and a new object stays the new (transient) object. The form
	 * {@link #isDirty() holds them as unsaved changes} until the outermost transaction is committed;
	 * only then the buffers are cleaned up (see {@link Transaction#afterCommit(AfterCommitAction)})
	 * and the form continues in a fresh edit session (new overlay, new validation model,
	 * participants re-register via {@link FormModelListener#onFormStateChanged(FormModel)}): at the
	 * end of this method without an outer transaction, at the commit of the outer transaction
	 * otherwise. When that transaction is rolled back or its commit fails, the form therefore still
	 * holds all input of the user: storing again tries the commit again, and leaving the form asks
	 * about the unsaved changes. In particular, {@link #leaveEditMode()} refuses within the outer
	 * transaction and succeeds after its commit. Storing again within the same outer transaction
	 * writes the new objects of the edit session as the persistent objects created for them by the
	 * first store.
	 * </p>
	 *
	 * <p>
	 * For a transient base object (e.g. in a create dialog), the form opens no transaction: its
	 * changes are applied to the transient object and its transient rows, and the new objects it
	 * refers to stay new objects; they all become persistent together when the object is made
	 * persistent. A participant editing a persistent object stores it in a transaction of its own;
	 * the fresh edit session then starts when the outermost transaction of that store is committed,
	 * as for a persistent base object.
	 * </p>
	 *
	 * <p>
	 * When the edited object was deleted, nothing is stored: the edit session ends - within an open
	 * transaction at its commit -, the form displays no object any more, and the user is told if
	 * input is lost.
	 * </p>
	 *
	 * @return The base object with overlay changes applied, or {@code null} if no overlay exists or
	 *         the edited object was deleted.
	 * @throws TopLogicException
	 *         If a participant could not commit its pending input, if any participant reports a
	 *         validation error, or if the current user is not allowed to write one of the changes,
	 *         see {@link #checkWriteRights()}. In that case nothing is stored.
	 */
	public TLObject executeStoreState() {
		return storeState(AfterStore.FRESH_SESSION);
	}

	/**
	 * What happens to the edit session once its input is stored and committed.
	 */
	private enum AfterStore {
		/** The form continues in a fresh edit session, see {@link FormControl#executeStoreState()}. */
		FRESH_SESSION,

		/** The form leaves the edit mode, see {@link FormControl#executeSave()}. */
		LEAVE_EDIT_MODE;
	}

	/**
	 * The store of the input of an edit session, continuing the edit session when the outermost
	 * transaction it stored in is committed.
	 */
	private final class Store extends CommittableAdapter implements AfterCommitAction {

		private final TLObjectOverlay _stored;

		private final BufferSave _save = new BufferSave();

		private AfterStore _afterStore;

		/** Whether a transaction stored input for this store. */
		private boolean _joined;

		/** Whether the outermost transaction is committed. */
		private boolean _committed;

		/** Whether the method storing the overlay has completed. */
		private boolean _returned;

		/** Takes {@link #referToCreated(TLObject)} back. */
		private Runnable _undoReferences = () -> {
			// Nothing changed yet.
		};

		Store(TLObjectOverlay stored) {
			_stored = stored;
		}

		/**
		 * Starts storing the input once more, within the transaction this store joined before.
		 */
		void begin(AfterStore afterStore) {
			_afterStore = afterStore;
			_returned = false;
			_save.storeAgain();
		}

		/**
		 * Makes the commit of the outermost transaction of the given one continue the edit
		 * session.
		 *
		 * @param unsaved
		 *        Whether the transaction stores input, which is unsaved until that commit.
		 */
		void join(Transaction tx, boolean unsaved) {
			if (!_joined) {
				_joined = true;
				tx.afterCommit(this);
			}
			if (unsaved && _uncommittedStore != this && _overlay == _stored) {
				// The KnowledgeBase handles the commit, see KBUtils.getCurrentContext(KnowledgeBase).
				((CommitHandler) tx.getKnowledgeBase()).addCommittable(this);
				_uncommittedStore = this;
			}
		}

		/**
		 * Makes the given new object of the form refer to the persistent objects this store created,
		 * until the outermost transaction ends without commit.
		 */
		void referToCreated(TLObject newObject) {
			Runnable undoBefore = _undoReferences;
			Runnable undo = _save.referToCreated(newObject);
			_undoReferences = () -> {
				undo.run();
				undoBefore.run();
			};
		}

		/**
		 * Called when the outermost transaction is committed.
		 */
		@Override
		public void execute(UpdateEvent changes) {
			_committed = true;
			if (_uncommittedStore == this) {
				_uncommittedStore = null;
			}
			if (_returned) {
				// Committed by a transaction of the caller.
				onStored(this);
			}
		}

		/**
		 * Called when the outermost transaction ends without commit: the input is unsaved by what
		 * the buffers hold.
		 */
		@Override
		public boolean rollback(CommitContext context) {
			if (_uncommittedStore == this) {
				_uncommittedStore = null;
				_undoReferences.run();
				updateDirtyState();
			}
			return true;
		}

		/**
		 * Called when the method storing the overlay has completed. Continues the edit session
		 * when nothing was stored in a transaction that is still open, so that a failure reaches
		 * the caller first.
		 */
		void returned() {
			_returned = true;
			if (_committed || !_joined) {
				onStored(this);
			}
		}

		TLObjectOverlay stored() {
			return _stored;
		}

		BufferSave save() {
			return _save;
		}

		AfterStore afterStore() {
			return _afterStore;
		}
	}

	/**
	 * Ends the edit session when the edited object was deleted: there is nothing left to store, so
	 * storing neither fails nor looks like a success, see {@link #onCurrentObjectDeleted()}.
	 *
	 * <p>
	 * A transaction still open may be the one deleting the object: the session ends when the
	 * outermost transaction is committed, and keeps its input when that is rolled back.
	 * </p>
	 *
	 * @return Whether the edited object was deleted, so that there is nothing to store.
	 */
	private boolean endDeleted() {
		TLObjectOverlay overlay = _overlay;
		if (overlay == null || overlay.tValid()) {
			_ending = null;
			return false;
		}
		if (_ending == overlay) {
			return true;
		}
		_ending = overlay;
		try (Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction()) {
			tx.afterCommit(changes -> {
				if (_overlay == overlay) {
					onCurrentObjectDeleted();
				}
			});
			tx.commit();
		}
		return true;
	}

	/**
	 * Whether input is lost when the edit session ends now, because its object was deleted. To be
	 * asked before the session is {@link #discardEditSession() discarded}.
	 */
	private boolean losesInput() {
		if (_overlay == null) {
			return false;
		}
		// An input not committed yet is lost as well, also one that cannot be committed.
		boolean refused = tryCommitPendingInput() != null;
		return fetchInputLost() | refused | holdsInput();
	}

	/**
	 * Whether input is lost when the edit session ends now without the user being asked: the object of
	 * the form, or another object edited in it, was deleted, and this form was not told yet.
	 */
	private boolean losesInputOfDeleted() {
		if (_overlay == null) {
			return false;
		}
		if (!_overlay.tValid()) {
			return losesInput();
		}
		// Input that is no unsaved change cannot be saved any more.
		return !isDirty() && holdsInput();
	}

	/**
	 * Whether the user has entered something in this form, no matter whether it can still be saved.
	 */
	private boolean holdsInput() {
		if (_uncommittedStore != null || _overlay.holdsInput()) {
			return true;
		}
		for (FormParticipant participant : new ArrayList<>(_participants)) {
			if (participant.holdsInput()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Tells the user that input is lost, because an object it was entered for was deleted.
	 *
	 * <p>
	 * Participants reporting it while the form lets them {@link #commitPendingInput() commit their
	 * input} or follow a {@link #followStoredChanges() stored change} cause a single message.
	 * </p>
	 */
	public void inputLost() {
		if (_collectingLosses) {
			_inputLost = true;
		} else {
			ViewMessages.info(getReactContext(), com.top_logic.layout.view.I18NConstants.INPUT_LOST_OBJECT_DELETED);
		}
	}

	private TLObject storeState(AfterStore afterStore) {
		if (endDeleted()) {
			return null;
		}
		commitPendingInput();
		validateOrThrow();

		if (_overlay == null) {
			return null;
		}

		if (_level != null) {
			return commitLevel(afterStore);
		}

		checkWriteRights();

		return storeOverlay(afterStore);
	}

	/**
	 * Stores the edit session of a form editing on top of the {@link #setParentLevel(EditLevel)
	 * level of its object}: confirms the level of the session into that level.
	 *
	 * @return The buffer of the parent level that took the changes.
	 */
	private TLObject commitLevel(AfterStore afterStore) {
		List<TLObjectOverlay> along = new ArrayList<>();
		for (FormParticipant participant : _participants) {
			along.addAll(participant.levelBuffers());
		}
		TLObject result = _level.commit(_overlay, along);
		_locks.confirm();
		switch (afterStore) {
			case FRESH_SESSION:
				setupEditSession();
				break;
			case LEAVE_EDIT_MODE:
				exitEditMode();
				break;
		}
		return result;
	}

	private TLObject storeOverlay(AfterStore afterStore) {
		TLObjectOverlay overlay = _overlay;
		TLObject base = overlay.getBase();
		// Within the transaction of an earlier store of this edit session, the store goes on.
		Store store = _uncommittedStore != null ? _uncommittedStore : new Store(overlay);
		store.begin(afterStore);
		BufferSave save = store.save();
		_activeStore = store;
		try {
			if (base.tTransient()) {
				// Storing transfers the values, which is no change the listeners react to.
				_valueListenerDispatch.suspended(() -> {
					announceBuffers(save);
					applyParticipantStates();
					if (save.isPending()) {
						// What waits for a buffer that nobody stored writes to stored objects.
						storeAlong(base, tx -> save.finish());
					}
					// The transient base buffers the changes as well; it is made persistent as a
					// whole.
					overlay.apply();
					store.referToCreated(base);
					return null;
				});
			} else {
				// Without unsaved changes, the transaction changes nothing and needs no observer.
				boolean unsaved = overlay.isDirty() || hasParticipantChanges();
				Transaction tx = base.tKnowledgeBase().beginTransaction(ViewCommitMessage.forEdit(_commitMessage, base));
				try {
					// Storing transfers the values, which is no change the listeners react to.
					_valueListenerDispatch.suspended(() -> {
						announceBuffers(save);
						save.add(List.of(overlay), null, null);

						for (FormParticipant participant : _participants) {
							participant.persist(tx);
						}
						applyParticipantStates();
						TLObject stored = save.store(overlay);
						save.finish();
						return stored;
					});
					// The editing state is the one the user entered until the changes are
					// committed.
					store.join(tx, unsaved);
					tx.commit();
				} finally {
					tx.rollback();
				}
			}
		} finally {
			_activeStore = null;
		}
		store.returned();
		return base;
	}

	/**
	 * Lets all participants announce what they store, so that a new object is created as part of
	 * the container holding it, whoever stores first.
	 */
	private void announceBuffers(BufferSave save) {
		for (FormParticipant participant : _participants) {
			participant.announceBuffers(save);
		}
	}

	/**
	 * Continues the edit session of the given store after its input is stored and - when stored in
	 * a transaction - the outermost transaction is committed: the base object holds all values, so
	 * the overlay has no unsaved changes anymore.
	 *
	 * <p>
	 * A transaction that also deleted the object leaves nothing to edit: the edit session ends. The
	 * input was stored, so none is lost.
	 * </p>
	 */
	private void onStored(Store store) {
		TLObjectOverlay overlay = store.stored();
		overlay.reset();
		if (!_editMode || _overlay != overlay) {
			// The edit session that was stored has ended meanwhile.
			if (_editMode) {
				updateDirtyState();
			}
			return;
		}
		if (!overlay.tValid()) {
			dropCurrentObject();
			return;
		}
		switch (store.afterStore()) {
			case FRESH_SESSION:
				setupEditSession();
				break;
			case LEAVE_EDIT_MODE:
				exitEditMode();
				break;
		}
	}

	/**
	 * The {@link BufferSave} of the store in progress, through which the participants store their
	 * buffers in {@link FormParticipant#persist(Transaction)} and
	 * {@link FormParticipant#applyState()}, so that a new object reached by several of them and by
	 * the form is created once.
	 *
	 * @return {@code null} while the form stores nothing.
	 */
	public BufferSave bufferSave() {
		return _activeStore == null ? null : _activeStore.save();
	}

	/**
	 * Makes the form follow a transaction that a participant opened to store input during
	 * {@link FormParticipant#applyState()}: the form continues its edit session when the outermost
	 * transaction of the given one is committed, and holds the input as unsaved changes until then.
	 *
	 * <p>
	 * A participant that stores into a persistent object in a transaction of its own calls this
	 * before it commits that transaction. A form over a new (transient) object opens no transaction
	 * itself; without the call it would continue in a fresh edit session at once and lose the input
	 * of the participant when the outermost transaction is rolled back or its commit fails. For a
	 * form over a persistent object the call changes nothing, so a participant need not tell the
	 * two apart.
	 * </p>
	 *
	 * @param tx
	 *        The transaction the participant stores in, before its commit.
	 * @throws IllegalStateException
	 *         If the form stores nothing at the moment.
	 */
	public void joinStore(Transaction tx) {
		if (_activeStore == null) {
			throw new IllegalStateException("The form stores nothing.");
		}
		_activeStore.join(tx, true);
	}

	/**
	 * Stores the changes of a buffer edited along with the object of the form, for a participant
	 * during {@link FormParticipant#applyState()}.
	 *
	 * <p>
	 * A new (transient) object receives the changes and becomes persistent with the object that
	 * makes it so. A persistent one is stored through the {@link #bufferSave() save of the form} in
	 * a transaction of its own that {@link #joinStore(Transaction) joins} the store of the form; the
	 * buffer keeps the changes until the outermost transaction is committed.
	 * </p>
	 *
	 * @param buffer
	 *        The buffer to store; one without changes stores nothing.
	 */
	public void storeAlong(TLObjectOverlay buffer) {
		if (!buffer.isDirty()) {
			return;
		}
		TLObject base = buffer.getBase();
		if (base.tTransient()) {
			buffer.apply();
			return;
		}
		storeAlong(base, tx -> {
			bufferSave().store(buffer);
			tx.afterCommit(changes -> buffer.reset());
		});
	}

	/**
	 * Stores into persistent objects along with the object of the form, for a participant during
	 * {@link FormParticipant#applyState()}, in a transaction of its own that
	 * {@link #joinStore(Transaction) joins} the store of the form.
	 *
	 * @param named
	 *        The object the commit message names.
	 * @param store
	 *        Stores through the {@link #bufferSave() save of the form}.
	 */
	void storeAlong(TLObject named, Consumer<Transaction> store) {
		Transaction tx = PersistencyLayer.getKnowledgeBase()
			.beginTransaction(ViewCommitMessage.forEdit(_commitMessage, named));
		try {
			store.accept(tx);
			// Also a form over a transient object, which stores in no transaction of its own,
			// continues its edit session when this one is committed.
			joinStore(tx);
			tx.commit();
		} finally {
			tx.rollback();
		}
	}

	/**
	 * Transfers the state of all participants to the base objects.
	 */
	private void applyParticipantStates() {
		for (FormParticipant participant : _participants) {
			participant.applyState();
		}
	}

	/**
	 * Whether the form stores its changes itself.
	 *
	 * <p>
	 * A form editing an object that is not stored yet - the draft of a create dialog - does not: its
	 * input reaches the draft only, which the command creating the object stores. Leaving the form
	 * without that command drops the draft together with the input, so there is nothing a save could
	 * keep. A form editing on top of another level hands its input to that level.
	 * </p>
	 */
	@Override
	public boolean canSave() {
		return _currentObject == null || _parentLevel != null || !_currentObject.tTransient();
	}

	/**
	 * Saves changes: stores them as {@link #executeStoreState()} does and leaves the edit mode.
	 *
	 * <p>
	 * The form leaves the edit mode when the changes are committed: at the end of this method
	 * without an outer transaction, at the commit of the outer transaction otherwise. Until then,
	 * and when that transaction is rolled back or its commit fails, the form stays in edit mode with
	 * all input as unsaved changes. A form without unsaved changes leaves the edit mode at once.
	 * </p>
	 *
	 * <p>
	 * When the edited object was deleted, nothing can be saved: the edit session ends, the form
	 * displays no object any more, and the user is told if input is lost.
	 * </p>
	 *
	 * <p>
	 * When unsaved changes elsewhere depend on the {@link #setEditModeChannel(ViewChannel) edit-mode
	 * channel}, the user is asked before anything is stored, unless the form has errors. A channel
	 * that refuses the write only after the changes are stored does not take them back: the form then
	 * goes on editing the stored object.
	 * </p>
	 *
	 * @throws ChannelVetoException
	 *         If the user has to decide about unsaved changes first. Nothing is stored, and the save
	 *         goes on once they are saved or discarded.
	 */
	@Override
	public void executeSave() {
		if (!_editMode || _overlay == null) {
			return;
		}
		if (endDeleted()) {
			return;
		}

		commitPendingInput();
		boolean changed = _uncommittedStore != null || _overlay.isDirty() || hasParticipantChanges();
		if (changed && !objectionsToEditMode(false).isEmpty()) {
			// Nobody gives up other input for a save that fails.
			validateOrThrow();
			if (_level == null) {
				// Otherwise checked when the outermost edit is stored.
				checkWriteRights();
			}
		}
		askEditMode(false, this::executeSave);
		if (changed) {
			storeState(AfterStore.LEAVE_EDIT_MODE);
		} else {
			exitEditMode();
		}
	}

	/**
	 * Lets all participants {@link FormParticipant#commitPendingInput() commit} the input they hold
	 * that is not yet part of their values.
	 *
	 * <p>
	 * Runs before the form decides whether anything changed: input that exists only as pending
	 * input changes nothing yet, and the form would otherwise leave edit mode and drop it. Every
	 * participant is asked, also after one refused, so that every problem is shown at once.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If a participant could not commit all of its input. The input then stays in place
	 *         and the form in edit mode.
	 */
	private void commitPendingInput() {
		TopLogicException refusal = tryCommitPendingInput();
		if (fetchInputLost()) {
			inputLost();
		}
		if (refusal != null) {
			fireValidityChanged();
			throw refusal;
		}
	}

	/**
	 * Lets all participants commit their pending input. What they report by {@link #inputLost()}
	 * meanwhile is to be {@link #fetchInputLost() fetched} by the caller.
	 *
	 * @return The first refusal, {@code null} when all input is committed.
	 */
	private TopLogicException tryCommitPendingInput() {
		TopLogicException refusal = null;
		_collectingLosses = true;
		try {
			for (FormParticipant participant : new ArrayList<>(_participants)) {
				try {
					participant.commitPendingInput();
				} catch (TopLogicException ex) {
					if (refusal == null) {
						refusal = ex;
					}
				}
			}
			TLObjectOverlay overlay = _overlay;
			if (overlay != null && overlay.isDirty()
				&& _valueListenerDispatch.suspended(() -> BufferSave.dropDeletedParts(List.of(overlay)))) {
				inputLost();
			}
		} finally {
			_collectingLosses = false;
		}
		return refusal;
	}

	/**
	 * Runs the given action, during which several participants may report {@link #inputLost() lost
	 * input}, and tells the user once.
	 */
	void reportLossOnce(Runnable action) {
		if (_collectingLosses) {
			action.run();
			return;
		}
		_collectingLosses = true;
		try {
			action.run();
		} finally {
			_collectingLosses = false;
		}
		if (fetchInputLost()) {
			inputLost();
		}
	}

	private boolean fetchInputLost() {
		boolean result = _inputLost;
		_inputLost = false;
		return result;
	}

	private boolean hasParticipantChanges() {
		for (FormParticipant participant : _participants) {
			if (participant.isDirty()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Cancels editing, discarding overlay changes and releasing the lock.
	 *
	 * @throws ChannelVetoException
	 *         If unsaved changes elsewhere depend on the {@link #setEditModeChannel(ViewChannel)
	 *         edit-mode channel}. The form keeps its input and its lock, and cancels once those
	 *         changes are saved or discarded.
	 */
	public void executeCancel() {
		_resumeEditMode = false;
		if (!_editMode) {
			return;
		}
		askEditMode(false, this::executeCancel);
		for (FormParticipant participant : _participants) {
			participant.cancel();
		}
		exitEditMode();
	}

	/**
	 * Leaves edit mode without storing or discarding anything.
	 *
	 * <p>
	 * Ends the edit session of a form whose changes are stored and committed, e.g. by
	 * {@link #executeStoreState()}, and releases the lock. Has no effect when the form is not in
	 * edit mode. A form that still {@link #isDirty() holds unsaved changes} stays in edit mode and
	 * keeps them: the input is neither stored (see {@link #executeSave()}) nor dropped (see
	 * {@link #executeCancel()}). Changes stored within a transaction that is not committed yet are
	 * unsaved changes, see {@link #executeStoreState()}.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the form holds unsaved changes.
	 * @throws ChannelVetoException
	 *         If unsaved changes elsewhere depend on the {@link #setEditModeChannel(ViewChannel)
	 *         edit-mode channel}. The form leaves edit mode once they are saved or discarded.
	 */
	public void leaveEditMode() {
		if (!_editMode) {
			return;
		}
		if (isDirty()) {
			throw new TopLogicException(
				com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_UNSAVED_CHANGES);
		}
		askEditMode(false, this::leaveEditMode);
		if (losesInputOfDeleted()) {
			inputLost();
		}
		exitEditMode();
	}

	/**
	 * Validates all participants and throws if any are invalid.
	 *
	 * <p>
	 * Re-runs all constraint checks first, since stored results can be outdated when persistent
	 * data has changed after the value was entered (e.g. a uniqueness conflict introduced by
	 * another commit). Then reveals all hidden validation errors (so model-level errors become
	 * visible via {@code hasError()}) and iterates all participants without short-circuiting.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If any participant reports a validation error. The exception lists the
	 *         {@link #visibleErrorDetails() errors} below its message and names this form as the
	 *         place of the errors, see {@link ValidationErrors#refusal(ResKey, List, ReactControl)}.
	 */
	public void validateOrThrow() {
		if (_validationModel != null) {
			_validationModel.revalidateAll();
		}
		revealAllValidation();

		boolean valid = true;
		for (FormParticipant participant : _participants) {
			if (!participant.validate()) {
				valid = false;
			}
		}
		if (!valid) {
			// The command storing the form comes from a button outside of it (a toolbar, the footer
			// of a dialog), so the refusal names the form as the place of the errors.
			throw ValidationErrors.refusal(
				com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_VALIDATION_ERRORS, visibleErrorDetails(),
				this);
		}
	}

	/**
	 * The validation errors of the form that are visible to the user, each naming where it is, see
	 * {@link FormParticipant#visibleErrors()}.
	 *
	 * @return The messages, in the order of the participants; empty if no participant names an
	 *         error.
	 *
	 * @see #visibleErrorMessage()
	 */
	public List<ResKey> visibleErrorDetails() {
		List<ResKey> errors = new ArrayList<>();
		for (FormParticipant participant : _participants) {
			errors.addAll(participant.visibleErrors());
		}
		return errors;
	}

	/**
	 * Why the form cannot be saved, as one text: the request to fix the validation errors, followed
	 * by the {@link #visibleErrorDetails() visible errors}, one per line, see
	 * {@link ValidationErrors#text(ResKey, List)}.
	 *
	 * <p>
	 * Meant for the reason of a disabled save command; a refused save lists the same errors as
	 * details of its message, see {@link #validateOrThrow()}.
	 * </p>
	 */
	public ResKey visibleErrorMessage() {
		return ValidationErrors.text(com.top_logic.layout.view.command.I18NConstants.ERROR_FORM_HAS_VALIDATION_ERRORS,
			visibleErrorDetails());
	}

	/**
	 * Sets up a fresh edit session: creates a new overlay and validation model, clears participants
	 * (they re-register via {@link #fireFormStateChanged()}), and fires state changed.
	 */
	private void setupEditSession() {
		// Clean up old validation model before replacing it.
		if (_validationModel != null && _validityListener != null) {
			_validationModel.removeConstraintValidationListener(_validityListener);
		}

		_participants.clear();

		stopObservingOverlay();
		_uncommittedStore = null;
		endLevels();
		if (_parentLevel != null) {
			_level = _parentLevel.nested();
			_overlay = (TLObjectOverlay) _level.buffer(_currentObject);
		} else {
			_level = null;
			_overlay = TLObjectOverlay.newOverlay(_currentObject);
		}
		_overlay.addValueChangeListener(_overlayListener);

		// Participants announce a changed validity themselves, once they have applied the new
		// result to their field models - announcing it from here would report the state as seen
		// before the participants updated.
		_validityListener = (overlay, attribute, result) -> {
			putState(VALID, Boolean.valueOf(_validationModel.isValid()));
		};
		_validationModel = new FormValidationModel(AttributeModeTracker::isInputPermitted);
		_validationModel.addInputs((object, part) -> AttributeInputs.display(_participants, object, part));
		if (_level != null) {
			connect(_level, _validationModel);
		}
		_validationModel.addOverlay(_overlay, _currentObject);
		_validationModel.addConstraintValidationListener(_validityListener);
		putState(VALID, Boolean.valueOf(_validationModel.isValid()));

		updateDirtyState();
		fireFormStateChanged();
	}

	/** Gives up the levels of the edit session, on which dialogs may still edit. */
	private void endLevels() {
		EditLevel level = _level != null ? _level : _rowLevel;
		_level = null;
		_rowLevel = null;
		if (level != null) {
			level.end();
		}
	}

	private void stopObservingOverlay() {
		if (_overlay != null) {
			_overlay.removeValueChangeListener(_overlayListener);
		}
	}

	/**
	 * Recalculates the form-level dirty state.
	 *
	 * <p>
	 * Called by field controls when a value changes so the form's overall dirty state is updated.
	 * </p>
	 */
	public void updateDirtyState() {
		showDirtyState();
		for (Runnable listener : new ArrayList<>(_inputListeners)) {
			listener.run();
		}
	}

	/**
	 * Adds a listener called whenever the input in this form may have changed, wherever it was made or
	 * taken back: in a field, in a table, or by code writing a value.
	 *
	 * @return Removes the listener.
	 */
	Runnable addInputListener(Runnable listener) {
		_inputListeners.add(listener);
		return () -> _inputListeners.remove(listener);
	}

	private void showDirtyState() {
		boolean dirty = hasUnsavedChanges();
		putState(DIRTY, Boolean.valueOf(dirty));
		if (_dirtyChannel != null) {
			_dirtyChannel.set(Boolean.valueOf(dirty));
		}
		if (_scopeDirtyChannel != null) {
			_scopeDirtyChannel.updateState(this, dirty);
		}
	}

	// -- StateHandler --

	@Override
	public boolean isDirty() {
		return hasUnsavedChanges();
	}

	/**
	 * Whether the form holds changes that can still be saved.
	 *
	 * <p>
	 * An object that is no longer {@link TLObject#tValid() valid} is gone, and the edits made to it
	 * cannot be kept. Such a form holds nothing to protect: it reports itself clean, so that it
	 * neither publishes a dirty state nor blocks the object switch that replaces the object it
	 * displays.
	 * </p>
	 */
	private boolean hasUnsavedChanges() {
		if (!_editMode || _overlay == null) {
			return false;
		}
		if (_currentObject != null && !_currentObject.tValid()) {
			return false;
		}
		return _uncommittedStore != null || _overlay.isDirty() || hasParticipantChanges();
	}

	@Override
	public boolean hasErrors() {
		return (_validationModel != null && !_validationModel.isValid()) || hasVisibleErrors();
	}

	@Override
	public void executeDiscard() {
		executeCancel();
	}

	/**
	 * The title of the enclosing window or panel, followed by the label of the edited object if it
	 * has one.
	 *
	 * <p>
	 * The title tells forms on the same object apart, the object label tells the objects of the same
	 * view apart. Without either, the form is described by
	 * {@link com.top_logic.layout.react.control.overlay.I18NConstants#DIRTY_CONFIRM_UNNAMED}, never by
	 * an empty text.
	 * </p>
	 */
	@Override
	public String getDescription() {
		Resources resources = Resources.getInstance();
		String title = _title != null ? resources.getString(_title) : null;
		String objectLabel = _currentObject != null ? MetaLabelProvider.INSTANCE.getLabel(_currentObject) : null;
		if (StringServices.isEmpty(title)) {
			if (StringServices.isEmpty(objectLabel)) {
				return resources.getString(com.top_logic.layout.react.control.overlay.I18NConstants.DIRTY_CONFIRM_UNNAMED);
			}
			return objectLabel;
		}
		if (StringServices.isEmpty(objectLabel)) {
			return title;
		}
		return title + ": " + objectLabel;
	}

	/**
	 * Sets the title of the window or panel displaying this form, used in its
	 * {@link #getDescription() description}.
	 *
	 * @param title
	 *        The title, {@code null} for a form displayed without one.
	 */
	public void setTitle(ResKey title) {
		_title = title;
	}

	/**
	 * Sets the scope-level {@link DirtyChannel} that this form publishes its dirty state to.
	 *
	 * @param dirtyChannel
	 *        The dirty channel of the enclosing scope (e.g. tab).
	 */
	public void setScopeDirtyChannel(DirtyChannel dirtyChannel) {
		_scopeDirtyChannel = dirtyChannel;
	}

	/**
	 * Ensures that the current user may write all changes of this form: those of every
	 * {@link FormParticipant} and those of the form's own overlay, including the delete of each part
	 * that the save takes out of a composition without moving it to another one, see
	 * {@link BufferSave#checkApply(List)}. No approval rule may refuse to modify one of the changed
	 * objects as it is stored now.
	 *
	 * <p>
	 * Runs before anything is persisted or applied, so a refused save leaves all buffered changes in
	 * place and the user can correct or cancel the edit.
	 * </p>
	 *
	 * @throws TopLogicException
	 *         If the current user is not allowed to write one of the changes.
	 */
	private void checkWriteRights() {
		_checkedBuffers = editedBuffers();
		try {
			for (FormParticipant participant : _participants) {
				participant.checkApplyState();
			}
			if (_overlay != null) {
				_checkedBuffers.checkApply(List.of(_overlay));
			}
		} finally {
			_checkedBuffers = null;
		}
	}

	/**
	 * A save knowing the buffers of this form and of all its participants as they are now, which
	 * stores nothing: it tells the parts that the save of the form moves from those it deletes, see
	 * {@link BufferSave#place(TLObject)}, and checks the changes, see
	 * {@link BufferSave#checkApply(List)}.
	 */
	BufferSave editedBuffers() {
		if (_checkedBuffers != null) {
			return _checkedBuffers;
		}
		BufferSave result = _uncommittedStore == null ? new BufferSave() : new BufferSave(_uncommittedStore.save());
		for (FormParticipant participant : _participants) {
			result.add(List.copyOf(participant.storedBuffers()), null, null);
		}
		if (_overlay != null) {
			result.add(List.of(_overlay), null, null);
		}
		return result;
	}

	/**
	 * Ends the edit session and announces the resulting view-mode state.
	 *
	 * <p>
	 * Used where the form keeps displaying the same object ({@link #executeSave()},
	 * {@link #executeCancel()}, {@link #leaveEditMode()}): the fields must drop the overlay values
	 * and show the base values again, which the notification triggers.
	 * </p>
	 *
	 * <p>
	 * The callers {@link #askEditMode(boolean, Runnable) ask} before. A channel that refuses the write
	 * nevertheless keeps the form in edit mode, in a fresh edit session.
	 * </p>
	 */
	private void exitEditMode() {
		discardEditSession();

		fireFormStateChanged();
		try {
			updateEditModeChannel();
		} catch (RuntimeException ex) {
			if (!_editMode && !channelShowsMode()) {
				try {
					acquireLocks();
					beginEditSession();
				} catch (RuntimeException failure) {
					ex.addSuppressed(failure);
				}
			}
			throw ex;
		}
	}

	/**
	 * Ends the edit session without notifying the {@link FormModelListener}s.
	 *
	 * <p>
	 * Used where the form stops displaying its current object ({@link #handleInputChanged},
	 * {@link #onCurrentObjectDeleted()}) or stops displaying anything at all
	 * ({@link #onCleanup()}). Such a caller switches the object and then fires once, so that no
	 * field is rebound to the object the form is leaving: rebinding computes field state for that
	 * object (options, constraints, validation) although the result is thrown away by the
	 * notification for the new object — and for a deleted object the computation fails.
	 * </p>
	 *
	 * <p>
	 * The {@link #setEditModeChannel(ViewChannel) edit-mode channel} still reports the edit mode
	 * afterwards. The caller must {@link #updateEditModeChannel() write} it, once the form displays
	 * the object it displays next and has notified its listeners: writing the channel may build
	 * content for the object the form displays at that moment.
	 * </p>
	 */
	private void discardEditSession() {
		if (_inputVeto != null && _inputChannel != null) {
			_inputChannel.removeVetoListener(_inputVeto);
			_inputVeto = null;
		}
		stopObservingOverlay();
		_overlay = null;
		endLevels();
		_editMode = false;
		// What the session stored in an open transaction is no unsaved input of the form anymore.
		_uncommittedStore = null;

		_locks.releaseAll();
		leaveOuterEdit();

		showEditMode(false);
		updateDirtyState();

		if (_validationModel != null && _validityListener != null) {
			_validationModel.removeConstraintValidationListener(_validityListener);
			_validityListener = null;
		}
		_validationModel = null;
		_participants.clear();
		putState(VALID, Boolean.TRUE);
	}

	private void fireFormStateChanged() {
		// The commands ask for the permission again, for the object displayed now.
		_announcedPermission = null;
		// A listener may deregister while being notified, e.g. a field grid disposed by the change.
		for (FormModelListener listener : new ArrayList<>(_formModelListeners)) {
			listener.onFormStateChanged(this);
		}
		// The participants have rebuilt themselves, so what the user sees may differ from before.
		// The second pass reaches every listener with the settled state, independent of the order
		// in which the participants were notified above.
		fireValidityChanged();
	}

	/**
	 * Announces that the validation errors visible to the user may have changed, and with an input
	 * that was rejected the {@link #isDirty() unsaved changes}.
	 *
	 * <p>
	 * Called by participants whose displayed validation state changed, so that commands gated on
	 * {@link #hasVisibleErrors()} re-evaluate their executability.
	 * </p>
	 */
	public void fireValidityChanged() {
		updateDirtyState();
		for (FormModelListener listener : new ArrayList<>(_formModelListeners)) {
			listener.onValidityChanged(this);
		}
		if (!hasVisibleErrors()) {
			corrected();
		}
	}

	/**
	 * The action runs once no participant shows an error any more, at the latest when the edit
	 * session ends or this form is disposed.
	 *
	 * @see #hasVisibleErrors()
	 */
	@Override
	public void whenCorrected(Runnable action) {
		_whenCorrected.add(action);
	}

	/**
	 * Runs the actions waiting for the input to be correct, see {@link #whenCorrected(Runnable)}.
	 */
	private void corrected() {
		if (_whenCorrected.isEmpty()) {
			return;
		}
		List<Runnable> actions = new ArrayList<>(_whenCorrected);
		_whenCorrected.clear();
		actions.forEach(Runnable::run);
	}

	/**
	 * Writes the mode the form has now to the {@link #setEditModeChannel(ViewChannel) edit-mode
	 * channel}.
	 *
	 * <p>
	 * The last step of a transition. A listener notified before may have switched the mode again: the
	 * channel then receives the resulting mode, not the one the transition led to.
	 * </p>
	 */
	private void updateEditModeChannel() {
		if (_editModeChannel != null) {
			_updatingEditMode = true;
			try {
				_editModeChannel.set(Boolean.valueOf(_editMode));
			} finally {
				_updatingEditMode = false;
			}
		}
	}

	/**
	 * Tells the edit-mode channel that the edit session ended since the form lost its object, or the
	 * {@link #setOuterEdit(OuterEdit) edit} it was a part of, which nobody can refuse. Where unsaved
	 * changes depend on the channel, the user is asked about them, and the channel follows once they are
	 * saved or discarded.
	 */
	private void reportEditLost() {
		try {
			updateEditModeChannel();
		} catch (ChannelVetoException ex) {
			DirtyConfirmDialogControl.openDialog(getReactContext(), ex);
		}
	}

	/**
	 * Tells the edit-mode channel that the edit session ended since the form is not displayed any
	 * more. Unsaved changes depending on the channel keep its value: the form displayed next with the
	 * channel starts in edit mode.
	 */
	private void reportHidden() {
		try {
			updateEditModeChannel();
		} catch (ChannelVetoException ex) {
			// Nobody asked to change what the unsaved changes depend on.
		}
	}

	/**
	 * Asks for the given mode before anything changes.
	 *
	 * @param change
	 *        The whole change, made once the unsaved changes objecting to it are saved or discarded.
	 * @throws ChannelVetoException
	 *         If unsaved changes depend on the {@link #setEditModeChannel(ViewChannel) edit-mode
	 *         channel}.
	 */
	private void askEditMode(boolean editMode, Runnable change) {
		List<StateHandler> objections = objectionsToEditMode(editMode);
		if (!objections.isEmpty()) {
			throw new ChannelVetoException(new ArrayList<>(objections), change);
		}
	}

	/**
	 * The unsaved changes outside of this form that object to writing the given mode to the edit-mode
	 * channel, none if the channel has that value already.
	 */
	private List<StateHandler> objectionsToEditMode(boolean editMode) {
		if (_editModeChannel == null || Boolean.valueOf(editMode).equals(_editModeChannel.get())) {
			return List.of();
		}
		return _editModeChannel.dirtyHandlers().stream().filter(handler -> handler != this).toList();
	}

	/**
	 * Whether the edit-mode channel says what mode the form has.
	 */
	private boolean channelShowsMode() {
		return Boolean.TRUE.equals(_editModeChannel.get()) == _editMode;
	}

	private void handleEditModeChannelChanged(ViewChannel sender, Object oldValue, Object newValue) {
		if (_updatingEditMode) {
			// Ignore changes that we ourselves triggered to prevent infinite loops.
			return;
		}
		boolean channelEditMode = Boolean.TRUE.equals(newValue);
		if (channelEditMode && !_editMode) {
			enterEditMode();
		} else if (!channelEditMode && _editMode) {
			executeCancel();
		}
	}

	private void updateNoModelMessage() {
		if (_currentObject == null) {
			setNoModelMessage(_noModelMessage);
		} else {
			setNoModelMessage(null);
		}
		// The message covers the fields, which stay attached.
		visibleChildrenChanged();
	}

	private void handleInputChanged(ViewChannel sender, Object oldValue, Object newValue) {
		// The selection may leave a deleted object before the event of its deletion arrives here.
		boolean inputLost = losesInputOfDeleted();
		boolean wasEditing = _editMode;
		if (wasEditing) {
			discardEditSession();
		}
		deregisterModelListener();
		_currentObject = (TLObject) newValue;
		registerModelListener();
		updateNoModelMessage();

		fireFormStateChanged();
		if (wasEditing) {
			reportEditLost();
		}
		if (inputLost) {
			inputLost();
		}

		if (_autoEditMode) {
			// The form is configured to be editable whenever an object is available, so the
			// object switch re-enters edit mode for the new object, if its edit permission allows
			// and nobody else holds its lock - once the form is displayed.
			enterEditModeWhenDisplayed();
		}
	}

	@Override
	protected void onCleanup() {
		if (_scopeDirtyChannel != null) {
			_scopeDirtyChannel.removeHandler(this);
		}
		if (_editMode) {
			discardEditSession();
			reportHidden();
		}
		deregisterModelListener();
		_rightsObserver.detach();
		// A disposed form observes nothing; it must not keep the window's model scope alive.
		_modelScope = null;
		_inputRegistration.dispose();
		_editModeRegistration.dispose();
		corrected();
	}

	/**
	 * Command that enters edit mode.
	 *
	 * <p>
	 * Refused when {@link #enterEditMode()} refuses the transition, i.e. unless the form displays an
	 * object, is not already in edit mode, and the user has the {@link #editPermission() permission
	 * to edit it} — the condition under which {@link FormCommandModel#editCommand(FormControl) the
	 * Edit command} is executable. The lifecycle commands are dispatched to this control directly, so
	 * the check in {@link #enterEditMode()} applies to them instead of the toolbar button's
	 * executability.
	 * </p>
	 */
	@ReactCommandHandler(CMD_EDIT)
	void handleEdit() {
		if (_currentObject == null) {
			throw CommandErrors.notExecutable(ExecutableState.NO_EXEC_NO_MODEL);
		}
		if (_editMode) {
			throw notExecutable();
		}
		ExecutableState permission = editPermission();
		if (!permission.isExecutable()) {
			throw CommandErrors.notExecutable(permission);
		}
		if (!executeEdit()) {
			throw notExecutable();
		}
	}

	/**
	 * Command that applies overlay changes without leaving edit mode.
	 *
	 * <p>
	 * Refused outside an edit session, see {@link #handleEdit()}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_APPLY)
	void handleApply() {
		if (!_editMode) {
			throw notExecutable();
		}
		executeApply();
	}

	/**
	 * Command that saves changes (applies and exits edit mode).
	 *
	 * <p>
	 * Refused outside an edit session, see {@link #handleEdit()}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_SAVE)
	void handleSave() {
		if (!_editMode) {
			throw notExecutable();
		}
		executeSave();
	}

	/**
	 * Command that cancels editing, discarding changes.
	 *
	 * <p>
	 * Refused outside an edit session, see {@link #handleEdit()}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_CANCEL)
	void handleCancel() {
		if (!_editMode) {
			throw notExecutable();
		}
		executeCancel();
	}

	/**
	 * The content of the form while it displays an object: without one, the form shows its
	 * {@link #setNoModelMessage(String) message} in place of its fields.
	 */
	@Override
	public List<ReactControl> visibleChildren() {
		if (_currentObject == null && _noModelMessage != null) {
			return List.of();
		}
		return super.visibleChildren();
	}

	/**
	 * The lifecycle commands are executable in the states their handlers accept: {@link #CMD_EDIT}
	 * outside an edit session on an object the user may edit, the others within an edit session.
	 */
	@Override
	public ExecutableState scriptingCommandState(String command) {
		switch (command) {
			case CMD_EDIT:
				if (_currentObject == null) {
					return ExecutableState.NO_EXEC_NO_MODEL;
				}
				if (_editMode) {
					return ExecutableState.NOT_EXEC_HIDDEN;
				}
				return editPermission();
			case CMD_APPLY:
			case CMD_SAVE:
			case CMD_CANCEL:
				return _editMode ? super.scriptingCommandState(command) : ExecutableState.NOT_EXEC_HIDDEN;
			default:
				return super.scriptingCommandState(command);
		}
	}

	/**
	 * The refusal of a lifecycle command the form's state does not offer.
	 */
	private static TopLogicException notExecutable() {
		return CommandErrors.notExecutable(ExecutableState.NOT_EXEC_DISABLED);
	}
}
