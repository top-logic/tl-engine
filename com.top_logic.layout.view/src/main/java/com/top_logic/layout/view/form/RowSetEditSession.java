/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.form;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

import com.top_logic.basic.util.ResKey;
import com.top_logic.element.meta.form.validation.FormValidationModel;
import com.top_logic.element.model.copy.CopyOperation;
import com.top_logic.knowledge.service.PersistencyLayer;
import com.top_logic.knowledge.service.Transaction;
import com.top_logic.layout.LabelComparator;
import com.top_logic.layout.component.WithCommitMessage;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.provider.MetaLabelProvider;
import com.top_logic.layout.react.control.select.ValueOrder;
import com.top_logic.layout.view.command.I18NConstants;
import com.top_logic.layout.view.command.ViewCommitMessage;
import com.top_logic.layout.view.security.ModelAccessPolicy;
import com.top_logic.layout.view.table.AttributeCellEditing;
import com.top_logic.layout.view.table.CellEditing;
import com.top_logic.layout.view.table.ColumnSetup;
import com.top_logic.model.TLClass;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLReference;
import com.top_logic.model.TLStructuredTypePart;
import com.top_logic.model.form.ConstraintValidationListener;
import com.top_logic.model.form.OverlayLookup;
import com.top_logic.model.form.ValidationResult;
import com.top_logic.model.impl.TransientTLObjectImpl;
import com.top_logic.model.search.expr.SearchExpression;
import com.top_logic.model.util.TLModelI18N;
import com.top_logic.model.util.TLModelUtil;
import com.top_logic.tool.boundsec.simple.SimpleBoundCommandGroup;
import com.top_logic.util.error.TopLogicException;

/**
 * The editing of a set of row objects within the edit session of a form.
 *
 * <p>
 * When {@link #start() started}, the session wraps every existing row object in a buffer of its
 * {@link #level() level} - a {@link TLObjectOverlay} - and buffers the row list in a
 * {@link CompositionFieldModel}. Rows are added as new objects of the level and removed from the
 * list, and the cells of the rows are edited through field models created once per row and column.
 * Nothing below the rows is copied: a composition of a row is edited on a level of its own, by a
 * {@link #isNested() nested} session.
 * </p>
 *
 * <p>
 * A session of a form registers itself as {@link FormParticipant} of the
 * {@link RowSetOwner#form() form}: the form validates it, and on save the session stores its
 * buffers with {@link BufferSave} - changed rows, new rows, and the changes within their
 * compositions - and applies the remove semantics of the {@link RowSetBinding} to the rows taken
 * out of the row set. A nested session, the one of a dialog for instance, does not take part in the
 * save: {@link #commit()} writes its rows into the editing buffer of the owner, and a session ended
 * without commit leaves the owner as it was.
 * </p>
 *
 * <p>
 * The rows belong to a {@link RowSetOwner}: the object of the form, or a row of a row set the form
 * edits. The membership semantics of the row set (which objects are the rows, what adding and
 * removing means, what is written back on commit) come from the {@link RowSetBinding}.
 * </p>
 *
 * <p>
 * A row whose object is deleted elsewhere while the session runs has nothing left to save. It leaves
 * the row set before the rows are checked and saved, see {@link #commitPendingInput()}. This is no
 * change of the user and needs no right. Input in the row is lost, which the {@link RowSetOwner
 * owner} tells the user. The same holds for a part of a row and for an object edited with a row.
 * </p>
 *
 * <p>
 * A display that computes its rows when it shows them - the rows of a tree - lets the running
 * session {@link #adoptRows(Collection) adopt} the rows it shows instead of having the session read
 * all of them at start.
 * </p>
 *
 * <p>
 * The session lives independently of what displays it: a display observes it through a
 * {@link Listener} and may be created and disposed while the session runs. The session ends with
 * {@link #end()}.
 * </p>
 */
public class RowSetEditSession implements FormParticipant {

	/** Knows no buffer, so that every object has the container it has without the edit. */
	private static final BufferSave NOT_MOVED = new BufferSave();

	/**
	 * Observer of a {@link RowSetEditSession}, typically the display of its rows.
	 */
	public interface Listener {

		/**
		 * Called after a row was added to or removed from the row set.
		 *
		 * @param session
		 *        The session whose row set changed, see {@link RowSetEditSession#currentRows()}.
		 */
		void onRowsChanged(RowSetEditSession session);

		/**
		 * Called after the validation state of the row set as a whole changed, see
		 * {@link RowSetEditSession#fieldModel()}, and when the session ends.
		 *
		 * @param session
		 *        The session whose validation state changed.
		 */
		void onRowSetValidationChanged(RowSetEditSession session);

		/**
		 * Called after the value of an attribute of a row was changed through its cell.
		 *
		 * @param session
		 *        The session the row belongs to.
		 * @param row
		 *        The row whose value changed.
		 * @param part
		 *        The attribute whose value changed.
		 */
		default void onRowValueChanged(RowSetEditSession session, TLObject row, TLStructuredTypePart part) {
			// No reaction by default.
		}

		/**
		 * Called after an input in a cell of a row was rejected: the row holds an unsaved change,
		 * although no value has changed. Also called after an input was
		 * {@link BoundFieldModel#isEditDropped() dropped}, because the object of the row is deleted.
		 *
		 * @param session
		 *        The session the row belongs to.
		 * @param row
		 *        The row of the cell.
		 *
		 * @see BoundFieldModel#getInputError()
		 */
		default void onInputRejected(RowSetEditSession session, TLObject row) {
			// No reaction by default.
		}

		/**
		 * Called after values of a row were changed without passing its cells: a dialog editing
		 * the parts of another row wrote its changes into the buffer of a part that is a row of
		 * this session as well.
		 *
		 * <p>
		 * The field models of the cells of the row already show the new values.
		 * </p>
		 *
		 * @param session
		 *        The session the row belongs to.
		 * @param row
		 *        The row whose values changed.
		 * @param parts
		 *        The attributes whose values changed.
		 */
		default void onRowChanged(RowSetEditSession session, TLObject row, Collection<TLStructuredTypePart> parts) {
			// No reaction by default.
		}

		/**
		 * Called after a value was written into a buffer of the session: a row, an
		 * {@link RowSetEditSession#editObject(TLObject) object edited with the rows}, or the editing
		 * buffer of the {@link RowSetEditSession#owner() owner} of a session taking part in the save
		 * of the form - whoever wrote it: a cell, a field of the form, a script, or the commit of a
		 * dialog.
		 *
		 * @param session
		 *        The session the buffer belongs to.
		 * @param buffer
		 *        The buffer whose value changed.
		 * @param part
		 *        The attribute whose value changed.
		 */
		default void onValueWritten(RowSetEditSession session, TLObject buffer, TLStructuredTypePart part) {
			// No reaction by default.
		}

		/**
		 * Called after code running while a new row is edited - an
		 * {@link com.top_logic.model.annotate.AttributeValueListener} of the row, say - has changed
		 * values of other objects that are stored with the row, see
		 * {@link RowSetEditSession#changedWith(TLObject)}.
		 *
		 * @param session
		 *        The session the row belongs to.
		 * @param row
		 *        The new row.
		 * @return Whether the values can be edited, because nobody else edits these objects. Otherwise,
		 *         the user was told, and the session takes the values back.
		 */
		default boolean onChangedWithRow(RowSetEditSession session, TLObject row) {
			return true;
		}

		/**
		 * Called after a commit that may have changed the rights of the user, when the inputs the
		 * user may not save any longer were dropped: whether a row can be removed, a cell of it
		 * edited, or a row added may have a different answer.
		 *
		 * @param session
		 *        The session whose rights were checked.
		 */
		default void onRightsChecked(RowSetEditSession session) {
			// No reaction by default.
		}

		/**
		 * How the given attribute of a row is displayed, asked while the session is
		 * {@link RowSetEditSession#isEditable() editable}. The observer calls
		 * {@link RowSetEditSession#inputsChanged()} when its answers change.
		 *
		 * @param session
		 *        The session the row belongs to.
		 * @param row
		 *        The row.
		 * @param part
		 *        The attribute of the type of the row.
		 * @return {@link Display#NONE} for an attribute this observer does not display.
		 */
		default Display display(RowSetEditSession session, TLObject row, TLStructuredTypePart part) {
			return Display.NONE;
		}

	}

	private final RowSetOwner _owner;

	/**
	 * Shows the changes a dialog committed into the buffer of a row, see
	 * {@link #onBufferChanged(TLObject, Collection)}.
	 */
	private final EditLevel.Listener _levelListener = new EditLevel.Listener() {
		@Override
		public void onBufferChanged(TLObject buffer, Collection<TLStructuredTypePart> parts) {
			RowSetEditSession.this.onBufferChanged(buffer, parts);
		}

		@Override
		public void onBufferAdded(TLObject buffer, TLObject with) {
			RowSetEditSession.this.onBufferAdded(buffer, with);
		}

		@Override
		public boolean holds(TLObject buffer) {
			return RowSetEditSession.this.holds(buffer);
		}
	};

	/**
	 * Follows a value written to the overlay of a row, see
	 * {@link #onRowValueWritten(TLObjectOverlay, TLStructuredTypePart, Object, Object)}.
	 */
	private final TLObjectOverlay.ValueChangeListener _rowListener = this::onRowValueWritten;

	/**
	 * Follows a value written to an {@link #editObject(TLObject) object edited with the rows}, see
	 * {@link #onEditedValueWritten(TLObjectOverlay, TLStructuredTypePart, Object, Object)}.
	 */
	private final TLObjectOverlay.ValueChangeListener _editedListener = this::onEditedValueWritten;

	private final RowSetBinding _binding;

	/**
	 * The level the owner is edited in, for a session committed into it; {@code null} for a
	 * session taking part in the save of the form.
	 */
	private final EditLevel _parentLevel;

	/** The level holding the buffers of the rows while the session runs. */
	private EditLevel _level;

	private final List<Listener> _listeners = new CopyOnWriteArrayList<>();

	private boolean _editable = true;

	/**
	 * Whether the rows may be changed as long as the user may write the attribute of the
	 * {@link #owner()} holding them: those of a {@link #isNested() nested} session started editable.
	 */
	private boolean _followsOwner;

	/** The rights of the user on the inputs of this session, see {@link #recheckRights()}. */
	private final InputRights _inputRights = new InputRights(this::displays, () -> editedBuffers());

	/**
	 * Ends the {@link RowSetOwner#rights() checks} calling {@link #recheckRights()}, {@code null}
	 * while the session is not running.
	 */
	private Runnable _unfollowRights;

	private CompositionFieldModel _fieldModel;

	private final List<CompositionRowModel> _rowModels = new ArrayList<>();

	/**
	 * The persistent objects of the rows read at session start or adopted later, for orphan
	 * detection on save.
	 */
	private List<TLObject> _originalPersistentObjects;

	/**
	 * The stored objects of the rows removed in this session, see
	 * {@link #adoptRows(Collection)}.
	 */
	private final Set<TLObject> _removedObjects = new HashSet<>();

	/**
	 * The new objects of the new rows removed in this session, see {@link #isRemoved(TLObject)}.
	 */
	private final Set<TLObject> _removedNewObjects = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * Where each new row is created, by the new object of the row: the place the binding named when
	 * the row was added. Without an entry, a row is created where the binding says now.
	 */
	private final Map<TLObject, RowPlace> _places = new IdentityHashMap<>();

	/**
	 * The references of other buffers that hold or held each new row of a session saving its rows one
	 * by one, by the new object of the row: written by whoever puts the row there, the insert function
	 * of a tree, say. The reference that received the row last is the last one.
	 *
	 * @see #placesNewRow(TLObject, TLStructuredTypePart)
	 */
	private final Map<TLObject, Set<Insertion>> _insertions = new IdentityHashMap<>();

	/**
	 * The values written into other buffers together with putting a new row there, or later by code
	 * running while the row is edited, by the new object of the row, see
	 * {@link #placeNewRow(TLObject, Runnable)} and
	 * {@link #writeWithNewRow(TLObject, Map, Runnable)}: stored with the row.
	 */
	private final Map<TLObject, List<ChangeWithRow>> _changesWithRow = new IdentityHashMap<>();

	/**
	 * The attributes written while a new row is {@link #placeNewRow(TLObject, Runnable) put} into other
	 * buffers, or while {@link #writeWithNewRow(TLObject, Map, Runnable) code of the row} runs, with
	 * the values they had before; {@code null} while neither is the case.
	 */
	private Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> _writtenWithRow;

	/**
	 * The objects stored in each multiple reference of a buffer when the buffer got a value of its own
	 * for it, which the later values of the buffer derive from: what others have added since is not
	 * taken out by a value without it.
	 */
	private final Map<Insertion, List<Object>> _storedBefore = new HashMap<>();

	/** Whether the values written with a new row are taken back, see {@link #releaseNewRow(TLObject)}. */
	private boolean _releasingRow;

	/**
	 * The object each copied new row is a copy of, by the new object of the row; without an entry, the
	 * copy has no place beside the object.
	 */
	private final Map<TLObject, TLObject> _copySources = new IdentityHashMap<>();

	/**
	 * The objects in each ordered reference new rows are created in that no buffer of the form writes,
	 * in the order the edit shows them: the stored ones and the new objects of the rows.
	 */
	private final Map<RowPlace, List<TLObject>> _placeOrders = new HashMap<>();

	/**
	 * The container each new object was created in, {@code null} for none, that was
	 * {@link #followPlace(TLObject, TLObject) moved} to another one.
	 */
	private final Map<TLObject, TLObject> _createdWithin = new IdentityHashMap<>();

	/**
	 * Values of another object to store with a new row.
	 *
	 * @param buffer
	 *        The buffer of the object, which shows the values.
	 * @param changes
	 *        A buffer over the same object holding nothing but these values.
	 * @param siblings
	 *        The changes of the multiple references, without the row itself.
	 */
	private record ChangeWithRow(TLObjectOverlay buffer, TLObjectOverlay changes, List<SiblingChange> siblings) {

		/** Applies the {@link #siblings() changes} of the references to the values stored now. */
		void applySiblings() {
			for (SiblingChange change : siblings) {
				TLReference reference = change.reference();
				changes.tUpdate(reference, change.applyTo(changes.getBase().tValue(reference)));
			}
		}
	}

	/**
	 * A reference of a buffer that a new row was put into.
	 *
	 * @param buffer
	 *        The buffer of the object holding the row.
	 * @param reference
	 *        The reference holding the row.
	 */
	private record Insertion(TLObjectOverlay buffer, TLReference reference) {
		// Pure data.
	}

	/**
	 * The buffers of the objects edited with the rows that are no rows, see
	 * {@link #editObject(TLObject)}: buffers of the {@link #level()}, and the editing buffer of the
	 * owner.
	 */
	private final Set<TLObjectOverlay> _editedObjects = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * The row each {@link #_editedObjects object edited with the rows} belongs to that a dialog of
	 * that row edited, see {@link #rowEditing(TLObject)}.
	 */
	private final Map<TLObjectOverlay, TLObject> _editedWith = new IdentityHashMap<>();

	/**
	 * The editing buffer of the owner while a session taking part in the save of the form runs,
	 * whose value changes are announced to the {@link Listener}s like those of the buffers of the
	 * session, see
	 * {@link Listener#onValueWritten(RowSetEditSession, TLObject, TLStructuredTypePart)}.
	 */
	private TLObjectOverlay _observedOwner;

	/**
	 * Whether the session writes the editing buffer of the owner, see
	 * {@link #publishMembership(List)}: a value written meanwhile, by this session or by another
	 * editor following it, is the one of this session, no write of someone else the session follows,
	 * see {@link #followOwnerRows()}.
	 */
	private boolean _publishing;

	/**
	 * The rows {@link #adoptRows(Collection) adopted} since the rows were last written into the
	 * editing buffer of the owner, see {@link #publishMembership(List)}: the owner does not hold
	 * them yet, so a value written by someone else does not drop them.
	 */
	private final Set<TLObject> _unpublished = Collections.newSetFromMap(new IdentityHashMap<>());

	/**
	 * The persistent object each new row was stored as by the last save, see
	 * {@link #savedObject(TLObject)}. Filled when the transaction of the save is committed.
	 */
	private final Map<TLObject, TLObject> _savedObjects = new IdentityHashMap<>();

	/**
	 * Whether a row was {@link #saveRow(TLObject, WithCommitMessage) saved} on its own, so that its
	 * buffers hold values that are stored.
	 */
	private boolean _rowSaved;

	/** Validation listeners registered by this session, for cleanup on end. */
	private final List<ConstraintValidationListener> _validationListeners = new ArrayList<>();

	/** The validation model on which the listeners were registered, for correct cleanup. */
	private FormValidationModel _validationModel;

	/**
	 * The labels of the columns whose cells are edited, by column name, naming the cells in
	 * {@link #visibleErrors()}.
	 */
	private final Map<String, ResKey> _columnLabels = new HashMap<>();

	/** How the cells with a field model are edited, by column name. */
	private final Map<String, CellEditing> _cellEditings = new HashMap<>();

	/**
	 * Creates a {@link RowSetEditSession}.
	 *
	 * @param owner
	 *        The object holding the rows and the form the editing takes part in.
	 * @param binding
	 *        The row-set semantics, {@link RowSetBinding#resolve(TLObject) resolved} against the
	 *        owner.
	 */
	public RowSetEditSession(RowSetOwner owner, RowSetBinding binding) {
		this(owner, binding, null);
	}

	/**
	 * Creates a {@link RowSetEditSession} that edits the rows of an owner on a level of its own on
	 * top of the level the owner is edited in, a dialog for instance.
	 *
	 * <p>
	 * Such a session does not take part in the save of the form. Its changes reach the owner only
	 * when the session is {@link #commit() committed}; a session {@link #end() ended} otherwise
	 * leaves the owner as it was.
	 * </p>
	 *
	 * @param owner
	 *        The object holding the rows, a buffer of the given level, and the form the editing
	 *        takes place in.
	 * @param binding
	 *        The row-set semantics, {@link RowSetBinding#resolve(TLObject) resolved} against the
	 *        owner. Its {@link RowSetBinding#getBoundPart() bound attribute} receives the rows on
	 *        commit.
	 * @param parentLevel
	 *        The level the owner is edited in; {@code null} for a session taking part in the save of
	 *        the form.
	 */
	public RowSetEditSession(RowSetOwner owner, RowSetBinding binding, EditLevel parentLevel) {
		_owner = owner;
		_binding = binding;
		_parentLevel = parentLevel;
	}

	/**
	 * Whether this session edits its rows on top of the level its owner is edited in, and commits
	 * into it, instead of taking part in the save of the form.
	 */
	public boolean isNested() {
		return _parentLevel != null;
	}

	/**
	 * The level holding the buffers of the rows, {@code null} while the session is not running.
	 */
	public EditLevel level() {
		return _level;
	}

	/**
	 * The object holding the rows and the form the editing takes part in.
	 */
	public RowSetOwner owner() {
		return _owner;
	}

	/**
	 * The row-set semantics of this session.
	 */
	public RowSetBinding binding() {
		return _binding;
	}

	/**
	 * Adds an observer of this session.
	 */
	public void addListener(Listener listener) {
		_listeners.add(listener);
	}

	/**
	 * Removes an observer added by {@link #addListener(Listener)}.
	 */
	public void removeListener(Listener listener) {
		_listeners.remove(listener);
	}

	/**
	 * The edit of the rows: the changes of all rows and of the objects edited with them.
	 */
	private AttributeChanges allChanges() {
		return new AttributeChanges() {
			@Override
			public OverlayLookup overlays() {
				return RowSetEditSession.this.overlays();
			}

			@Override
			public Runnable observe(FormControl.FieldChangeListener listener) {
				Listener valueListener = new Listener() {
					@Override
					public void onRowsChanged(RowSetEditSession session) {
						// Not a value change.
					}

					@Override
					public void onRowSetValidationChanged(RowSetEditSession session) {
						// Not a value change.
					}

					@Override
					public void onValueWritten(RowSetEditSession session, TLObject buffer,
							TLStructuredTypePart part) {
						listener.onFieldChanged(buffer, part);
					}
				};
				addListener(valueListener);
				return () -> removeListener(valueListener);
			}
		};
	}

	/**
	 * The edit of the given row: the overlays of the form, and the changes of the values of the
	 * row, entered in its cells or written by others - by the commit of a dialog editing the parts
	 * of another row, say.
	 *
	 * <p>
	 * A change of another row is not announced.
	 * </p>
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 */
	public AttributeChanges rowChanges(TLObject row) {
		return new AttributeChanges() {
			@Override
			public OverlayLookup overlays() {
				return RowSetEditSession.this.overlays();
			}

			@Override
			public Runnable observe(FormControl.FieldChangeListener listener) {
				Listener rowListener = new Listener() {
					@Override
					public void onRowsChanged(RowSetEditSession session) {
						// Not a value change.
					}

					@Override
					public void onRowSetValidationChanged(RowSetEditSession session) {
						// Not a value change.
					}

					@Override
					public void onRowValueChanged(RowSetEditSession session, TLObject changedRow,
							TLStructuredTypePart part) {
						if (changedRow == row) {
							listener.onFieldChanged(changedRow, part);
						}
					}

					@Override
					public void onRowChanged(RowSetEditSession session, TLObject changedRow,
							Collection<TLStructuredTypePart> parts) {
						if (changedRow == row) {
							for (TLStructuredTypePart part : parts) {
								listener.onFieldChanged(changedRow, part);
							}
						}
					}
				};
				addListener(rowListener);
				return () -> removeListener(rowListener);
			}
		};
	}

	/**
	 * The overlays of the form the session takes part in, {@code null} while the session is not
	 * {@link #isRunning() running}.
	 *
	 * <p>
	 * A computation reading the rows in a {@link com.top_logic.model.form.TracingScope} over these
	 * overlays sees them as they are edited: a stored object that is a row - or an
	 * {@link #editObject(TLObject) object edited with the rows} - is read through its buffer, so is
	 * the new object of a new row.
	 * </p>
	 */
	public OverlayLookup overlays() {
		if (_validationModel == null) {
			return null;
		}
		FormControl form = _owner.form();
		// In a dialog on top of another edit, the values edited there count as well.
		return form != null && form.editLevel() != null ? _level : _validationModel;
	}

	/**
	 * Whether the rows may be changed: rows added and removed, and their cells edited.
	 *
	 * <p>
	 * A session that may not change its rows still collects them for display.
	 * </p>
	 */
	public boolean isEditable() {
		return _editable;
	}

	/**
	 * Sets whether the rows may be {@link #isEditable() changed}.
	 */
	public void setEditable(boolean editable) {
		if (editable == _editable) {
			return;
		}
		_editable = editable;
		inputsChanged();
	}

	/**
	 * How the given attribute of a row, or the attribute of the owner holding the rows, is displayed:
	 * read-only while the rows may not be changed, otherwise as the
	 * {@link Listener#display(RowSetEditSession, TLObject, TLStructuredTypePart) listeners} tell, or, if
	 * none of them displays the attribute, as its fields in the row are.
	 */
	@Override
	public Display display(TLObject object, TLStructuredTypePart part) {
		if (_fieldModel == null) {
			return Display.NONE;
		}
		TLStructuredTypePart boundPart = _binding.getBoundPart();
		if (object == _owner.object() && boundPart != null && boundPart.getDefinition() == part.getDefinition()) {
			return _editable ? Display.EDITABLE : Display.READ_ONLY;
		}
		CompositionRowModel row = findRowModel(object);
		if (row == null) {
			return Display.NONE;
		}
		if (!_editable || !ownsRows()) {
			return Display.READ_ONLY;
		}
		Display result = Display.NONE;
		for (Listener listener : _listeners) {
			result = result.and(listener.display(this, object, part));
		}
		if (result != Display.NONE) {
			return result;
		}
		for (BoundFieldModel cell : row.getColumnModels().values()) {
			if (cell instanceof AttributeFieldModel attributeCell && isCellOf(attributeCell, object, part)) {
				result = result.and(cell.isEditable() ? Display.EDITABLE : Display.READ_ONLY);
			}
		}
		return result;
	}

	/**
	 * Decides again which values are demanded in the rows, after the rows or their
	 * {@link #display(TLObject, TLStructuredTypePart) display} changed.
	 */
	public void inputsChanged() {
		if (_validationModel != null) {
			_validationModel.inputsChanged();
		}
	}

	/**
	 * Whether the session is {@link #start() started} and neither {@link #end() ended} nor
	 * {@link #cancel() cancelled}.
	 */
	public boolean isRunning() {
		return _fieldModel != null;
	}

	/**
	 * The field model holding the edited row list, or {@code null} while the session is not
	 * {@link #isRunning() running}.
	 */
	public CompositionFieldModel fieldModel() {
		return _fieldModel;
	}

	/**
	 * The current rows: overlays of the existing rows and the transient new rows, empty while the
	 * session is not {@link #isRunning() running}.
	 */
	public List<TLObject> currentRows() {
		return _fieldModel == null ? List.of() : _fieldModel.getCurrentList();
	}

	/**
	 * Starts editing the rows the owner holds.
	 *
	 * <p>
	 * A session that is not {@link #isNested() nested} takes part in the edit session of the form;
	 * it requires the {@link RowSetOwner#object() editing buffer} of the owner, i.e. a form in edit
	 * mode. It reads the rows the editing buffer holds, which are the stored ones unless another
	 * editor of the attribute changed them before: a table shown later in the edit session starts
	 * with the rows a field or another table of the same attribute added or removed. A nested
	 * session reads the rows the editing buffer of the owner holds as well.
	 * </p>
	 *
	 * <p>
	 * Each row is edited through a buffer of the session's {@link #level() level}; nothing below
	 * the rows is copied. A nested session edits on a level of its own on top of the level of the
	 * owner. A session taking part in the edit of the form buffers its rows on the
	 * {@link RowSetOwner#level() level of the owner}, where the owner has one, otherwise on a root
	 * level of its own.
	 * </p>
	 */
	public void start() {
		end();
		_savedObjects.clear();
		_rowSaved = false;

		EditLevel ownerLevel = _owner.level();
		_level = isNested() ? _parentLevel.nested() : ownerLevel != null ? ownerLevel : new EditLevel();
		_level.addListener(_levelListener);
		List<TLObject> rows;
		if (isNested()) {
			rows = _binding.readRows(_owner.object());
		} else {
			// Read the persistent row objects.
			List<TLObject> stored = _binding.readRows(_owner.base());
			_originalPersistentObjects = new ArrayList<>(stored);
			rows = followsOwnerBuffer() ? _binding.readRows(_owner.object()) : stored;
		}

		// Create a buffer for each existing row object.
		List<TLObjectOverlay> overlayList = new ArrayList<>();
		for (TLObject row : rows) {
			overlayList.add((TLObjectOverlay) _level.buffer(row));
		}

		if (!isNested()) {
			// Publish the overlay list to the owner through the binding.
			publishMembership(new ArrayList<>(overlayList));
		}

		_validationModel = _owner.validationModel();
		if (isNested() && _validationModel != null) {
			_validationModel.addEdits(_level);
		}
		if (!isFormParticipant() && _validationModel != null) {
			_validationModel.addInputs(this);
		}
		_fieldModel = new CompositionFieldModel(new ArrayList<>(overlayList), _binding.getBoundPart());
		for (TLObjectOverlay rowOverlay : overlayList) {
			_rowModels.add(observeRow(rowOverlay));
		}

		if (!isNested()) {
			_owner.join(this);
			// What is computed over the buffers of the session may read the owner as well, which
			// the form edits in its own buffer.
			if (_owner.object() instanceof TLObjectOverlay ownerOverlay) {
				_observedOwner = ownerOverlay;
				ownerOverlay.addValueChangeListener(_editedListener);
			}
		}

		// Reflect constraints of the bound attribute itself in the field model and display.
		wireRowSetValidation();

		_followsOwner = isNested() && _editable && _binding.getBoundPart() != null;
		_unfollowRights = _owner.rights().follow(this::recheckRights);
		inputsChanged();
	}

	/**
	 * Whether the session is a {@link FormParticipant participant} of a form, which asks it for its
	 * {@link #display(TLObject, TLStructuredTypePart) display}: neither a {@link #isNested() nested}
	 * session nor one of a table editing its rows without a form is.
	 */
	private boolean isFormParticipant() {
		return !isNested() && _owner.form() != null;
	}

	/**
	 * Takes the given stored objects as rows into the running session, as if the session had read
	 * them at its {@link #start()}.
	 *
	 * <p>
	 * This is for a display that computes its rows when it shows them - the rows of a tree, which
	 * are computed when their parent is opened -, so that the session does not have to read all
	 * rows when it starts. The objects must be members of the row set the {@link #binding()}
	 * defines: an {@link AttributeRowSetBinding} writes all rows of the session into its attribute
	 * on save.
	 * </p>
	 *
	 * <p>
	 * An adopted row is an original row, no change of the membership of the row set: the session
	 * does not become {@link #isDirty() dirty} by adopting it, nothing is published to the owner,
	 * and the {@link Listener}s are not notified - the display adopting rows shows them already. It
	 * is edited, validated, removed and saved like a row read at start.
	 * </p>
	 *
	 * @param storedRows
	 *        The objects to take as rows: persistent objects or, for a {@link #isNested() nested}
	 *        session, objects as the editing buffer of the owner holds them.
	 * @return The rows the given objects are edited through (their buffers), in the order of the
	 *         given objects. An object that is a row of the session already contributes its
	 *         existing row. An object removed from the row set in this session is left out, so is
	 *         an object that is part of a removed row the binding
	 *         {@link RowSetBinding.RemoveMode#DELETE deletes}.
	 * @throws IllegalStateException
	 *         If the session is not {@link #isRunning() running}.
	 * @see #findRow(TLObject)
	 */
	public List<TLObject> adoptRows(Collection<? extends TLObject> storedRows) {
		if (_fieldModel == null) {
			throw new IllegalStateException("Rows are adopted only by a running session.");
		}
		List<TLObject> result = new ArrayList<>(storedRows.size());
		List<TLObjectOverlay> adopted = new ArrayList<>();
		for (TLObject storedRow : storedRows) {
			TLObject existing = findRow(storedRow);
			if (existing != null) {
				result.add(existing);
			} else if (!isRemoved(storedRow)) {
				TLObjectOverlay rowOverlay = (TLObjectOverlay) _level.buffer(storedRow);
				// Registered at once, so that the object is found as row when given again.
				registerRow(rowOverlay);
				adopted.add(rowOverlay);
				result.add(rowOverlay);
			}
		}
		// The rows are in the order of their models, see removeRows().
		_fieldModel.addOriginalRows(adopted);
		if (!isNested()) {
			_unpublished.addAll(adopted);
		}
		if (!adopted.isEmpty()) {
			inputsChanged();
		}
		return result;
	}

	/**
	 * Takes the given stored object as row into the running session, see
	 * {@link #adoptRows(Collection)}.
	 *
	 * @param storedRow
	 *        The object to take as row.
	 * @return The row the given object is edited through, its existing row if it is a row of the
	 *         session already, {@code null} if it was removed from the row set in this session.
	 * @throws IllegalStateException
	 *         If the session is not {@link #isRunning() running}.
	 */
	public TLObject adoptRow(TLObject storedRow) {
		List<TLObject> rows = adoptRows(List.of(storedRow));
		return rows.isEmpty() ? null : rows.get(0);
	}

	/**
	 * The row the given stored object is edited through in this session.
	 *
	 * @param storedRow
	 *        A stored object.
	 * @return The row (buffer) of the object, {@code null} if the object is no row of the session:
	 *         neither read at start nor adopted, removed, or the session is not
	 *         {@link #isRunning() running}.
	 */
	public TLObject findRow(TLObject storedRow) {
		if (_fieldModel == null) {
			return null;
		}
		CompositionRowModel rowModel = findRowModel(_level.current(storedRow));
		return rowModel == null ? null : rowModel.getRowObject();
	}

	/**
	 * Whether the given object is the new object of a row added in this session, which nothing
	 * outside the session knows until it is saved.
	 *
	 * <p>
	 * A transient object that was a row when the session started is no added row.
	 * </p>
	 *
	 * @param object
	 *        A stored object, the new object of a row, or a buffer standing for one of them.
	 * @return Whether the object is new; for a transient object also {@code true} when the session
	 *         is not {@link #isRunning() running} any longer.
	 */
	public boolean isAdded(TLObject object) {
		TLObject base = (TLObject) TLObjectOverlay.originalObject(object);
		if (!EditLevel.isNew(base)) {
			return false;
		}
		if (_fieldModel == null) {
			return true;
		}
		for (TLObject row : _fieldModel.getOriginalList()) {
			if (TLObjectOverlay.originalObject(row) == base) {
				return false;
			}
		}
		return true;
	}

	/**
	 * Whether the given object was removed from the row set in this session, itself or as part of a
	 * removed row whose removal deletes it. An object that a buffer of the form has moved into another
	 * composition is not removed.
	 *
	 * @param object
	 *        A stored object, the new object of a row added in this session, or a buffer of the
	 *        session standing for one of them.
	 * @return Whether the object is no row of the session because a row was removed; {@code false}
	 *         while the session is not {@link #isRunning() running}.
	 */
	public boolean isRemoved(TLObject object) {
		if (_level == null || (_removedObjects.isEmpty() && _removedNewObjects.isEmpty())) {
			return false;
		}
		TLObject current = _level.current(baseObject(object));
		TLObject base = current instanceof TLObjectOverlay overlay && _level.owns(overlay)
			? overlay.getBase()
			: current;
		if (base == null) {
			return false;
		}
		if (_removedNewObjects.contains(base) || _removedObjects.contains(base)) {
			return !isMoved(base, editedBuffers());
		}
		return _binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE
			&& isPartOf(base, _removedObjects, _removedNewObjects, NOT_MOVED)
			&& isPartOfRemoved(base, editedBuffers());
	}

	/**
	 * The buffers the save storing this session stores, which tell where it moves an object.
	 */
	private BufferSave editedBuffers() {
		FormControl form = _owner.form();
		if (form != null) {
			return form.editedBuffers();
		}
		BufferSave result = new BufferSave();
		result.add(storedBuffers(), null, null);
		return result;
	}

	/**
	 * Whether a buffer of the form adds the given object to another composition than the one holding
	 * the rows of this session: an object taken out of the rows is then moved, not removed.
	 *
	 * <p>
	 * Where the rows are no value of an attribute, a new row is not moved while it is in the
	 * reference it is created in, see {@link RowPlace}, or, without one, in the object it was created
	 * within.
	 * </p>
	 *
	 * @param object
	 *        A stored object or a new object.
	 * @param buffers
	 *        The {@link #editedBuffers()}.
	 */
	private boolean isMoved(TLObject object, BufferSave buffers) {
		BufferSave.Place place = buffers.place(object);
		if (place == null) {
			return false;
		}
		TLStructuredTypePart boundPart = _binding.getBoundPart();
		if (boundPart != null) {
			return !place.isAt(_owner.base(), boundPart);
		}
		if (!object.tTransient()) {
			return true;
		}
		RowPlace createdAt = createdAt(object);
		if (createdAt != null) {
			return !place.isAt(createdAt.container(), createdAt.reference());
		}
		TLObject container =
			_createdWithin.containsKey(object) ? _createdWithin.get(object) : object.tContainer();
		return container == null || !place.container().equals(baseObject(container));
	}

	/**
	 * Those of the given objects, no buffers, that are not {@link #isMoved(TLObject, BufferSave) moved}.
	 */
	private Set<TLObject> notMoved(Set<TLObject> objects, BufferSave buffers) {
		List<TLObject> moved = objects.stream().filter(object -> object.tValid() && isMoved(object, buffers)).toList();
		if (moved.isEmpty()) {
			return objects;
		}
		Set<TLObject> result = new HashSet<>(objects);
		result.removeAll(moved);
		return result;
	}

	/**
	 * The buffer through which the given object is edited in this session: its row, when it is a
	 * row of the session, and otherwise a buffer edited with the rows and stored with them on save.
	 *
	 * <p>
	 * This is for an object the editing of the rows writes into without it being a row - the object
	 * holding the top-level rows of a tree, say, whose composition receives a new top-level row. The
	 * object of the form itself is edited through the editing buffer of the form, which the form
	 * stores; any other object gets a buffer of the session's {@link #level()}, which the session
	 * stores with its rows. Such a buffer is read through the {@link #overlays()} like a row, takes
	 * part in the checks of the rows and makes the session {@link #isDirty() dirty} when it is
	 * changed, but is no row: it is no member of the row set.
	 * </p>
	 *
	 * @param object
	 *        The stored object to edit, or a buffer of the session, which is returned as it is.
	 * @return The buffer to read and write the values of the object through, {@code null} for an
	 *         object that was {@link #isRemoved(TLObject) removed}.
	 * @throws IllegalStateException
	 *         If the session is not {@link #isRunning() running}.
	 */
	public TLObject editObject(TLObject object) {
		if (_fieldModel == null) {
			throw new IllegalStateException("Objects are edited only in a running session.");
		}
		if (isRemoved(object)) {
			return null;
		}
		TLObject row = findRow(baseObject(object));
		if (row != null) {
			return row;
		}
		TLObject ownerBuffer = _owner.object();
		if (!isNested() && ownerBuffer instanceof TLObjectOverlay ownerOverlay
			&& (object == ownerOverlay || baseObject(object) == ownerOverlay.getBase())) {
			// Observed since the start, see start().
			_editedObjects.add(ownerOverlay);
			return ownerOverlay;
		}
		TLObject buffer = _level.buffer(object);
		if (buffer instanceof TLObjectOverlay overlay) {
			addEdited(overlay);
		}
		return buffer;
	}

	private void addEdited(TLObjectOverlay overlay) {
		if (_editedObjects.add(overlay)) {
			overlay.addValueChangeListener(_editedListener);
			watchValidation(overlay, overlay.getBase());
		}
	}

	/**
	 * Takes a buffer a dialog of a row committed into the level of the session along with the row
	 * as an object edited with that row: it is stored with the row.
	 */
	private void onBufferAdded(TLObject buffer, TLObject with) {
		if (_fieldModel == null || !(buffer instanceof TLObjectOverlay overlay) || findRowModel(with) == null) {
			// Not committed along with a row of this session.
			return;
		}
		addEdited(overlay);
		_editedWith.put(overlay, with);
	}

	/**
	 * The row whose edit the given buffer belongs to.
	 *
	 * @param buffer
	 *        A buffer of the session.
	 * @return The buffer itself for a row, the row a dialog of which edited the given
	 *         {@link #editObject(TLObject) object edited with the rows}, {@code null} for any other
	 *         object.
	 */
	public TLObject rowEditing(TLObject buffer) {
		if (findRowModel(buffer) != null) {
			return buffer;
		}
		return buffer instanceof TLObjectOverlay overlay ? _editedWith.get(overlay) : null;
	}

	/**
	 * The given row with the objects edited with it, which are stored with the row.
	 */
	private List<TLObject> withEditedObjects(TLObject row) {
		List<TLObject> result = new ArrayList<>();
		result.add(row);
		for (Map.Entry<TLObjectOverlay, TLObject> entry : _editedWith.entrySet()) {
			if (entry.getValue() == row && entry.getKey().isDirty()) {
				result.add(entry.getKey());
			}
		}
		return result;
	}

	/**
	 * The object the given buffer of the session's level stands for, any other object itself.
	 */
	private TLObject baseObject(TLObject object) {
		return object instanceof TLObjectOverlay overlay && _level != null && _level.owns(overlay)
			? overlay.getBase()
			: object;
	}

	/**
	 * Whether the given buffer is one of the {@link #editObject(TLObject) objects edited with the
	 * rows} that the session stores itself: a buffer of its level, not the editing buffer of the
	 * owner, which the form stores.
	 */
	private boolean isOwnEditedObject(TLObjectOverlay buffer) {
		// On the level of the owner, the editing buffer of the owner is a buffer of the level.
		return _level != null && _level.owns(buffer) && buffer != _owner.object();
	}

	/**
	 * Makes the given buffer of an existing object a row the session holds from the start: it gets
	 * a row model, is observed, tracked by the {@link #fieldModel()} for dirty state, and registered
	 * with the validation, so that the constraints of its attributes (mandatory, range) are
	 * evaluated.
	 *
	 * <p>
	 * The row is not appended to the rows of the {@link #fieldModel()}: the caller does that for
	 * all rows it registers at once.
	 * </p>
	 */
	private void registerRow(TLObjectOverlay rowOverlay) {
		_rowModels.add(observeRow(rowOverlay));
		if (!isNested()) {
			_originalPersistentObjects.add(rowOverlay.getBase());
		}
	}

	/**
	 * Whether the session reads its rows from the {@link RowSetOwner#object() editing buffer} of
	 * the owner, which other editors of the attribute holding the rows write as well, see
	 * {@link #followOwnerRows()}.
	 */
	private boolean followsOwnerBuffer() {
		return _binding.getBoundPart() != null && _owner.object() instanceof TLObjectOverlay;
	}

	/**
	 * Registers the given buffer with the validation, unless another editor sharing the level of
	 * the session registered it before.
	 */
	private void watchValidation(TLObjectOverlay buffer, TLObject edited) {
		FormValidationModel validationModel = _validationModel;
		if (validationModel != null && validationModel.getExistingOverlay(buffer) != buffer) {
			validationModel.addOverlay(buffer, edited);
		}
	}

	/**
	 * Ends the checks of the given buffer, unless another editor sharing the level of the session
	 * still edits it.
	 */
	private void unwatchValidation(FormValidationModel validationModel, TLObject buffer) {
		if (validationModel != null && (_level == null || !_level.isHeld(buffer, _levelListener))) {
			validationModel.removeOverlay(buffer);
		}
	}

	/**
	 * Whether the session edits the given buffer of its level: as a row or as an object edited
	 * with the rows.
	 */
	private boolean holds(TLObject buffer) {
		return findRowModel(buffer) != null
			|| (buffer instanceof TLObjectOverlay overlay && _editedObjects.contains(overlay));
	}

	/**
	 * Makes the session follow the changes of the given buffer of its level, which becomes a row:
	 * the buffer of a stored object, or the one of a new object another editor of the attribute
	 * created. The counterpart of {@link #dropRowModel(CompositionRowModel)}.
	 *
	 * <p>
	 * The row is not appended to the rows of the {@link #fieldModel()}.
	 * </p>
	 */
	private CompositionRowModel observeRow(TLObjectOverlay row) {
		row.addValueChangeListener(_rowListener);
		watchValidation(row, row.getBase());
		if (EditLevel.isNew(row)) {
			return CompositionRowModel.forNew(row);
		}
		_fieldModel.addRowOverlay(row);
		return CompositionRowModel.forExisting(row);
	}

	/**
	 * Reflects constraints of the bound attribute itself (e.g. a required minimum number of
	 * entries) in the row-set {@link #fieldModel()} and notifies the listeners to display them.
	 *
	 * <p>
	 * Without this wiring, such a constraint would only block saving without any visible location
	 * of the problem: the bound attribute is displayed as a table and has no regular field chrome
	 * showing validation errors.
	 * </p>
	 */
	private void wireRowSetValidation() {
		FormValidationModel validationModel = _validationModel;
		TLObject owner = _owner.object();
		TLStructuredTypePart boundPart = _binding.getBoundPart();
		if (validationModel == null || owner == null || _fieldModel == null || boundPart == null) {
			return;
		}

		_fieldModel.applyValidationResult(validationModel.getValidation(owner, boundPart));

		ConstraintValidationListener listener = (changedOverlay, attr, result) -> {
			if (changedOverlay == owner && attr.equals(boundPart)) {
				_fieldModel.applyValidationResult(result);
			}
		};
		validationModel.addConstraintValidationListener(listener);
		_validationListeners.add(listener);

		_fieldModel.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				// Value changes are reported through Listener.onRowsChanged().
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// Not displayed.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				fireValidationChanged();
				_owner.fireValidityChanged();
			}
		});

		fireValidationChanged();
	}

	/**
	 * Ends the session: discards all its state - validation listeners, row overlays, the field
	 * model - and withdraws its participation in the form.
	 *
	 * <p>
	 * The field models of the cells are {@link BoundFieldModel#dispose() disposed}, also after the
	 * form {@link #cancel() cancelled} the session: a cell editing a composition of a row closes its
	 * open dialog.
	 * </p>
	 */
	public void end() {
		if (_unfollowRights != null) {
			_unfollowRights.run();
			_unfollowRights = null;
		}
		_inputRights.clear();
		dropInsertedRows();

		FormValidationModel endedValidation = _validationModel;

		// Remove validation listeners and row overlays from the model they were registered on
		// (which may differ from the current model after the form set up a fresh edit session).
		if (_validationModel != null) {
			for (ConstraintValidationListener listener : _validationListeners) {
				_validationModel.removeConstraintValidationListener(listener);
			}
			if (!isFormParticipant()) {
				_validationModel.removeInputs(this);
			}
			if (isNested()) {
				// What was not committed is not saved, the checks do not see it any longer.
				_validationModel.removeEdits(_level);
			}
			for (CompositionRowModel row : _rowModels) {
				unwatchValidation(_validationModel, row.getRowObject());
			}
			for (TLObjectOverlay edited : _editedObjects) {
				if (isOwnEditedObject(edited)) {
					unwatchValidation(_validationModel, edited);
				}
			}
			if (isNested()) {
				_validationModel.revalidateErrors();
			}
			_validationModel = null;
		}
		_validationListeners.clear();

		if (_fieldModel != null) {
			_owner.leave(this);
			_fieldModel = null;
		}
		for (CompositionRowModel row : _rowModels) {
			disposeCells(row);
			stopObserving(row);
		}
		_rowModels.clear();
		for (TLObjectOverlay edited : _editedObjects) {
			edited.removeValueChangeListener(_editedListener);
		}
		_editedObjects.clear();
		_editedWith.clear();
		if (endedValidation != null && endedValidation == _owner.validationModel()) {
			// What the session displayed may be displayed elsewhere.
			endedValidation.inputsChanged();
		}
		if (_observedOwner != null) {
			_observedOwner.removeValueChangeListener(_editedListener);
			_observedOwner = null;
		}
		_originalPersistentObjects = null;
		_unpublished.clear();
		if (_level != null && _binding.getBoundPart() == null) {
			// Only the value of an attribute keeps the removal in the form.
			_removedObjects.forEach(_level::undelete);
		}
		_removedObjects.clear();
		_removedNewObjects.clear();
		_places.clear();
		_insertions.clear();
		_changesWithRow.clear();
		_storedBefore.clear();
		_copySources.clear();
		_placeOrders.clear();
		_createdWithin.clear();
		EditLevel level = _level;
		_level = null;
		if (level != null) {
			level.removeListener(_levelListener);
			if (isNested() || _owner.form() == null) {
				level.end();
			}
		}

		// Clear any displayed row-set error (the field model is now gone).
		fireValidationChanged();
	}

	private void stopObserving(CompositionRowModel row) {
		row.getRowOverlay().removeValueChangeListener(_rowListener);
	}

	/**
	 * Follows a value written to the overlay of a row, by the cell of the row or by code such as an
	 * {@link com.top_logic.model.annotate.AttributeValueListener}.
	 *
	 * <p>
	 * A cell showing the attribute shows the value and announces the change itself (see
	 * {@link AttributeFieldModel}); for an attribute without a cell, the change is announced here.
	 * The {@link com.top_logic.model.annotate.AttributeValueListener}s of the attribute are called
	 * through the {@link RowSetOwner#valueListenerDispatch() dispatch} of the owner.
	 * </p>
	 */
	private void onRowValueWritten(TLObjectOverlay row, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		recordWritten(row, part, oldValue);
		recordInsertion(row, part, oldValue, newValue);
		followPlaces(row, part, oldValue, newValue);
		if (!displays(row, part)) {
			_owner.updateDirtyState();
			FormValidationModel validationModel = _validationModel;
			if (validationModel != null) {
				validationModel.onValueChanged(row, part);
			}
			for (Listener listener : new ArrayList<>(_listeners)) {
				listener.onRowChanged(this, row, List.of(part));
			}
			announceToForm(row, part);
		}
		try {
			callValueListeners(row, part, oldValue, newValue);
		} finally {
			// The value stays an input in the row when a listener fails.
			fireValueWritten(row, part);
		}
	}

	/**
	 * Follows a value written to an {@link #editObject(TLObject) object edited with the rows}.
	 *
	 * <p>
	 * A buffer of the session's level is treated like a row without cells: the form's dirty state
	 * and the checks of the attribute follow, and the
	 * {@link com.top_logic.model.annotate.AttributeValueListener}s of the attribute are called. The
	 * editing buffer of the owner is followed by its form, which does all that itself. Either way
	 * the {@link Listener}s learn about the value written.
	 * </p>
	 */
	private void onEditedValueWritten(TLObjectOverlay buffer, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		recordWritten(buffer, part, oldValue);
		recordInsertion(buffer, part, oldValue, newValue);
		followPlaces(buffer, part, oldValue, newValue);
		if (isOwnEditedObject(buffer)) {
			_owner.updateDirtyState();
			FormValidationModel validationModel = _validationModel;
			if (validationModel != null) {
				validationModel.onValueChanged(buffer, part);
			}
			announceToForm(buffer, part);
			callValueListeners(buffer, part, oldValue, newValue);
		} else if (buffer == _observedOwner && !_publishing && isBoundPart(part)) {
			followOwnerRows();
			if (part instanceof TLReference reference && reference.isComposite()) {
				// An object put into the value is a row only now.
				followInto(buffer, newRows(buffer, oldValue), newRows(buffer, newValue));
			}
		}
		fireValueWritten(buffer, part);
	}

	/**
	 * Calls the {@link com.top_logic.model.annotate.AttributeValueListener}s of a written attribute. What
	 * they write into other buffers belongs to the edit of a new row, if the value written does.
	 *
	 * <p>
	 * For a buffer edited in several places, the first one calls them, see
	 * {@link EditLevel#isFirstHolder(TLObject, EditLevel.Listener)}.
	 * </p>
	 */
	private void callValueListeners(TLObjectOverlay buffer, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		if (!_level.isFirstHolder(buffer, _levelListener)) {
			return;
		}
		Runnable listeners =
			() -> _owner.valueListenerDispatch().valueChanged(buffer, part, oldValue, newValue);
		TLObject newRow = newRowWritten(buffer, part);
		if (newRow == null) {
			listeners.run();
		} else {
			Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written = new LinkedHashMap<>();
			written.computeIfAbsent(buffer, x -> new LinkedHashMap<>()).put(part, oldValue);
			writeWithNewRow(newRow, written, listeners);
		}
	}

	/**
	 * The new row whose edit a value written into the given buffer belongs to, in a session saving its
	 * rows one by one: the row itself, or the one the written reference holds or has held.
	 *
	 * @return {@code null} for a value of no new row, and for one that is recorded already or taken back.
	 */
	private TLObject newRowWritten(TLObjectOverlay buffer, TLStructuredTypePart part) {
		if (!savesRowsAlone() || _writtenWithRow != null || _releasingRow || _inputRights.isRechecking()) {
			return null;
		}
		TLObject row = rowEditing(buffer);
		if (row != null && EditLevel.isNew(row)) {
			return row;
		}
		if (part instanceof TLReference reference) {
			Insertion insertion = new Insertion(buffer, reference);
			for (Map.Entry<TLObject, Set<Insertion>> entry : _insertions.entrySet()) {
				TLObject placed = entry.getValue().contains(insertion) ? findRow(entry.getKey()) : null;
				if (placed != null) {
					return placed;
				}
			}
		}
		return null;
	}

	/**
	 * Whether the given attribute shares its value with the {@link RowSetBinding#getBoundPart()
	 * bound attribute}.
	 */
	private boolean isBoundPart(TLStructuredTypePart part) {
		TLStructuredTypePart boundPart = _binding.getBoundPart();
		return boundPart != null && boundPart.getDefinition() == part.getDefinition();
	}

	/**
	 * Writes the given rows into the {@link RowSetBinding#getBoundPart() bound attribute} of the
	 * editing buffer of the owner, see {@link RowSetBinding#updateMembership(TLObject, List)}.
	 */
	private void publishMembership(List<TLObject> rows) {
		boolean before = _publishing;
		_publishing = true;
		try {
			_binding.updateMembership(_owner.object(), rows);
		} finally {
			_publishing = before;
		}
		_unpublished.clear();
	}

	/**
	 * Makes the rows the editing buffer of the owner holds in the
	 * {@link RowSetBinding#getBoundPart() bound attribute} the rows of this session, after someone
	 * else - a field of the form, another table of the same attribute, an
	 * {@link com.top_logic.model.annotate.AttributeValueListener}, a script - wrote the attribute.
	 *
	 * <p>
	 * A row no longer held is removed, as by {@link #removeRows(Collection)}: the save applies the
	 * remove semantics of the binding to it, a composition deletes its part. An object held that is
	 * no row becomes one: a stored object is edited through a buffer of the session, a row removed
	 * before comes back as it was edited, a new object is created on save. The rows stand in the
	 * order the attribute holds them in, if it is {@link TLStructuredTypePart#isOrdered() ordered};
	 * otherwise they keep their order, and the rows that are new to the session follow. The change
	 * is an input in the row set, as the one of the user: from then on, the {@link #fieldModel()
	 * field model of the row set} shows its errors.
	 * </p>
	 *
	 * <p>
	 * Another table of a composition creates its new rows in the level of the form this session
	 * edits in as well: such a new row becomes a row here too, and the save of the form stores it
	 * once. An attribute holding its stored value again gives the {@link #followStored() stored
	 * rows}, which are no change.
	 * </p>
	 */
	private void followOwnerRows() {
		if (_fieldModel == null || _inputRights.isRechecking()) {
			// The rows dropped for the rights of the user are taken out of the value by this session.
			return;
		}
		// Before the rows are compared with the value: a deleted row was not removed by the user.
		List<CompositionRowModel> deleted = deletedRows();
		if (!deleted.isEmpty()) {
			boolean inputLost = dropRows(deleted);
			rowsChanged();
			if (inputLost) {
				_owner.inputLost();
			}
		}
		TLStructuredTypePart boundPart = _binding.getBoundPart();
		if (!_observedOwner.isChanged(boundPart)) {
			// The value is the stored one again, see onObjectChanged().
			followStored();
			return;
		}
		Set<TLObject> held = Collections.newSetFromMap(new IdentityHashMap<>());
		List<TLObject> written = new ArrayList<>();
		for (TLObject element : ownerValues(boundPart)) {
			TLObject row = followedRow(element);
			if (held.add(row)) {
				written.add(row);
			}
		}
		List<TLObject> current = _fieldModel.getCurrentList();
		held.addAll(_unpublished);
		Set<TLObject> taken = Collections.newSetFromMap(new IdentityHashMap<>());
		List<TLObject> rows = new ArrayList<>();
		if (boundPart.isOrdered()) {
			for (TLObject row : written) {
				if (taken.add(row)) {
					rows.add(row);
				}
			}
		}
		// The rows stay in their order, where the attribute defines none.
		for (TLObject row : current) {
			if (held.contains(row) && taken.add(row)) {
				rows.add(row);
			}
		}
		for (TLObject row : written) {
			if (taken.add(row)) {
				rows.add(row);
			}
		}
		if (sameRows(rows, current)) {
			return;
		}
		setRows(rows);
		// A change of the rows is an input in the row set: its errors are shown from now on.
		_fieldModel.setRevealed(true);
	}

	/**
	 * The row of the session the given value of the bound attribute stands for, a buffer of the
	 * session's level for an object that is no row.
	 */
	private TLObject followedRow(TLObject element) {
		if (findRowModel(element) != null) {
			return element;
		}
		TLObject object = baseObject(element);
		TLObject row = findRow(object);
		if (row != null) {
			return row;
		}
		return _level.buffer(object);
	}

	/**
	 * Whether the given lists hold the same rows in the same order.
	 */
	private static boolean sameRows(List<TLObject> rows, List<TLObject> other) {
		if (rows.size() != other.size()) {
			return false;
		}
		for (int n = 0, cnt = rows.size(); n < cnt; n++) {
			if (rows.get(n) != other.get(n)) {
				return false;
			}
		}
		return true;
	}

	/**
	 * The objects the editing buffer of the owner holds in the given attribute, without deleted ones
	 * and without the stored objects the user may not discover, which are no rows (see
	 * {@link RowSetBinding#updateMembership(TLObject, List)}), in the order the values of the
	 * attribute are displayed in.
	 *
	 * <p>
	 * A new object is never left out: it is a row of an editor of this form.
	 * </p>
	 */
	private List<TLObject> ownerValues(TLStructuredTypePart part) {
		List<TLObject> values = new ArrayList<>();
		for (Object entry : SearchExpression.asList(_observedOwner.tValue(part))) {
			if (entry instanceof TLObject value && value.tValid()) {
				TLObject stored = storedObject(value);
				if (stored == null || !CompositionEditing.visibleParts(stored).isEmpty()) {
					values.add(value);
				}
			}
		}
		if (part.isOrdered()) {
			return values;
		}
		List<TLObject> result = new ArrayList<>(values.size());
		for (Object value : ValueOrder.sorted(values, AttributeOptions.valueOrderFor(part))) {
			result.add((TLObject) value);
		}
		return result;
	}

	/**
	 * Tells the form about a changed value of a row, or of an object edited with the rows: a field
	 * of the form may be computed from it, or show its object with a label computed from it.
	 */
	private void announceToForm(TLObject object, TLStructuredTypePart part) {
		FormControl form = _owner.form();
		if (form != null) {
			form.notifyFieldChanged(object, part);
		}
	}

	private void fireValueWritten(TLObject buffer, TLStructuredTypePart part) {
		if (_unfollowRights != null && !_inputRights.isRechecking() && buffer != _observedOwner) {
			// The right the value is written with.
			_inputRights.checkBuffers(List.of(buffer), new ArrayList<>());
		}
		for (Listener listener : new ArrayList<>(_listeners)) {
			listener.onValueWritten(this, buffer, part);
		}
		// Whether a cell can be edited may depend on the values of the rows.
		inputsChanged();
	}

	/**
	 * Whether a cell of a row of this session shows the given attribute of the given row.
	 */
	@Override
	public boolean displays(TLObject object, TLStructuredTypePart part) {
		CompositionRowModel row = findRowModel(object);
		if (row == null) {
			return false;
		}
		for (BoundFieldModel cell : row.getColumnModels().values()) {
			if (cell instanceof AttributeFieldModel attributeCell && isCellOf(attributeCell, object, part)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isCellOf(AttributeFieldModel cell, TLObject object, TLStructuredTypePart part) {
		return cell.getObject() == object && cell.getPart().getDefinition() == part.getDefinition();
	}

	/**
	 * Releases the field models of the cells of the given row; cells displayed again get new ones.
	 */
	private static void disposeCells(CompositionRowModel row) {
		for (BoundFieldModel cell : row.getColumnModels().values()) {
			cell.dispose();
		}
		row.getColumnModels().clear();
	}

	/**
	 * Confirms a {@link #isNested() nested} session: writes the rows into the bound attribute of the
	 * owner, transfers the buffers of the rows into the level the owner is edited in, and ends the
	 * session.
	 *
	 * <p>
	 * A row that was not changed stands for itself: its buffer is dropped.
	 * </p>
	 */
	public void commit() {
		if (!isNested()) {
			throw new IllegalStateException("Only a nested session is committed, a session of a form is saved.");
		}
		if (_fieldModel == null) {
			return;
		}
		dropDeletedRows();
		if (isOwnerDeleted()) {
			// Nothing is left to take the rows.
			end();
			return;
		}
		List<TLObject> rows = new ArrayList<>();
		for (TLObject row : _fieldModel.getCurrentList()) {
			rows.add(isUnchanged(row) ? ((TLObjectOverlay) row).getBase() : row);
		}
		TLStructuredTypePart part = _binding.getBoundPart();
		Object value = part.isMultiple() ? rows : (rows.isEmpty() ? null : rows.get(0));
		// The values were changed in the session, committing transfers them.
		_owner.valueListenerDispatch().suspended(() -> {
			_level.commit(_owner.object(), part, value);
			return null;
		});
		end();
	}

	/**
	 * Whether the given row is the buffer of this session over an existing object that holds no
	 * change, which stands for the object it buffers. The buffer of a new row is the row.
	 */
	private boolean isUnchanged(TLObject row) {
		return row instanceof TLObjectOverlay overlay && _level.owns(overlay) && !EditLevel.isNew(overlay)
			&& overlay.getChangedParts().isEmpty();
	}

	// -- FormParticipant --

	/**
	 * Takes the rows whose objects were deleted elsewhere out of the row set, so that they are
	 * neither checked nor saved, and reports the input lost with them to the owner, once for all
	 * rows.
	 */
	@Override
	public void commitPendingInput() {
		dropDeletedRows();
	}

	/**
	 * Whether the object holding the rows was deleted, and the rows with it.
	 */
	private boolean isOwnerDeleted() {
		TLObject owner = _owner.object();
		return owner != null && !owner.tValid();
	}

	@Override
	public boolean holdsInput() {
		if (isDirty()) {
			return true;
		}
		for (CompositionRowModel row : _rowModels) {
			if (row.holdsInput()) {
				return true;
			}
		}
		for (TLObjectOverlay edited : _editedObjects) {
			if (isOwnEditedObject(edited) && edited.holdsInput()) {
				return true;
			}
		}
		return false;
	}

	private void dropDeletedRows() {
		if (_fieldModel == null) {
			return;
		}
		if (isOwnerDeleted()) {
			// The session ends without saving anything, there are no rows to go on with.
			if (holdsInput()) {
				_owner.inputLost();
			}
			return;
		}
		boolean inputLost = dropDeletedEditedObjects(_editedObjects);
		List<CompositionRowModel> deleted = deletedRows();
		if (!deleted.isEmpty()) {
			inputLost |= dropRows(deleted);
			membershipChanged(_fieldModel.getCurrentList());
		}
		inputLost |= dropDeletedParts(storedBuffers());
		if (inputLost) {
			_owner.inputLost();
		}
	}

	/**
	 * Drops the input in those of the given objects edited with the rows that were deleted.
	 *
	 * @return Whether there was input.
	 */
	private boolean dropDeletedEditedObjects(Collection<TLObjectOverlay> objects) {
		boolean result = false;
		for (TLObjectOverlay edited : objects) {
			if (isOwnEditedObject(edited) && !edited.tValid() && edited.holdsInput()) {
				edited.reset();
				result = true;
			}
		}
		return result;
	}

	/**
	 * Takes deleted parts out of the compositions of the given buffers. This is no change the
	 * listeners of the attributes react to.
	 *
	 * @see BufferSave#dropDeletedParts(List)
	 */
	private boolean dropDeletedParts(List<TLObject> buffers) {
		return _owner.valueListenerDispatch().suspended(() -> BufferSave.dropDeletedParts(buffers));
	}

	/**
	 * Drops the input in the objects edited with the given row and in the parts of the row that were
	 * deleted, and reports it to the owner.
	 */
	private void dropDeletedWith(TLObject row) {
		List<TLObjectOverlay> edited = new ArrayList<>();
		for (Map.Entry<TLObjectOverlay, TLObject> entry : _editedWith.entrySet()) {
			if (entry.getValue() == row) {
				edited.add(entry.getKey());
			}
		}
		if (dropDeletedEditedObjects(edited) | dropDeletedParts(withEditedObjects(row))) {
			_owner.inputLost();
		}
	}

	/** The rows whose objects were deleted. */
	private List<CompositionRowModel> deletedRows() {
		List<CompositionRowModel> result = new ArrayList<>();
		for (CompositionRowModel rowModel : _rowModels) {
			if (!rowModel.getRowObject().tValid()) {
				result.add(rowModel);
			}
		}
		return result;
	}

	/**
	 * Takes the given rows of deleted objects out of this session, together with the input in them.
	 * The caller announces the changed rows.
	 *
	 * @return Whether there was input.
	 */
	private boolean dropRows(List<CompositionRowModel> deleted) {
		boolean inputLost = false;
		for (CompositionRowModel rowModel : deleted) {
			// Adding a row is an input: a new row is lost with the object it was to be created in.
			inputLost |= rowModel.isNew() || rowModel.holdsInput();
			// Another table of the same attribute shares the buffer: the input is reported once.
			rowModel.getRowOverlay().reset();
		}
		_rowModels.removeAll(deleted);
		_fieldModel.dropRows(deleted.stream().map(CompositionRowModel::getRowObject).toList());
		for (CompositionRowModel rowModel : deleted) {
			dropRowModel(rowModel);
		}
		return inputLost;
	}

	@Override
	public boolean validate() {
		if (_fieldModel == null) {
			return true;
		}

		boolean valid = !_fieldModel.hasError();
		for (CompositionRowModel row : _rowModels) {
			for (BoundFieldModel colModel : row.getColumnModels().values()) {
				if (colModel.hasError()) {
					valid = false;
				}
			}
		}
		return valid;
	}

	/**
	 * The errors the rows show that make {@link #validate()} fail: the errors of the cells, each
	 * named by its row and its column, and an error of the row set as a whole - a violated
	 * constraint of the {@link RowSetBinding#getBoundPart() bound attribute} - named by that
	 * attribute.
	 *
	 * <p>
	 * A row is named by its label, a row without a label by its position in the row set.
	 * </p>
	 */
	@Override
	public List<ResKey> visibleErrors() {
		if (_fieldModel == null) {
			return List.of();
		}
		return errors(false);
	}

	/**
	 * The errors of the rows, as {@link #visibleErrors()}.
	 *
	 * @param attributes
	 *        Whether to add the errors of attributes of a row that no cell shows, see
	 *        {@link #attributeError(Object, TLObject, TLStructuredTypePart, ValidationResult)}.
	 */
	private List<ResKey> errors(boolean attributes) {
		List<ResKey> result = new ArrayList<>();
		ResKey rowSetError = _fieldModel.getError();
		if (rowSetError != null) {
			TLStructuredTypePart boundPart = _binding.getBoundPart();
			result.add(boundPart == null ? rowSetError
				: I18NConstants.ERROR_FORM_FIELD__LABEL_MESSAGE.fill(MetaLabelProvider.INSTANCE.getLabel(boundPart),
					rowSetError));
		}
		for (int n = 0, cnt = _rowModels.size(); n < cnt; n++) {
			CompositionRowModel rowModel = _rowModels.get(n);
			TLObject row = rowModel.getRowObject();
			Object rowLabel = null;
			for (Map.Entry<String, BoundFieldModel> cell : rowModel.getColumnModels().entrySet()) {
				ResKey error = cell.getValue().getError();
				if (error != null) {
					rowLabel = rowLabel != null ? rowLabel : rowLabel(row, n);
					result.add(I18NConstants.ERROR_FORM_CELL__ROW_COLUMN_MESSAGE.fill(rowLabel,
						columnLabel(cell.getKey()), error));
				}
			}
			if (attributes && _validationModel != null) {
				for (TLStructuredTypePart part : row.tType().getAllParts()) {
					ValidationResult validation = _validationModel.getValidation(row, part);
					if (validation.isValid() || showsError(rowModel, part)) {
						continue;
					}
					rowLabel = rowLabel != null ? rowLabel : rowLabel(row, n);
					result.add(attributeError(rowLabel, row, part, validation));
				}
			}
		}
		return result;
	}

	/**
	 * The error of an attribute that no cell shows, named by the object and the attribute. For an
	 * attribute the user may not read, it only tells that there is an error at the object.
	 */
	private static ResKey attributeError(Object objectLabel, TLObject object, TLStructuredTypePart part,
			ValidationResult validation) {
		if (!AttributeModeTracker.isReadable(object, part)) {
			return I18NConstants.ERROR_FORM_FIELD__LABEL_MESSAGE.fill(objectLabel,
				com.top_logic.util.model.I18NConstants.ERROR_HIDDEN_RULE_VIOLATED);
		}
		return I18NConstants.ERROR_FORM_CELL__ROW_COLUMN_MESSAGE.fill(objectLabel,
			MetaLabelProvider.INSTANCE.getLabel(part), validation.getErrors().get(0));
	}

	/**
	 * Whether a cell of the given row shows an error of the given attribute.
	 */
	private static boolean showsError(CompositionRowModel rowModel, TLStructuredTypePart part) {
		for (BoundFieldModel cell : rowModel.getColumnModels().values()) {
			if (cell instanceof AttributeFieldModel attributeCell && attributeCell.getObject() == rowModel.getRowObject()
				&& attributeCell.getPart() == part && attributeCell.getError() != null) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The name of a row in a message: its label, or its position for a row without a label.
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @param index
	 *        The index of the row in the row set, counted from 0.
	 */
	private static Object rowLabel(TLObject row, int index) {
		String label = MetaLabelProvider.INSTANCE.getLabel(row);
		if (label == null || label.isBlank()) {
			return I18NConstants.FORM_ROW__POSITION.fill(index + 1);
		}
		return label;
	}

	/**
	 * The label of the column with the given name, as its header shows it.
	 */
	private ResKey columnLabel(String columnName) {
		ResKey label = _columnLabels.get(columnName);
		return label != null ? label : ResKey.text(columnName);
	}

	/**
	 * Checks the write right of every change the save writes, the right to create every added row
	 * and the right to delete every removed row the save deletes.
	 *
	 * <p>
	 * The save writes the changes of the rows, of the objects edited with them, and of the buffers
	 * in their compositions, also of a buffer a confirmed dialog left there, see
	 * {@link BufferSave#checkApply(List)}.
	 * </p>
	 *
	 * <p>
	 * A row added to the rows of a persistent owner is created when the form is saved: the user
	 * needs the right to create an object of its type in the context of the owner and, for rows of
	 * an attribute of the owner, the right to write that attribute, and no approval rule may refuse
	 * it on the owner, see {@link StoreRights}. Rows of a transient owner become persistent together
	 * with it, where that creation is checked.
	 * </p>
	 *
	 * <p>
	 * A row removed from the rows of a persistent owner is deleted when the form is saved, if the
	 * binding {@link RowSetBinding.RemoveMode#DELETE deletes} removed rows: the user needs the right
	 * to delete it, and no approval rule may refuse it, see {@link StoreRights}.
	 * </p>
	 */
	@Override
	public void checkApplyState() {
		if (_fieldModel == null) {
			return;
		}
		editedBuffers().checkApply(storedBuffers());
		if (!_owner.isTransient()) {
			checkCreateRights(_fieldModel.getCurrentList());
			checkDeleteRights();
		} else if (!followsNewOwner()) {
			List<TLObject> rows = rowsStoredApart();
			checkNotReferringToOwner(rows);
			checkCreateRights(rows);
			checkDeleteRights();
		}
	}

	/**
	 * Whether the rows are the values of an attribute of an owner that is not stored yet: the owner
	 * takes them along when it becomes persistent.
	 *
	 * <p>
	 * The rows of a binding without {@link RowSetBinding#getBoundPart() bound attribute} are stored
	 * with the form also over such an owner, see {@link #rowsStoredApart()}.
	 * </p>
	 */
	private boolean followsNewOwner() {
		return _owner.isTransient() && _binding.getBoundPart() != null;
	}

	/**
	 * The current rows that an owner not stored yet does not take along, so that the save of the form
	 * stores them itself: the stored objects, and the new rows that neither the owner nor another
	 * object that is not stored holds.
	 */
	private List<TLObject> rowsStoredApart() {
		if (followsNewOwner()) {
			return List.of();
		}
		Set<TLObject> taken = objectsTakenAlong();
		List<TLObject> result = new ArrayList<>();
		for (CompositionRowModel rowModel : _rowModels) {
			if (isStoredApart(rowModel, taken)) {
				result.add(rowModel.getRowObject());
			}
		}
		return result;
	}

	private boolean isStoredApart(CompositionRowModel rowModel, Set<TLObject> taken) {
		TLObject object = baseObject(rowModel.getRowObject());
		if (!object.tTransient()) {
			return true;
		}
		if (!rowModel.isNew() || taken.contains(object)) {
			return false;
		}
		TLObject container = object.tContainer() == null ? null : baseObject(object.tContainer());
		if (container == null || !container.tTransient()) {
			return true;
		}
		// Part of another new row, or of an object that is not stored here.
		TLObject containerRow = taken.contains(container) ? null : findRow(container);
		return containerRow != null && isStoredApart(findRowModel(containerRow), taken);
	}

	/**
	 * The new objects that become persistent with the owner, the owner included: its parts at any
	 * depth, also the ones in the buffers of the rows that are among them.
	 *
	 * <p>
	 * A new row the owner only refers to is stored with the form; the owner then refers to the stored
	 * object, see {@link BufferSave#referToCreated(TLObject)}.
	 * </p>
	 */
	private Set<TLObject> objectsTakenAlong() {
		List<TLObject> buffers = new ArrayList<>();
		buffers.add(_owner.object());
		List<TLObject> rows = new ArrayList<>(_fieldModel.getCurrentList());
		while (true) {
			Set<TLObject> result = BufferSave.newParts(buffers);
			List<TLObject> held = rows.stream().filter(row -> result.contains(baseObject(row))).toList();
			if (held.isEmpty()) {
				return result;
			}
			buffers.addAll(held);
			rows.removeAll(held);
		}
	}

	/**
	 * Checks that none of the given rows, which are stored before the owner, refers to the owner that
	 * is not stored yet, or to an object stored with it: the row would create that object a second
	 * time.
	 */
	private void checkNotReferringToOwner(List<TLObject> rows) {
		Set<TLObject> taken = objectsTakenAlong();
		for (TLObject row : rows) {
			if (!Collections.disjoint(BufferSave.newObjects(List.of(row)), taken)) {
				throw new TopLogicException(
					com.top_logic.layout.view.I18NConstants.ERROR_ROW_REFERS_TO_NEW_OBJECT__ROW_OBJECT.fill(
						MetaLabelProvider.INSTANCE.getLabel(row), MetaLabelProvider.INSTANCE.getLabel(_owner.object())));
			}
		}
	}

	/**
	 * The buffers this session stores: the current rows and the objects edited with them that the
	 * session stores itself. Empty while the session is not {@link #isRunning() running}.
	 */
	@Override
	public List<TLObject> storedBuffers() {
		if (_fieldModel == null) {
			return List.of();
		}
		List<TLObject> result = new ArrayList<>(_fieldModel.getCurrentList());
		for (TLObjectOverlay edited : _editedObjects) {
			if (isOwnEditedObject(edited)) {
				result.add(edited);
			}
		}
		return result;
	}

	/**
	 * Checks the right to delete each removed row, for a binding that deletes removed rows.
	 *
	 * <p>
	 * A row that is a part of another removed row is deleted with that row and is not checked on
	 * its own: a delete checks the deleted object, not the parts deleted with it. A row moved into
	 * another composition is not deleted.
	 * </p>
	 */
	private void checkDeleteRights() {
		if (_binding.getRemoveMode() != RowSetBinding.RemoveMode.DELETE) {
			return;
		}
		BufferSave buffers = editedBuffers();
		for (TLObject removed : _removedObjects) {
			// A row deleted by someone else in the meantime is not deleted by the save.
			if (removed.tValid() && !isMoved(removed, buffers)
				&& !isPartOfRemoved(removed, buffers)) {
				StoreRights.checkDelete(removed);
			}
		}
	}

	/**
	 * Checks the right to create each new one of the given rows, for a session that
	 * {@link #ownsRows() owns its rows}.
	 *
	 * <p>
	 * A new object that a reference only refers to is not created in the owner: whoever creates it -
	 * the composition holding it, or the {@link BufferSave} for an object without container - checks
	 * that creation.
	 * </p>
	 */
	private void checkCreateRights(List<TLObject> rows) {
		if (!ownsRows()) {
			return;
		}
		Map<RowPlace, Set<TLClass>> checked = new HashMap<>();
		BufferSave buffers = editedBuffers();
		for (TLObject row : rows) {
			if (!EditLevel.isNew(row) || isMoved(baseObject(row), buffers)) {
				// The save checks the creation of a moved row where it is created.
				continue;
			}
			TLClass type = (TLClass) row.tType();
			for (RowPlace place : creationPlaces(row, buffers)) {
				if (checked.computeIfAbsent(place, x -> new HashSet<>()).add(type)) {
					StoreRights.checkCreate(type, place.container(), place.reference());
				}
			}
		}
	}

	/**
	 * The places the right to create the given new row is checked for before the save: the
	 * {@link #placesOf(TLObject) places} it is inserted into, or the composition a buffer holds it in,
	 * if it was put there by whoever added it, as a child of a tree is.
	 *
	 * <p>
	 * Empty for a row in an object that is itself created by the save, which checks it then.
	 * </p>
	 */
	private List<RowPlace> creationPlaces(TLObject row, BufferSave buffers) {
		List<RowPlace> places = placesOf(row);
		if (_binding.getBoundPart() == null && places.equals(List.of(RowPlace.NONE))) {
			BufferSave.Place held = buffers.place(baseObject(row));
			if (held != null) {
				return held.container().tTransient() ? List.of()
					: List.of(new RowPlace(held.container(), held.reference()));
			}
		}
		return places;
	}

	/**
	 * Checks that the current user may create the given new row in its {@link #placeOf(TLObject)
	 * place}.
	 */
	private void checkCreate(TLObject row) {
		for (RowPlace place : placesOf(row)) {
			StoreRights.checkCreate((TLClass) row.tType(), place.container(), place.reference());
		}
	}

	/**
	 * Why the current user may not create the given new row in its {@link #placeOf(TLObject) place},
	 * {@code null} if the user may.
	 */
	private ResKey rowCreateRefusal(TLObject row) {
		if (_owner.isTransient() && objectsTakenAlong().contains(baseObject(row))) {
			// Created together with the owner.
			return null;
		}
		BufferSave buffers = editedBuffers();
		if (isMoved(baseObject(row), buffers)) {
			// Created elsewhere, where the save checks it.
			return null;
		}
		for (RowPlace place : creationPlaces(row, buffers)) {
			ResKey refusal =
				StoreRights.createRefusal((TLClass) row.tType(), place.container(), place.reference());
			if (refusal != null) {
				return refusal;
			}
		}
		return null;
	}

	/**
	 * Whether the current user may create a row of the given type where a row added now is created,
	 * see {@link RowSetBinding#getRowPlace(TLObject)}.
	 */
	private boolean isCreateAllowed(TLClass type) {
		return createRefusal(type) == null;
	}

	/**
	 * Why no row of the given type can be created below the given object, {@code null} if one can, see
	 * {@link #createTypes(Collection, TLObject)}.
	 */
	public ResKey createRefusal(TLClass type, TLObject container) {
		return StoreRights.isHeldBelow(type, container) ? StoreRights.createBelowRefusal(type, container)
			: createRefusal(type);
	}

	/**
	 * Why the current user {@link #isCreateAllowed(TLClass) may not create} a row of the given type,
	 * {@code null} if the user may.
	 */
	private ResKey createRefusal(TLClass type) {
		RowPlace place = currentPlace();
		return place == null ? null : StoreRights.createRefusal(type, place.container(), place.reference());
	}

	/**
	 * Where a row added now is created, {@code null} while no row can be created, see
	 * {@link RowSetBinding#getRowPlace(TLObject)}.
	 */
	private RowPlace currentPlace() {
		return _binding.getRowPlace(_owner.base());
	}

	/**
	 * Where the given new row is created when it is stored: the place it was added at, or, in a session
	 * saving its rows one by one, the one it was put into since.
	 */
	private RowPlace placeOf(TLObject row) {
		RowPlace place = createdAt(baseObject(row));
		if (place != null) {
			return place;
		}
		RowPlace current = _binding.getBoundPart() == null ? null : currentPlace();
		return current == null ? RowPlace.NONE : current;
	}

	/**
	 * All references the save of the given new row inserts it into, the {@link #placeOf(TLObject) place}
	 * it is created in first.
	 */
	private List<RowPlace> placesOf(TLObject row) {
		List<Insertion> insertions = insertions(baseObject(row));
		return insertions.isEmpty() ? List.of(placeOf(row)) : insertions.stream().map(this::place).toList();
	}

	/**
	 * The place known for the given new object, {@code null} if it is created where the binding says.
	 */
	private RowPlace createdAt(TLObject newObject) {
		List<Insertion> insertions = insertions(newObject);
		return insertions.isEmpty() ? _places.get(newObject) : place(insertions.get(0));
	}

	private RowPlace place(Insertion insertion) {
		return new RowPlace(insertion.buffer().getBase(), insertion.reference());
	}

	/**
	 * Whether the save of a row stores that row only, not the other buffers of the session.
	 */
	private boolean savesRowsAlone() {
		return _owner.form() == null && !isNested();
	}

	/**
	 * Remembers which new rows the given write puts into a reference of another buffer or takes out of
	 * it: the save of the row does not store that buffer, but inserts the row into the reference, see
	 * {@link #insertStored(TLObject, TLObject, BufferSave, Map)}.
	 */
	private void recordInsertion(TLObjectOverlay buffer, TLStructuredTypePart part, Object oldValue,
			Object newValue) {
		if (!savesRowsAlone() || !(part instanceof TLReference reference)) {
			return;
		}
		Insertion insertion = new Insertion(buffer, reference);
		recordStored(insertion);
		for (TLObject taken : newRows(buffer, oldValue)) {
			_insertions.computeIfAbsent(taken, object -> new LinkedHashSet<>()).add(insertion);
		}
		for (TLObject put : newRows(buffer, newValue)) {
			Set<Insertion> insertions = _insertions.computeIfAbsent(put, object -> new LinkedHashSet<>());
			insertions.remove(insertion);
			insertions.add(insertion);
		}
	}

	/** Remembers what the value of the buffer derives from, see {@link #_storedBefore}. */
	private void recordStored(Insertion insertion) {
		TLReference reference = insertion.reference();
		TLObjectOverlay buffer = insertion.buffer();
		if (!reference.isMultiple()) {
			return;
		}
		if (!buffer.tValid() || !buffer.isChanged(reference)) {
			_storedBefore.remove(insertion);
		} else if (!_storedBefore.containsKey(insertion)) {
			_storedBefore.put(insertion, new ArrayList<>(SearchExpression.asList(buffer.getBaseValue(reference))));
		}
	}

	/**
	 * Remembers a value written while a new row is {@link #placeNewRow(TLObject, Runnable) put} into
	 * other buffers, or while {@link #writeWithNewRow(TLObject, Map, Runnable) code of the row} runs.
	 */
	private void recordWritten(TLObjectOverlay buffer, TLStructuredTypePart part, Object oldValue) {
		if (_writtenWithRow != null) {
			Map<TLStructuredTypePart, Object> before =
				_writtenWithRow.computeIfAbsent(buffer, x -> new LinkedHashMap<>());
			if (!before.containsKey(part)) {
				before.put(part, oldValue);
			}
		}
	}

	/**
	 * Puts a new row where it belongs with the given function, the insert function of a tree, say.
	 *
	 * <p>
	 * In a session saving its rows one by one, the function edits nothing but the new row: the save of
	 * the row enters it into the references it was put into, and stores every other value the function
	 * wrote into a buffer of the session, see {@link #changedWith(TLObject)}. A change of the other
	 * objects in one of these references - some are taken out, or stand in another order - is such a
	 * value as well, applied to the objects stored there when the row is saved. A row that could not be
	 * saved this way is taken out of the session again, with all these values.
	 * </p>
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @param insertion
	 *        Writes the row into other buffers.
	 * @throws TopLogicException
	 *         If the function fails, if a single-valued reference holds a stored value already, or if
	 *         the user may not create the row where the function has put it or write one of the other
	 *         values.
	 */
	public void placeNewRow(TLObject row, Runnable insertion) {
		try {
			if (savesRowsAlone()) {
				_writtenWithRow = new LinkedHashMap<>();
				try {
					insertion.run();
				} finally {
					recordChangesWith(baseObject(row), _writtenWithRow);
					_writtenWithRow = null;
				}
				checkInsertion(row);
				checkCreate(row);
				checkChangesWith(row);
			} else {
				insertion.run();
			}
			// The right to create the row where it is now.
			_inputRights.placed(baseObject(row));
			recordMembership();
		} catch (RuntimeException ex) {
			withdrawNewRow(row);
			throw ex;
		}
	}

	/**
	 * Checks that the current user may write the values {@link #changedWith(TLObject) stored} with the
	 * given new row.
	 */
	private void checkChangesWith(TLObject row) {
		List<TLObject> changes = changesWith(row);
		if (!changes.isEmpty()) {
			BufferSave check = new BufferSave();
			// The row may have received a part taken out of another object.
			check.add(List.of(row), null, null);
			check.add(changes, null, null);
			check.checkApply(changes);
		}
	}

	/**
	 * Runs code that is a part of the edit of the given new row after it was
	 * {@link #placeNewRow(TLObject, Runnable) put} into its place - its value listeners, say.
	 *
	 * <p>
	 * What the code changes in other buffers is stored with the row, like the values written when the row
	 * was put there, see {@link #changedWith(TLObject)}. If the user may not write one of these values, or
	 * someone else edits one of the objects, see {@link Listener#onChangedWithRow}, all values the code
	 * has written into other buffers are taken back; the row and its own values stay.
	 * </p>
	 *
	 * @param written
	 *        The attributes written already, with the values they had before.
	 */
	private void writeWithNewRow(TLObject row, Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written,
			Runnable code) {
		TLObject newObject = baseObject(row);
		List<ChangeWithRow> before = _changesWithRow.get(newObject);
		boolean accepted = false;
		_writtenWithRow = written;
		try {
			code.run();
			// The row and the objects edited with it are stored as they are.
			written.keySet().removeIf(buffer -> rowEditing(buffer) == row);
			accepted = written.isEmpty() || acceptChangesWith(row, written);
		} finally {
			_writtenWithRow = null;
			if (!accepted) {
				written.keySet().removeIf(buffer -> rowEditing(buffer) == row);
				if (before == null) {
					_changesWithRow.remove(newObject);
				} else {
					_changesWithRow.put(newObject, before);
				}
				takeBack(written);
			}
		}
	}

	private boolean acceptChangesWith(TLObject row,
			Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written) {
		recordChangesWith(baseObject(row), written);
		if (changedWith(row).isEmpty()) {
			return true;
		}
		checkChangesWith(row);
		boolean accepted = true;
		for (Listener listener : new ArrayList<>(_listeners)) {
			accepted &= listener.onChangedWithRow(this, row);
		}
		return accepted;
	}

	/** Gives the given attributes the values back they had before. */
	private void takeBack(Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written) {
		boolean before = _releasingRow;
		_releasingRow = true;
		try {
			_owner.valueListenerDispatch().suspended(() -> {
				written.forEach((buffer, values) -> values.forEach((part, value) -> {
					if (buffer.tValid() && !TLObjectOverlay.isChange(part, value, buffer.getBaseValue(part))) {
						buffer.revert(part);
					} else {
						buffer.tUpdate(part, value);
					}
				}));
				return null;
			});
		} finally {
			_releasingRow = before;
		}
	}

	/**
	 * Takes a new row out of the session as if it had not been added, with all values written with it.
	 */
	public void withdrawNewRow(TLObject row) {
		removeRow(row);
		releaseNewRow(row);
	}

	/**
	 * Adds the given written attributes to the values {@link #changedWith(TLObject) stored} with the given
	 * new object, or takes those out that read their stored value again.
	 */
	private void recordChangesWith(TLObject newObject,
			Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written) {
		Map<TLObjectOverlay, ChangeWithRow> result = new LinkedHashMap<>();
		for (ChangeWithRow change : _changesWithRow.getOrDefault(newObject, List.of())) {
			result.put(change.buffer(), change);
		}
		for (Map.Entry<TLObjectOverlay, Map<TLStructuredTypePart, Object>> entry : written.entrySet()) {
			TLObjectOverlay buffer = entry.getKey();
			if (buffer.getBase() == newObject) {
				continue;
			}
			ChangeWithRow change = changeWith(newObject, buffer, entry.getValue().keySet(), result.get(buffer));
			if (change.siblings().isEmpty() && change.changes().getChangedParts().isEmpty()) {
				result.remove(buffer);
			} else {
				result.put(buffer, change);
			}
		}
		if (result.isEmpty()) {
			_changesWithRow.remove(newObject);
		} else {
			_changesWithRow.put(newObject, new ArrayList<>(result.values()));
		}
	}

	/**
	 * The changes of the given buffer to store with the given new object.
	 *
	 * @param written
	 *        The attributes written now.
	 * @param before
	 *        The changes recorded before, {@code null} for none.
	 */
	private ChangeWithRow changeWith(TLObject newObject, TLObjectOverlay buffer, Set<TLStructuredTypePart> written,
			ChangeWithRow before) {
		TLObjectOverlay changes = TLObjectOverlay.newOverlay(buffer.getBase());
		List<SiblingChange> siblings = new ArrayList<>();
		Set<TLStructuredTypePart> replaced = new HashSet<>();
		written.forEach(part -> replaced.add(part.getDefinition()));
		if (before != null) {
			for (SiblingChange change : before.siblings()) {
				if (replaced.add(change.reference().getDefinition())) {
					siblings.add(change);
				}
			}
			for (TLStructuredTypePart part : before.changes().getChangedParts()) {
				if (!replaced.contains(part.getDefinition())) {
					changes.tUpdate(part, before.changes().tValue(part));
				}
			}
		}
		for (TLStructuredTypePart part : written) {
			if (part instanceof TLReference reference && reference.isMultiple()) {
				SiblingChange change = siblingChange(new Insertion(buffer, reference), newObject);
				if (change != null) {
					siblings.add(change);
				}
			} else if (buffer.isModified(part) && !holds(buffer, part, newObject)) {
				changes.tUpdate(part, buffer.tValue(part));
			}
		}
		return new ChangeWithRow(buffer, changes, siblings);
	}

	/**
	 * Whether the given attribute is a reference holding the given new object, which the save enters
	 * there. A single-valued one takes a row only while it is empty, see
	 * {@link #checkInsertion(TLObject)}.
	 */
	private boolean holds(TLObjectOverlay buffer, TLStructuredTypePart part, TLObject newObject) {
		return part instanceof TLReference reference && indexIn(new Insertion(buffer, reference), newObject) >= 0;
	}

	/**
	 * What the given multiple reference changes beside holding the given new object, {@code null} for
	 * nothing.
	 */
	private SiblingChange siblingChange(Insertion insertion, TLObject newObject) {
		TLReference reference = insertion.reference();
		List<Object> stored = _storedBefore.get(insertion);
		return SiblingChange.between(reference,
			stored != null ? stored : SearchExpression.asList(insertion.buffer().getBaseValue(reference)),
			siblings(insertion, newObject));
	}

	/** The objects the reference holds as it is edited, without the given new one. */
	private List<Object> siblings(Insertion insertion, TLObject newObject) {
		List<Object> result = bufferedObjects(insertion);
		result.removeIf(object -> object == newObject);
		return result;
	}

	/**
	 * The stored objects whose values the save of the given new row changes beside entering the row
	 * into them: those written when the row was {@link #placeNewRow(TLObject, Runnable) put} there, and
	 * those written by the code of the row since, see {@link Listener#onChangedWithRow}. Whoever edits the
	 * row needs their locks.
	 */
	public List<TLObject> changedWith(TLObject row) {
		return changesWith(row).stream().map(changes -> ((TLObjectOverlay) changes).getBase()).toList();
	}

	/**
	 * The buffers holding the {@link #changedWith(TLObject) values to store} with the given new row. An
	 * object deleted since the row was added has none.
	 */
	private List<TLObject> changesWith(TLObject row) {
		List<TLObject> result = new ArrayList<>();
		for (ChangeWithRow change : _changesWithRow.getOrDefault(baseObject(row), List.of())) {
			if (change.changes().tValid()) {
				change.applySiblings();
				result.add(change.changes());
			}
		}
		return result;
	}

	/**
	 * The errors of the values {@link #changedWith(TLObject) stored} with the given new row, which no
	 * cell of the row shows.
	 */
	private List<ResKey> errorsWith(TLObject row) {
		List<ResKey> result = new ArrayList<>();
		if (_validationModel == null) {
			return result;
		}
		for (ChangeWithRow change : _changesWithRow.getOrDefault(baseObject(row), List.of())) {
			if (!change.changes().tValid()) {
				continue;
			}
			for (TLStructuredTypePart part : change.changes().getChangedParts()) {
				TLStructuredTypePart own = change.buffer().getOwnPart(part);
				_validationModel.onValueChanged(change.buffer(), own);
				ValidationResult validation = _validationModel.getValidation(change.buffer(), own);
				if (!validation.isValid()) {
					result.add(attributeError(MetaLabelProvider.INSTANCE.getLabel(change.buffer()), change.buffer(), own,
						validation));
				}
			}
		}
		return result;
	}

	/**
	 * Lets the new objects of rows that the given write puts into another container follow it, so that
	 * they live as long as the object they are in, not the one they were created within.
	 */
	private void followPlaces(TLObjectOverlay buffer, TLStructuredTypePart part, Object oldValue, Object newValue) {
		if (!(part instanceof TLReference reference)) {
			return;
		}
		List<TLObject> before = newRows(buffer, oldValue);
		List<TLObject> after = newRows(buffer, newValue);
		if (savesRowsAlone()) {
			Set<TLObject> touched = Collections.newSetFromMap(new IdentityHashMap<>());
			touched.addAll(before);
			touched.addAll(after);
			for (TLObject newObject : touched) {
				followPlace(newObject, insertions(newObject).get(0).buffer());
			}
		} else if (reference.isComposite()) {
			followInto(buffer, before, after);
		}
	}

	private void followInto(TLObjectOverlay container, List<TLObject> before, List<TLObject> after) {
		for (TLObject newObject : after) {
			if (!before.contains(newObject)) {
				followPlace(newObject, container);
			}
		}
	}

	/**
	 * Lets the given new object of a row follow into the given container.
	 *
	 * <p>
	 * There, the rights in the container decide which values the user may enter. A value the user has
	 * entered before and may not enter there is taken back, and the user is told so.
	 * </p>
	 */
	private void followPlace(TLObject newObject, TLObject container) {
		TLObject current = newObject.tContainer();
		if (!(newObject instanceof TransientTLObjectImpl moved) || (current != null
			&& TLObjectOverlay.originalObject(current) == TLObjectOverlay.originalObject(container))) {
			return;
		}
		for (TLObject ancestor = container; ancestor != null; ancestor = ancestor.tContainer()) {
			if (TLObjectOverlay.originalObject(ancestor) == newObject) {
				// Put into one of its own parts, which the save refuses.
				return;
			}
		}
		if (!_createdWithin.containsKey(newObject)) {
			_createdWithin.put(newObject, current);
		}

		TLObject row = findRow(newObject);
		RightsRecheck rights = _owner.rights();
		Set<TLObject> rejected = Collections.newSetFromMap(new IdentityHashMap<>());
		if (_inputRights.enter(row, () -> moved.moveTo(container), rights.dropped(), rejected)) {
			inputDropped(row);
			dropRejected(rejected);
		}
		if (hasCellError(findRowModel(row))) {
			// An error in a cell that cannot be edited any longer could not be corrected.
			updateCellRights(row);
		}
		if (!_inputRights.isRechecking()) {
			rights.tellDropped();
		}
	}

	private static boolean hasCellError(CompositionRowModel row) {
		return row != null && row.getColumnModels().values().stream().anyMatch(BoundFieldModel::hasError);
	}

	/**
	 * The new objects of the rows in the given value of a reference of the given buffer, without the
	 * one of the buffer itself.
	 */
	private List<TLObject> newRows(TLObjectOverlay buffer, Object value) {
		List<TLObject> result = new ArrayList<>();
		for (Object element : SearchExpression.asList(value)) {
			if (element instanceof TLObject object && EditLevel.isNew(object)) {
				TLObject newObject = baseObject(object);
				if (newObject != buffer.getBase() && findRow(newObject) != null) {
					result.add(newObject);
				}
			}
		}
		return result;
	}

	/**
	 * The references of other buffers the given new object is in now, a composition first, which
	 * decides where the object is created. An object that was taken out of all of them stays in the one
	 * it was put into last.
	 */
	private List<Insertion> insertions(TLObject newObject) {
		Set<Insertion> recorded = _insertions.get(newObject);
		if (recorded == null) {
			return List.of();
		}
		List<Insertion> compositions = new ArrayList<>();
		List<Insertion> others = new ArrayList<>();
		Insertion last = null;
		for (Insertion insertion : recorded) {
			if (indexIn(insertion, newObject) >= 0) {
				(insertion.reference().isComposite() ? compositions : others).add(insertion);
			}
			last = insertion;
		}
		compositions.addAll(others);
		return compositions.isEmpty() ? List.of(last) : compositions;
	}

	/** The position of the given object in the reference as it is edited, {@code -1} for none. */
	private int indexIn(Insertion insertion, TLObject object) {
		return bufferedObjects(insertion).indexOf(object);
	}

	private List<Object> bufferedObjects(Insertion insertion) {
		List<Object> result = new ArrayList<>();
		if (!insertion.buffer().tValid() && !insertion.buffer().isChanged(insertion.reference())) {
			// The stored values of a deleted object cannot be read; they hold no new row.
			return result;
		}
		for (Object element : SearchExpression.asList(insertion.buffer().getFieldValue(insertion.reference()))) {
			result.add(element instanceof TLObject object ? baseObject(object) : element);
		}
		return result;
	}

	/**
	 * Whether the given attribute of the given buffer was written to put a new row into it, in a
	 * session saving its rows one by one: the write is a part of the edit of the new row, no input in
	 * the object holding it. So is every other value written {@link #placeNewRow(TLObject, Runnable)
	 * with} the row.
	 *
	 * @param buffer
	 *        A buffer of the session.
	 * @param part
	 *        The written attribute.
	 */
	public boolean placesNewRow(TLObject buffer, TLStructuredTypePart part) {
		if (_writtenWithRow != null || _releasingRow) {
			return true;
		}
		if (_inputRights.isRechecking() && _changesWithRow.values().stream().flatMap(List::stream)
			.anyMatch(change -> change.buffer() == buffer)) {
			// The value is taken back, because the user may not write it any longer.
			return true;
		}
		return part instanceof TLReference reference && buffer instanceof TLObjectOverlay overlay
			&& _insertions.values().stream().anyMatch(set -> set.contains(new Insertion(overlay, reference)));
	}

	/**
	 * Whether the object the given new row is to be created in was deleted, so that the row cannot be
	 * saved any more.
	 */
	public boolean isPlaceDeleted(TLObject row) {
		return EditLevel.isNew(row) && placesOf(row).stream().map(RowPlace::container)
			.anyMatch(container -> container != null && !container.tValid());
	}

	/**
	 * Takes a new row that was {@link #saveRow(TLObject, WithCommitMessage) saved} or given up out of the
	 * buffers of the objects it was put into: these read the stored values again, so that saving one of
	 * them later neither creates the row once more nor writes an outdated list. The values written with
	 * the row are taken back as well, except where the user has entered another one since.
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 */
	public void releaseNewRow(TLObject row) {
		TLObject newObject = baseObject(row);
		boolean before = _releasingRow;
		_releasingRow = true;
		try {
			releaseChangesWith(newObject);
			releaseInsertions(newObject);
		} finally {
			_releasingRow = before;
		}
	}

	private void releaseChangesWith(TLObject newObject) {
		List<ChangeWithRow> changes = _changesWithRow.remove(newObject);
		if (changes == null) {
			return;
		}
		for (ChangeWithRow change : changes) {
			TLObjectOverlay buffer = change.buffer();
			if (!buffer.tValid()) {
				buffer.reset();
				continue;
			}
			for (SiblingChange sibling : change.siblings()) {
				if (siblings(new Insertion(buffer, sibling.reference()), newObject).equals(sibling.after())) {
					buffer.revert(sibling.reference());
				}
			}
			for (TLStructuredTypePart part : change.changes().getChangedParts()) {
				TLStructuredTypePart own = buffer.getOwnPart(part);
				if (!TLObjectOverlay.isChange(own, buffer.tValue(own), change.changes().tValue(own))) {
					buffer.revert(own);
				}
			}
		}
	}

	private void releaseInsertions(TLObject newObject) {
		Set<Insertion> insertions = _insertions.get(newObject);
		if (insertions == null) {
			return;
		}
		for (Insertion insertion : List.copyOf(insertions)) {
			TLObjectOverlay buffer = insertion.buffer();
			if (buffer.tValid()) {
				buffer.revert(insertion.reference());
			} else {
				buffer.reset();
			}
		}
		_insertions.remove(newObject);
	}

	/**
	 * Whether this session inserts the row created at the given place into its reference: a binding
	 * with a bound attribute writes its rows itself, see
	 * {@link RowSetBinding#updateMembership(TLObject, List)}.
	 */
	private boolean insertsAt(RowPlace place) {
		return place.container() != null && _binding.getBoundPart() == null;
	}

	/**
	 * Whether the given place takes a further row.
	 *
	 * <p>
	 * An object that was deleted takes none, neither does one that is not stored yet, unless the form
	 * edits it. A single-valued reference takes a row only while it holds no value: adding a row never
	 * replaces an object. A value the save deletes does not count.
	 * </p>
	 */
	private boolean takesRow(RowPlace place) {
		if (!insertsAt(place)) {
			return true;
		}
		TLObject container = place.container();
		if (!container.tValid() || isRemoved(container)) {
			return false;
		}
		TLObject buffer = formBuffer(container);
		if (buffer == null && container.tTransient()) {
			return false;
		}
		TLReference reference = place.reference();
		if (reference.isMultiple()) {
			return true;
		}
		Object value = (buffer == null ? container : buffer).tValue(reference);
		if (value instanceof TLObject held
			&& !(_binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE && isRemoved(held))) {
			return false;
		}
		return currentRows().stream().noneMatch(row -> EditLevel.isNew(row) && place.equals(placeOf(row)));
	}

	/**
	 * The buffer the form edits the given object in, {@code null} for an object the form does not edit
	 * and for a session without form, which saves each row on its own.
	 */
	private TLObject formBuffer(TLObject object) {
		if (_owner.form() == null) {
			return null;
		}
		if (object == _owner.base()) {
			return _owner.object();
		}
		TLObject buffer = _validationModel == null ? null : _validationModel.getExistingOverlay(object);
		return buffer == object ? null : buffer;
	}

	/**
	 * Inserts the given new row into the buffer of the object it is created in, if the form edits that
	 * object: the save of the form writes the reference from the buffer, and the constraints of the
	 * reference see the row.
	 */
	private void insertIntoBuffer(TLObject row) {
		RowPlace place = placeOf(row);
		if (!insertsAt(place) || formBuffer(place.container()) == null) {
			return;
		}
		TLObject buffer = editObject(place.container());
		TLReference reference = place.reference();
		if (reference.isMultiple()) {
			Object value = buffer.tValue(reference);
			Collection<Object> values = value instanceof Set<?> ? new LinkedHashSet<>() : new ArrayList<>();
			values.addAll(SearchExpression.asList(value));
			int source = reference.isOrdered() ? indexOfSource(values, baseObject(row)) : -1;
			if (source >= 0 && values instanceof List<Object> list) {
				list.add(source + 1, row);
			} else {
				values.add(row);
			}
			buffer.tUpdate(reference, values);
		} else {
			buffer.tUpdate(reference, row);
		}
	}

	/**
	 * The position of the object the given new object is a {@link #_copySources copy} of in the given
	 * values, {@code -1} for none.
	 */
	private int indexOfSource(Collection<?> values, TLObject newObject) {
		TLObject source = _copySources.get(newObject);
		if (source != null) {
			int index = 0;
			for (Object value : values) {
				if (value instanceof TLObject object && baseObject(object).equals(source)) {
					return index;
				}
				index++;
			}
		}
		return -1;
	}

	/**
	 * Whether a copy of the given object created at the given place stands directly after the object:
	 * the place is an ordered reference holding it.
	 */
	private boolean isCopiedBeside(RowPlace place, TLObject source) {
		if (!insertsAt(place) || !place.reference().isMultiple() || !place.reference().isOrdered()) {
			return false;
		}
		TLObject buffer = formBuffer(place.container());
		if (buffer == null && place.equals(_places.get(source))) {
			return true;
		}
		for (Object value : SearchExpression
			.asList((buffer == null ? place.container() : buffer).tValue(place.reference()))) {
			if (value instanceof TLObject object && baseObject(object).equals(source)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Remembers where the given new row stands in the ordered reference it is created in, see
	 * {@link #_placeOrders}: a copy directly after its source, any other row at the end.
	 */
	private void recordOrder(RowPlace place, TLObject newObject) {
		if (!place.reference().isMultiple() || !place.reference().isOrdered()
			|| formBuffer(place.container()) != null) {
			return;
		}
		List<TLObject> order = _placeOrders.computeIfAbsent(place, x -> new ArrayList<>());
		int next = 0;
		for (Object value : SearchExpression.asList(place.container().tValue(place.reference()))) {
			if (value instanceof TLObject stored) {
				int index = order.indexOf(stored);
				if (index < 0) {
					// Added by others: behind the new rows following the object before it.
					while (next < order.size() && _places.containsKey(order.get(next))) {
						next++;
					}
					index = next;
					order.add(index, stored);
				}
				next = index + 1;
			}
		}
		int source = indexOfSource(order, newObject);
		order.add(source < 0 ? order.size() : source + 1, newObject);
	}

	/**
	 * Takes the new rows out of the buffers of the objects they are created in, if this session ends
	 * while the form goes on editing these: no table shows the rows any more, so the form must not
	 * create them.
	 */
	private void dropInsertedRows() {
		if (_fieldModel == null || _places.isEmpty() || _validationModel == null
			|| _validationModel != _owner.validationModel()) {
			return;
		}
		BufferSave buffers = editedBuffers();
		Set<TLObject> inserted = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject row : _fieldModel.getCurrentList()) {
			if (_places.containsKey(baseObject(row)) && !isMoved(baseObject(row), buffers)) {
				inserted.add(row);
				inserted.add(baseObject(row));
			}
		}
		dropFromBuffers(inserted);
	}

	/**
	 * Inserts the object the given new row was stored as into the references it was created in or put
	 * into, unless the save writes the reference from a buffer, or has moved the row into another
	 * composition.
	 *
	 * <p>
	 * Only the object is inserted: a value others have added to the reference meanwhile stays. In an
	 * ordered reference, a row put between others by the edit is inserted there, a copy placed directly
	 * after its source is inserted after it, any other row at the end.
	 * </p>
	 *
	 * @param save
	 *        The save that stored the row.
	 * @param saved
	 *        The stored objects of the new objects saved so far.
	 * @throws TopLogicException
	 *         If a reference is single-valued and has got a value since the row was added.
	 */
	private void insertStored(TLObject row, TLObject stored, BufferSave save, Map<TLObject, TLObject> saved) {
		TLObject newObject = baseObject(row);
		List<Insertion> insertions = insertions(newObject);
		if (insertions.isEmpty()) {
			RowPlace place = placeOf(row);
			List<?> order = _copySources.containsKey(newObject) ? _placeOrders.getOrDefault(place, List.of())
				: List.of();
			insertStored(row, stored, save, saved, place, order);
		}
		for (Insertion insertion : insertions) {
			insertStored(row, stored, save, saved, place(insertion), bufferedObjects(insertion));
		}
	}

	private void insertStored(TLObject row, TLObject stored, BufferSave save, Map<TLObject, TLObject> saved,
			RowPlace place, List<?> order) {
		if (!insertsAt(place) || isMoved(baseObject(row), save)) {
			return;
		}
		TLObject container = place.container();
		TLReference reference = place.reference();
		TLObject buffer = formBuffer(container);
		if (buffer != null && SearchExpression.asList(buffer.tValue(reference)).contains(row)) {
			return;
		}
		List<?> values = SearchExpression.asList(container.tValue(reference));
		if (values.contains(stored)) {
			return;
		}
		if (reference.isMultiple()) {
			int index = reference.isOrdered() ? insertIndex(values, order, baseObject(row), saved) : -1;
			if (index < 0) {
				container.tAdd(reference, stored);
			} else {
				List<Object> inserted = new ArrayList<>(values);
				inserted.add(index, stored);
				container.tUpdate(reference, inserted);
			}
		} else {
			checkEmpty(place);
			container.tUpdate(reference, stored);
		}
	}

	/**
	 * Checks that the single-valued reference of the given place holds no stored value: adding a row
	 * never replaces an object.
	 */
	private static void checkEmpty(RowPlace place) {
		TLObject container = place.container();
		TLReference reference = place.reference();
		if (!SearchExpression.asList(container.tValue(reference)).isEmpty()) {
			throw new TopLogicException(com.top_logic.layout.view.I18NConstants.ERROR_ROW_REFERENCE_HAS_VALUE__REFERENCE_CONTAINER
				.fill(TLModelI18N.getI18NKey(reference), MetaLabelProvider.INSTANCE.getLabel(container)));
		}
	}

	/**
	 * Checks that the references of other buffers the given new row was put into take it when the row
	 * is saved on its own; in a form, whose save writes the buffers, they always do.
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @throws TopLogicException
	 *         If a reference is single-valued and holds a stored value.
	 */
	private void checkInsertion(TLObject row) {
		for (Insertion insertion : insertions(baseObject(row))) {
			if (!insertion.reference().isMultiple()) {
				checkEmpty(place(insertion));
			}
		}
	}

	/**
	 * Where a new object is inserted into the stored values of an ordered reference, so that it stands
	 * where the edit shows it: after the nearest object before it that is still stored there, or before
	 * the nearest one after it.
	 *
	 * @param values
	 *        The stored values.
	 * @param order
	 *        The values as they are edited.
	 * @param saved
	 *        The stored objects of the new objects saved so far.
	 * @return {@code -1} for the end: the edit shows the object last, unless as a copy beside its source,
	 *         or without any stored value beside it.
	 */
	private int insertIndex(List<?> values, List<?> order, TLObject newObject, Map<TLObject, TLObject> saved) {
		int position = order.indexOf(newObject);
		if (position < 0 || (position == order.size() - 1 && !followsSource(order, position))) {
			return -1;
		}
		List<Object> storedOrder = new ArrayList<>();
		for (Object object : order) {
			storedOrder.add(object instanceof TLObject created && saved.containsKey(created) ? saved.get(created) : object);
		}
		return SiblingChange.position(values, storedOrder, position);
	}

	/**
	 * Whether the object at the given position is a copy that nothing but other copies separates from
	 * its source.
	 */
	private boolean followsSource(List<?> order, int position) {
		TLObject source = _copySources.get(order.get(position));
		if (source == null) {
			return false;
		}
		for (int n = position - 1; n >= 0; n--) {
			Object before = order.get(n);
			if (before.equals(source)) {
				return true;
			}
			if (!_copySources.containsKey(before)) {
				return false;
			}
		}
		return false;
	}

	/**
	 * Whether the binding creates rows that belong to no attribute of the owner. A binding offering no
	 * types of its own leaves it to the {@link RowCreation} which object holds a new row.
	 */
	private boolean createsApart() {
		return _binding.getBoundPart() == null && !_binding.getCreateTypes().isEmpty();
	}

	/**
	 * The ones of the given types the current user may choose for a new row.
	 *
	 * <p>
	 * In a persistent container, the user must be allowed to create the type there, as the save
	 * checks it. The rows of a transient container become persistent together with it, where that
	 * creation is checked; until then, a type is offered when its creation is offered to the user
	 * at all.
	 * </p>
	 */
	private List<TLClass> offeredTypes(Collection<TLClass> candidates, RowPlace place) {
		TLObject container = place.container();
		if (insertsAt(place)) {
			// The type of the container may narrow the type of the reference.
			candidates = candidates.stream()
				.filter(type -> TLModelUtil.isCompatibleType(place.reference().getType(), type)).toList();
		}
		if (container == null ? _owner.isTransient() && !createsApart() : container.tTransient()) {
			return candidates.stream()
				.filter(type -> ModelAccessPolicy.isOffered(SimpleBoundCommandGroup.CREATE, type)).toList();
		}
		if (container == null) {
			return candidates.stream().filter(this::isCreateAllowed).toList();
		}
		return ModelAccessPolicy.creatableTypes(container, place.reference(), candidates, null);
	}

	/**
	 * Transfers the rows of a transient owner to the owner.
	 *
	 * <p>
	 * The rows of a persistent owner are already stored by {@link #persist(Transaction)}.
	 * </p>
	 */
	@Override
	public void applyState() {
		if (_fieldModel == null || !_owner.isTransient()) {
			return;
		}
		// A transient owner keeps transient row objects: the buffers of the rows are transferred
		// into them, and the current row list is written into the editing buffer of the owner, so
		// applying it transfers the rows to the owner. The whole transient tree becomes persistent
		// in one piece when the owner is made persistent (e.g. by a create dialog's or a new-entry
		// form's submit chain).
		// What the owner does not take along is stored here.
		List<TLObject> apart = rowsStoredApart();
		storeApart(apart);
		List<TLObject> along = new ArrayList<>(_fieldModel.getCurrentList());
		along.removeAll(apart);
		@SuppressWarnings("unchecked")
		List<TLObject> rows = (List<TLObject>) EditLevel.applyToNewObjects(along);
		List<TLObject> bases = new ArrayList<>();
		for (TLObject row : rows) {
			if (row instanceof TLObjectOverlay overlay) {
				// The overlay of a stored row of a transient owner.
				overlay.apply();
				bases.add(overlay.getBase());
			} else {
				bases.add(row);
			}
		}
		publishMembership(bases);
		for (TLObjectOverlay edited : _editedObjects) {
			if (isOwnEditedObject(edited)) {
				_owner.form().storeAlong(edited);
			} else {
				// The editing buffer of the owner holds the new rows as the transient objects the
				// owner takes along.
				for (TLStructuredTypePart part : edited.getChangedParts()) {
					Object value = edited.tValue(part);
					Object applied = EditLevel.applyToNewObjects(value);
					if (applied != value) {
						edited.tUpdate(part, applied);
					}
				}
			}
		}
	}

	/**
	 * Announces the rows and the objects edited with them, which {@link #persist(Transaction)}
	 * stores.
	 *
	 * <p>
	 * The editing buffer of the owner gets the rows as the session holds them, with the rows
	 * adopted since the last change of the membership: the save of the form writes them.
	 * </p>
	 *
	 * <p>
	 * The rows a new owner takes along are stored together with it. Only what {@link #applyState()}
	 * stores itself is announced: the other rows and the stored objects edited with the rows.
	 * </p>
	 */
	@Override
	public void announceBuffers(BufferSave save) {
		if (_fieldModel == null) {
			return;
		}
		if (_owner.isTransient()) {
			List<TLObject> rows = rowsStoredApart();
			for (TLObject row : rows) {
				announcePlace(save, row);
			}
			save.add(buffersStoredApart(rows), null, null);
			return;
		}
		publishMembership(_fieldModel.getCurrentList());
		for (TLObject row : _fieldModel.getCurrentList()) {
			announcePlace(save, row);
		}
		save.add(storedBuffers(), createContext(), createReference());
	}

	/**
	 * Lets the save create the given row in its {@link #placeOf(TLObject) place}, if it is a new one
	 * this session inserts there.
	 */
	private void announcePlace(BufferSave save, TLObject row) {
		if (!EditLevel.isNew(row)) {
			return;
		}
		RowPlace place = placeOf(row);
		if (insertsAt(place) && !isMoved(baseObject(row), editedBuffers())) {
			save.add(List.of(row), place.container(), place.reference());
		}
	}

	/**
	 * The object the save creates new rows in, {@code null} for a session that does not
	 * {@link #ownsRows() own its rows}.
	 */
	private TLObject createContext() {
		return ownsRows() ? _owner.base() : null;
	}

	/**
	 * The reference of the {@link #createContext()} the save creates new rows in, {@code null} for
	 * none.
	 */
	private TLReference createReference() {
		return ownsRows() && _binding.getBoundPart() instanceof TLReference reference ? reference : null;
	}

	/**
	 * Stores the given {@link #rowsStoredApart() rows}, the objects edited with them, and the removal of
	 * stored rows, while the owner is not stored yet.
	 */
	private void storeApart(List<TLObject> rows) {
		if (followsNewOwner() || !isDirty()) {
			return;
		}
		List<TLObject> originals =
			_originalPersistentObjects.stream().filter(original -> !original.tTransient()).toList();
		if (rows.isEmpty() && originals.isEmpty()) {
			return;
		}
		List<TLObject> buffers = buffersStoredApart(rows);
		_owner.form().storeAlong(_owner.base(), tx -> storeRows(tx, rows, buffers, null, originals));
	}

	/**
	 * The buffers {@link #applyState()} stores while the owner is not stored yet: the given
	 * {@link #rowsStoredApart() rows}, followed by the stored objects edited with them. Empty for a
	 * session without changes, which stores nothing.
	 */
	private List<TLObject> buffersStoredApart(List<TLObject> rows) {
		if (!isDirty()) {
			return List.of();
		}
		List<TLObject> result = new ArrayList<>(rows);
		for (TLObjectOverlay edited : _editedObjects) {
			if (isOwnEditedObject(edited) && edited.isDirty() && !edited.getBase().tTransient()) {
				result.add(edited);
			}
		}
		return result;
	}

	@Override
	public void persist(Transaction tx) {
		if (_fieldModel == null) {
			return;
		}
		if (_owner.isTransient()) {
			// The rows of a transient owner are transferred to the owner by applyState() and become
			// persistent together with it; the ones it does not take along are stored there as well.
			return;
		}

		storeRows(tx, _fieldModel.getCurrentList(), storedBuffers(), createContext(), _originalPersistentObjects);
	}

	/**
	 * Stores rows of this session through the save of the form, and applies the remove semantics of the
	 * binding.
	 *
	 * @param currentList
	 *        The rows to store.
	 * @param buffers
	 *        The buffers to store: the rows, followed by the objects edited with them.
	 * @param context
	 *        The object new rows are created in, {@code null} for none.
	 * @param originals
	 *        The stored rows before the edit.
	 */
	private void storeRows(Transaction tx, List<TLObject> currentList, List<TLObject> buffers, TLObject context,
			List<TLObject> originals) {
		// Store the buffers of the rows - changed rows, new rows, and the changes within their
		// compositions - and build the persisted row list. The save of the form stores the editing
		// buffer of the owner through the same BufferSave, which writes the new rows it holds as the
		// objects created here.
		List<TLObject> persistedList = formSave().store(buffers, context, createReference())
			.subList(0, currentList.size());

		// The rows are saved when the outermost transaction is committed.
		Map<TLObject, TLObject> saved = new IdentityHashMap<>();
		for (int n = 0; n < currentList.size(); n++) {
			TLObject row = currentList.get(n);
			if (EditLevel.isNew(row)) {
				saved.put(baseObject(row), persistedList.get(n));
			}
		}
		tx.afterCommit(changes -> _savedObjects.putAll(saved));

		// Apply the binding's remove semantics to orphaned objects, when they no longer hold parts
		// that the save moves elsewhere.
		TLObject owner = _owner.object();
		BufferSave save = formSave();
		List<TLObject> removable = originals.stream().filter(original -> !isMoved(original, save)).toList();
		save.whenStored(() -> {
			_binding.commit(owner, persistedList, removable);

			// A deleted row makes room for a new one in a single-valued reference.
			for (int n = 0; n < currentList.size(); n++) {
				TLObject row = currentList.get(n);
				if (EditLevel.isNew(row)) {
					insertStored(row, persistedList.get(n), save, saved);
				}
			}
		});
	}

	/**
	 * The {@link BufferSave} of the save of the form this session takes part in.
	 */
	private BufferSave formSave() {
		FormControl form = _owner.form();
		BufferSave save = form == null ? null : form.bufferSave();
		if (save == null) {
			throw new IllegalStateException("The rows of a form are stored by the save of the form.");
		}
		return save;
	}

	/**
	 * The persistent object the given new object of a row was stored as when the form was saved
	 * last. A row is saved when the outermost transaction storing it is committed.
	 *
	 * <p>
	 * A display keyed by the new objects of the rows takes up the stored objects with it - the
	 * selected new row stays selected after the save. The answer is kept after the session
	 * {@link #end() ended}, until it is {@link #start() started} again.
	 * </p>
	 *
	 * @param newObject
	 *        The new object of a row of this session, or its buffer.
	 * @return The persistent object, {@code null} if the object was not stored as a row by the last
	 *         save.
	 */
	public TLObject savedObject(TLObject newObject) {
		TLObject base = newObject instanceof TLObjectOverlay overlay ? overlay.getBase() : newObject;
		return _savedObjects.get(base);
	}

	/**
	 * Shows the rows as they are stored now, if the session holds no change of its own.
	 *
	 * <p>
	 * Another edit session - the form of a dialog over the same object, say - stored a change of
	 * the rows. A session without changes shows the stored rows: it lets go of the value it wrote
	 * into the editing buffer of the owner, so that the save of the form writes the stored rows,
	 * and the other editors of the attribute show them as well, see {@link #followOwnerRows()}. A
	 * session with changes keeps its rows, which the next save writes. Rows whose objects were
	 * deleted leave the session in either case, and the input lost with them is reported to the
	 * owner.
	 * </p>
	 */
	@Override
	public void onObjectChanged() {
		TLStructuredTypePart part = _binding.getBoundPart();
		if (_fieldModel == null || _observedOwner == null || part == null || isOwnerDeleted()) {
			return;
		}
		dropDeletedRows();
		if (isDirty()) {
			return;
		}
		boolean before = _publishing;
		_publishing = true;
		try {
			_observedOwner.revert(part);
		} finally {
			_publishing = before;
		}
		followStored();
	}

	/**
	 * Takes the rows the owner stores as the original rows of the session: rows of objects no
	 * longer stored are dropped, stored objects the user may discover become rows, without a change
	 * of the membership.
	 *
	 * <p>
	 * A row the user may no longer discover stays a row: what is shown of it follows the rights of
	 * the user, see {@link #recheckRights()}.
	 * </p>
	 */
	private void followStored() {
		TLObject base = _owner.base();
		List<?> storedAll = SearchExpression.asList(base.tValue(_binding.getBoundPart()));
		Set<TLObject> visible = Collections.newSetFromMap(new IdentityHashMap<>());
		visible.addAll(_binding.readRows(base));
		List<TLObject> rows = new ArrayList<>();
		List<CompositionRowModel> models = new ArrayList<>();
		List<TLObject> originals = new ArrayList<>();
		for (Object entry : storedAll) {
			if (!(entry instanceof TLObject object)) {
				continue;
			}
			TLObject row = findRow(object);
			CompositionRowModel model;
			if (row != null) {
				model = findRowModel(row);
			} else if (visible.contains(object)) {
				model = observeRow((TLObjectOverlay) _level.buffer(object));
			} else {
				continue;
			}
			rows.add(model.getRowObject());
			models.add(model);
			originals.add(object);
		}
		List<CompositionRowModel> dropped = new ArrayList<>(_rowModels);
		dropped.removeAll(models);
		if (dropped.isEmpty() && rows.equals(_fieldModel.getCurrentList())) {
			return;
		}
		_rowModels.clear();
		_rowModels.addAll(models);
		for (CompositionRowModel model : dropped) {
			if (storedObject(model.getRowObject()) == null) {
				recordRemoved(model.getRowObject());
			}
			dropRowModel(model);
		}
		_originalPersistentObjects = originals;
		_removedObjects.forEach(_level::undelete);
		_removedObjects.clear();
		_unpublished.clear();
		_fieldModel.resetOriginalRows(rows);
		dropNewObjects(dropped);
		rowsChanged();
	}

	@Override
	public void cancel() {
		// The rows are kept until the session ends, which releases what their cells hold.
		_fieldModel = null;
	}

	@Override
	public void revealAll() {
		if (_fieldModel != null) {
			_fieldModel.setRevealed(true);
		}
		for (CompositionRowModel row : _rowModels) {
			for (BoundFieldModel colModel : row.getColumnModels().values()) {
				colModel.setRevealed(true);
			}
		}
	}

	@Override
	public boolean isDirty() {
		if (_fieldModel == null) {
			return false;
		}
		if (_fieldModel.isDirty()) {
			return true;
		}
		for (TLObjectOverlay edited : _editedObjects) {
			if (isOwnEditedObject(edited) && edited.isDirty()) {
				return true;
			}
		}
		for (CompositionRowModel row : _rowModels) {
			if (row.holdsRejectedInput()) {
				return true;
			}
		}
		return false;
	}

	// -- Validation --

	/**
	 * Re-runs the checks of all attributes of the given row.
	 */
	private void revalidate(TLObject row) {
		for (TLStructuredTypePart part : row.tType().getAllParts()) {
			_validationModel.onValueChanged(row, part);
		}
	}

	/**
	 * Checks the rows and reveals what is wrong with them.
	 *
	 * <p>
	 * The rows are valid when no attribute of a row and no cell reports an error, and the row set
	 * as a whole satisfies the constraints of the bound attribute.
	 * </p>
	 *
	 * @return Whether the rows are valid.
	 *
	 * @see #checkErrors()
	 */
	public boolean checkValid() {
		return checkErrors().isEmpty();
	}

	/**
	 * Checks the rows, reveals what is wrong with them and tells what it is.
	 *
	 * <p>
	 * Lists the {@link #visibleErrors() errors the rows show} after revealing them, and the errors
	 * of attributes of a row that no cell shows, each named by its row and the attribute.
	 * </p>
	 *
	 * @return The errors, each naming where it is; empty if the rows are valid, see
	 *         {@link #checkValid()}.
	 */
	public List<ResKey> checkErrors() {
		if (_fieldModel == null) {
			return List.of();
		}
		if (isOwnerDeleted()) {
			// The rows can neither be corrected nor saved.
			return List.of();
		}
		dropDeletedRows();
		if (_validationModel != null) {
			for (TLObject row : _fieldModel.getCurrentList()) {
				revalidate(row);
			}
		}
		revealAll();
		return errors(true);
	}

	/**
	 * Checks the given row and reveals what is wrong with it.
	 *
	 * <p>
	 * Like {@link #checkErrors()} for a single row: the checks of all attributes of the row run
	 * again, and the cells of the row show their errors - also the errors of cells the user has not
	 * touched yet, e.g. an empty mandatory cell of a new row.
	 * </p>
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @return The errors the cells of the row show, each named by its column; empty if the row is
	 *         valid, is no row of the session (any more), its object was deleted, or the session is
	 *         not {@link #isRunning() running}.
	 */
	public List<ResKey> checkRowErrors(TLObject row) {
		if (_fieldModel == null) {
			return List.of();
		}
		CompositionRowModel rowModel = findRowModel(row);
		if (rowModel == null || !row.tValid()) {
			return List.of();
		}
		if (_validationModel != null) {
			revalidate(row);
		}
		List<ResKey> result = new ArrayList<>();
		for (Map.Entry<String, BoundFieldModel> cell : rowModel.getColumnModels().entrySet()) {
			BoundFieldModel cellModel = cell.getValue();
			cellModel.setRevealed(true);
			ResKey error = cellModel.getError();
			if (error != null) {
				result.add(I18NConstants.ERROR_FORM_FIELD__LABEL_MESSAGE.fill(columnLabel(cell.getKey()), error));
			}
		}
		return result;
	}

	/**
	 * Whether the given row holds changes that are not saved: a new row, or a row whose buffer -
	 * or a buffer of this session reachable from it through its compositions - changed a value, or a
	 * row with a cell holding an input that was rejected. Whether the changes can still be saved does
	 * not matter: an object changed may be deleted meanwhile, see
	 * {@link TLObjectOverlay#holdsInput()}.
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @return {@code false} for an object that is no row of this session.
	 */
	public boolean isRowDirty(TLObject row) {
		CompositionRowModel rowModel = findRowModel(row);
		if (rowModel == null) {
			return false;
		}
		if (rowModel.isNew() || rowModel.holdsInput()) {
			return true;
		}
		List<TLObject> buffers = new ArrayList<>();
		buffers.add(row);
		for (Map.Entry<TLObjectOverlay, TLObject> entry : _editedWith.entrySet()) {
			if (entry.getValue() == row) {
				buffers.add(entry.getKey());
			}
		}
		return BufferSave.reachedOverlays(buffers).stream().anyMatch(TLObjectOverlay::holdsInput);
	}

	/**
	 * Saves the given row on its own, in a transaction of its own: the values of its buffer, the
	 * changes within its compositions, and for a new row its creation.
	 *
	 * <p>
	 * This is for a session whose rows are saved one by one - those of a table editing its rows
	 * without a form, see
	 * {@link RowSetOwner#ofTable(Runnable, Runnable, Runnable, RightsRecheck, EditLocks)} -, so the row set itself
	 * is not written: a binding over a computed row set has no attribute to write it to. A new row is
	 * created and inserted, in the same transaction, where the binding said when the row was added,
	 * see {@link RowSetBinding#getRowPlace(TLObject)}, or into the references of other objects the row
	 * was put into, the composition of its parent in a tree, say. Of these objects, nothing is stored
	 * but the entry of the row and the values {@link #changedWith(TLObject) written with} it.
	 * </p>
	 *
	 * <p>
	 * The row is {@link #checkRowErrors(TLObject) checked} first, then the right to write its
	 * changes or to create it. A refusal stores nothing and leaves the buffers as they are, so the
	 * user can correct the row, and so does a commit that fails. The buffers are left as they are
	 * after the save as well, see {@link #releaseNewRow(TLObject)}; a display showing the stored values
	 * starts the session anew.
	 * </p>
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @param commitMessage
	 *        The configuration of the message annotated to the change, filled with the label the
	 *        object of the row has before the change, for a new row with the label its entered
	 *        values give it. {@code null} for the default message naming the row.
	 * @return The stored object of the row: the created object for a new row.
	 * @throws TopLogicException
	 *         If the row has errors, or the user may not write its changes or create it, or an
	 *         approval rule refuses one of these.
	 */
	public TLObject saveRow(TLObject row, WithCommitMessage commitMessage) throws TopLogicException {
		CompositionRowModel rowModel = findRowModel(row);
		if (rowModel == null) {
			throw new IllegalArgumentException("Not a row of this session: " + row);
		}
		dropDeletedWith(row);
		List<ResKey> errors = new ArrayList<>(checkRowErrors(row));
		errors.addAll(errorsWith(row));
		if (!errors.isEmpty()) {
			throw ValidationErrors.refusal(I18NConstants.ERROR_ROW_HAS_VALIDATION_ERRORS, errors);
		}
		TLObjectOverlay overlay = rowModel.getRowOverlay();
		if (rowModel.isNew()) {
			checkCreate(overlay);
		} else {
			overlay.checkApply();
		}
		List<TLObject> buffers = withEditedObjects(row);
		buffers.addAll(changesWith(row));
		BufferSave check = new BufferSave();
		check.add(buffers, null, null);
		check.checkApply(buffers.subList(1, buffers.size()));

		// Storing transfers the values, which is no change the listeners react to.
		TLObject stored = _owner.valueListenerDispatch().suspended(() -> {
			// The base object of a new row holds none of the entered values yet.
			TLObject named = rowModel.isNew() ? overlay : overlay.getBase();
			Transaction tx = PersistencyLayer.getKnowledgeBase().beginTransaction(
				ViewCommitMessage.forEdit(commitMessage, named));
			try {
				BufferSave save = new BufferSave();
				announcePlace(save, row);
				TLObject result = save.store(buffers, null, null).get(0);
				if (rowModel.isNew()) {
					insertStored(row, result, save, _savedObjects);
				}
				tx.afterCommit(changes -> _rowSaved = true);
				if (rowModel.isNew()) {
					// The row is saved when the outermost transaction is committed.
					TLObject newObject = baseObject(row);
					tx.afterCommit(changes -> _savedObjects.put(newObject, result));
				}
				tx.commit();
				return result;
			} finally {
				tx.rollback();
			}
		});
		return stored;
	}

	// -- Row Manipulation --

	/**
	 * The types the user may choose from for a new row, sorted by their labels.
	 *
	 * <p>
	 * These are the {@link RowSetBinding#getCreateTypes() create types} of the binding the current
	 * user may create in the owner of this session. Empty while the session's rows may not be
	 * changed, or when the binding offers no row creation.
	 * </p>
	 */
	public List<TLClass> createTypes() {
		return _binding.offersCreation() ? creatableTypes(_binding.getCreateTypes(), null) : List.of();
	}

	/**
	 * The ones of the given types the user may choose from for a new row below the given object, sorted
	 * by their labels.
	 *
	 * <p>
	 * Whoever adds the row puts it into the object, so it is not known yet which composition receives
	 * it. A type is offered when the current user may create it in one of the compositions of the object
	 * that can hold it, and a type that none can hold when the user may create it where a new row is
	 * created otherwise, see {@link RowSetBinding#getRowPlace(TLObject)}. The save checks the creation
	 * in the composition that has received the row.
	 * </p>
	 *
	 * <p>
	 * Empty while the session's rows may not be changed, while the row set takes no further row, see
	 * {@link RowSetBinding#acceptsNewRow(TLObject, List)}, and where the binding offers no new row, see
	 * {@link RowSetBinding#offersCreation()}.
	 * </p>
	 *
	 * @param candidates
	 *        Concrete types a new row could be created as.
	 * @param container
	 *        The object, or the buffer editing it, that gets the new row.
	 * @see #createTypes()
	 */
	public List<TLClass> createTypes(Collection<TLClass> candidates, TLObject container) {
		return _binding.offersCreation() ? creatableTypes(candidates, container) : List.of();
	}

	/**
	 * The ones of the given types the current user may create a new row of, sorted by their labels;
	 * empty while the session's rows may not be changed, while there is no
	 * {@link RowSetBinding#getRowPlace(TLObject) place} to create a row in, and while the row set
	 * takes no further row, see {@link RowSetBinding#acceptsNewRow(TLObject, List)}.
	 *
	 * @param container
	 *        The object getting the new row, see {@link #createTypes(Collection, TLObject)}, {@code null}
	 *        for a row created where the binding says.
	 */
	private List<TLClass> creatableTypes(Collection<TLClass> candidates, TLObject container) {
		if (!_editable || isOwnerDeleted() || !_binding.acceptsNewRow(_owner.object(), currentRows())) {
			return List.of();
		}
		RowPlace place = currentPlace();
		if (place == null || !takesRow(place)) {
			return List.of();
		}
		List<TLClass> result = new ArrayList<>();
		if (container == null) {
			result.addAll(offeredTypes(candidates, place));
		} else {
			for (TLClass type : candidates) {
				if (StoreRights.isHeldBelow(type, container)
					? StoreRights.createBelowRefusal(type, container) == null
					: !offeredTypes(List.of(type), place).isEmpty()) {
					result.add(type);
				}
			}
		}
		result.sort(LabelComparator.newCachingInstance(MetaLabelProvider.INSTANCE));
		return result;
	}

	/**
	 * Adds a new row of the only {@link #createTypes() type offered for new rows}, optionally
	 * initialized by the given function.
	 *
	 * @param initializer
	 *        Initializes attribute values of the created transient object before it is added to the
	 *        list, or {@code null} for an empty row.
	 * @return The buffer of the new row (an overlay over its transient object),
	 *         or {@code null} if the session is not running, its
	 *         rows may not be changed, or not exactly one type is offered for new rows.
	 * @see #addRow(TLClass, Consumer)
	 */
	public TLObject addRow(Consumer<TLObject> initializer) {
		List<TLClass> createTypes = createTypes();
		if (createTypes.size() != 1) {
			return null;
		}
		return addRow(createTypes.get(0), initializer);
	}

	/**
	 * Adds a new row of the given type to the row set, optionally initialized by the given function.
	 *
	 * <p>
	 * Creates a transient object of the given type and appends it to the current list. Publishes the
	 * membership change and notifies the listeners. The object is created within the container the
	 * binding names now, see {@link RowSetBinding#getRowPlace(TLObject)}, and is stored there, also
	 * when the binding names another one until then.
	 * </p>
	 *
	 * <p>
	 * Adding a row is an input in the row set: from then on, the {@link #fieldModel() field model of
	 * the row set} shows the errors of the constraints of the row set, e.g. a maximum number of rows,
	 * without waiting for the save, see {@link #removeRows(Collection)}.
	 * </p>
	 *
	 * @param type
	 *        The type of the new row, one of the {@link #createTypes() types offered for new rows}.
	 * @param initializer
	 *        Initializes attribute values of the created transient object before it is added to the
	 *        list, or {@code null} for an empty row.
	 * @return The buffer of the new row, an overlay over the created transient object (see
	 *         {@link EditLevel#create(TLClass, TLObject)}), or {@code null} if the session is not
	 *         running, its rows may not be changed, or the given type is not offered for new rows.
	 */
	public TLObject addRow(TLClass type, Consumer<TLObject> initializer) {
		if (_fieldModel == null || !createTypes().contains(type)) {
			return null;
		}
		RowPlace place = currentPlace();
		return createRow(type, newRowContainer(place), place, initializer);
	}

	/**
	 * The object a new row of the given place is created within, so that it navigates to its
	 * container (e.g. in an options expression) before it is stored.
	 *
	 * <p>
	 * A nested session creates the rows of its owner within the editing buffer of the owner. A row
	 * without a place is created without a container, as it is stored. A stored container is the buffer
	 * the form edits it in, or, in a session saving its rows one by one, a buffer of the session: what the
	 * code of the row writes into its container is not stored before the row, see
	 * {@link #changedWith(TLObject)}.
	 * </p>
	 */
	private TLObject newRowContainer(RowPlace place) {
		if (isNested() && _binding.getBoundPart() != null) {
			return _owner.object();
		}
		TLObject container = place.container();
		if (!insertsAt(place) || !container.tValid() || container.tTransient()) {
			return container;
		}
		TLObject buffer = savesRowsAlone() ? editObject(container) : formBuffer(container);
		return buffer == null ? container : buffer;
	}

	/**
	 * Whether this session copies rows: whether a row may be copied at all while it runs, see
	 * {@link #offersCopy(TLObject, TLObject, Collection)}.
	 *
	 * <p>
	 * This is the case for a running session whose rows may be changed and are created by the
	 * session (see {@link #ownsRows()}), of a row set that holds several rows, where the binding
	 * offers the copy, see {@link RowSetBinding#offersCopy()}. The rows of a binding that chooses
	 * them are not copied, nor is the value of a single-valued reference, which leaves no room for
	 * a copy.
	 * </p>
	 */
	public boolean copiesRows() {
		TLStructuredTypePart part = _binding.getBoundPart();
		return _fieldModel != null && _editable && ownsRows() && _binding.offersCopy()
			&& (part == null || part.isMultiple());
	}

	/**
	 * Whether rows are copied into the row set itself, see {@link #copyRow(TLObject)}: the session
	 * {@link #copiesRows() copies rows}, and the user may create a row of one of the
	 * {@link RowSetBinding#getCreateTypes() create types} of the binding.
	 */
	public boolean offersCopy() {
		return copiesRows() && !creatableTypes(_binding.getCreateTypes(), null).isEmpty();
	}

	/**
	 * Whether the user may copy the given row into the row set itself now, see
	 * {@link #copyRow(TLObject)}: a row of its type may be created among the
	 * {@link RowSetBinding#getCreateTypes() create types} of the binding, see
	 * {@link #offersCopy(TLObject, TLObject, Collection)}.
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in).
	 */
	public boolean offersCopy(TLObject rowObject) {
		return offersCopy(rowObject, null, _binding.getCreateTypes());
	}

	/**
	 * Whether the user may copy the given row now, where a new row of one of the given types is
	 * created.
	 *
	 * <p>
	 * This is the case for a row of a session that {@link #copiesRows() copies rows}, while the
	 * user may create a row of its type among the given ones. Whether the binding
	 * {@link RowSetBinding#offersCreation() offers} to add a new row does not matter: the copy is a
	 * command of its own. A row whose object is deleted is not copied.
	 * </p>
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in).
	 * @param container
	 *        The object getting the copy, {@code null} for a copy created where the binding says.
	 * @param candidates
	 *        Concrete types a new row could be created as where the copy goes, see
	 *        {@link #createTypes(Collection, TLObject)}.
	 */
	public boolean offersCopy(TLObject rowObject, TLObject container, Collection<TLClass> candidates) {
		if (!copiesRows() || rowObject == null || !rowObject.tValid() || indexOfRow(rowObject) < 0) {
			return false;
		}
		return rowObject.tType() instanceof TLClass type && creatableTypes(candidates, container).contains(type);
	}

	/**
	 * Adds a copy of the given row to the row set.
	 *
	 * <p>
	 * The copy is a new row like one the user adds, holding the values of the given row as it is
	 * edited now: its stored values with the changes entered, see {@link CopyOperation}. A part of
	 * the row - a value of one of its compositions - is copied as a separate object with its own
	 * parts, read through the buffer it is edited in, if any, and created as new object of the level
	 * of this session like a part added in the dialog of a composition, see
	 * {@link EditLevel#create(TLClass, TLObject)}; a reference to any other object points to the
	 * same object in the copy. The copy is created within the same object as a new row, see
	 * {@link #addRow(TLClass, Consumer)}, so that it is checked, stored with the form and dropped
	 * when the form is cancelled like any new row.
	 * </p>
	 *
	 * <p>
	 * In an {@link TLStructuredTypePart#isOrdered() ordered} reference holding the given row - the bound
	 * attribute, or the reference new rows are created in, see {@link RowSetBinding#getRowPlace(TLObject)}
	 * -, the copy is placed directly after the row, otherwise it is added at the end.
	 * </p>
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to copy.
	 * @return The buffer of the copy, {@code null} if the row is not {@link #offersCopy(TLObject)
	 *         copied}.
	 */
	public TLObject copyRow(TLObject rowObject) {
		if (!offersCopy(rowObject)) {
			return null;
		}
		TLStructuredTypePart part = _binding.getBoundPart();
		RowPlace place = currentPlace();
		TLObjectOverlay copy = createCopy(rowObject, newRowContainer(place), place.reference());
		boolean beside = isCopiedBeside(place, baseObject(rowObject));
		if (beside) {
			_copySources.put(copy.getBase(), baseObject(rowObject));
		}
		int index = beside || (part != null && part.isOrdered()) ? indexOfRow(rowObject) + 1 : -1;
		return insertRow(copy, place, index);
	}

	/**
	 * Adds a copy of the given row to the row set, created within the given object, as
	 * {@link #addRow(TLClass, TLObject, Consumer)} adds a new row of a type the caller chooses.
	 *
	 * <p>
	 * The copy holds the values of the given row as {@link #copyRow(TLObject)} describes, and is a
	 * member of the row set like any other new row; where it belongs to - the composition of
	 * another row, say - is up to the caller, who writes it there.
	 * </p>
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to copy.
	 * @param container
	 *        The object the copy is created within, see
	 *        {@link #addRow(TLClass, TLObject, Consumer)}.
	 * @param candidates
	 *        Concrete types a new row could be created as within the container, see
	 *        {@link #offersCopy(TLObject, TLObject, Collection)}.
	 * @return The buffer of the copy, {@code null} if the row is not copied there.
	 */
	public TLObject copyRow(TLObject rowObject, TLObject container, Collection<TLClass> candidates) {
		if (!offersCopy(rowObject, container, candidates)) {
			return null;
		}
		TLObjectOverlay copy = createCopy(rowObject, container, null);
		_copySources.put(copy.getBase(), baseObject(rowObject));
		return insertRow(copy, RowPlace.NONE, -1);
	}

	/**
	 * Creates the copy of the given row within the given container, see {@link #copyRow(TLObject)}.
	 */
	private TLObjectOverlay createCopy(TLObject rowObject, TLObject container, TLReference reference) {
		TLObject source = baseObject(rowObject);
		TLObjectOverlay[] copy = new TLObjectOverlay[1];
		List<TLObject> parts = new ArrayList<>();
		CopyOperation operation = CopyOperation.initial()
			.setTransient(Boolean.TRUE)
			.withSecurity(Boolean.TRUE)
			.setValueSource(orig -> orig == source ? rowObject : _level.current(orig))
			.setConstructor((orig, ref, context) -> {
				if (orig != source) {
					// A part of the row: a new object of this level within the copy of its
					// container, as a part created in the dialog of a composition is, so that an
					// edit of the part on a nested level reaches it when confirmed.
					if (!(orig.tType() instanceof TLClass type)) {
						return null;
					}
					TLObject part = _level.create(type, context);
					parts.add(part);
					return part;
				}
				copy[0] = _level.create((TLClass) orig.tType(), container);
				// The copied values are values of the new object, not changes of the row.
				return copy[0].getBase();
			});
		operation.setContext(container, reference);
		operation.copyReference(source);
		operation.finish();
		// No editor shows the parts, but they are saved with the copy.
		parts.forEach(_level::keep);
		return copy[0];
	}

	/**
	 * The position of the given row in the current rows, compared by identity; {@code -1} if it is
	 * no row of this session.
	 */
	private int indexOfRow(TLObject rowObject) {
		List<TLObject> current = _fieldModel.getCurrentList();
		for (int n = 0, cnt = current.size(); n < cnt; n++) {
			if (current.get(n) == rowObject) {
				return n;
			}
		}
		return -1;
	}

	/**
	 * Adds a new row of the given type to the row set, created within the given object, optionally
	 * initialized by the given function.
	 *
	 * <p>
	 * Unlike {@link #addRow(TLClass, Consumer)}, the type is not one of the
	 * {@link RowSetBinding#getCreateTypes() create types} of the binding but chosen by the caller,
	 * from the {@link #createTypes(Collection, TLObject) types the user may create}: the type of a child of
	 * a row in a tree, say, which depends on the row. The row is a member of the row set like any
	 * other new row; where it belongs to - the composition of another row, say - is up to the
	 * caller, who writes it there.
	 * </p>
	 *
	 * @param type
	 *        The type of the new row, a concrete type the user may create.
	 * @param container
	 *        The object the new object is created within, deciding its defaults and its
	 *        {@link TLObject#tContainer() container} until it is stored: typically the buffer of the
	 *        object whose composition it becomes a part of.
	 * @param initializer
	 *        Initializes attribute values of the created transient object before it is added to the
	 *        list, or {@code null} for an empty row.
	 * @return The buffer of the new row, or {@code null} if the session is not running, its rows may
	 *         not be changed, or the user may not create the type.
	 */
	public TLObject addRow(TLClass type, TLObject container, Consumer<TLObject> initializer) {
		if (_fieldModel == null || createTypes(List.of(type), container).isEmpty()) {
			return null;
		}
		return createRow(type, container, RowPlace.NONE, initializer);
	}

	/**
	 * Whether the rows are edited in this session: the rows of a binding that
	 * {@link RowSetBinding.AddMode#CHOOSE chooses} them are objects existing on their own, which
	 * the row set only refers to.
	 */
	public boolean ownsRows() {
		return _binding.getAddMode() == RowSetBinding.AddMode.CREATE;
	}

	/**
	 * Whether the user may choose an existing object as a new row now.
	 *
	 * <p>
	 * This is the case for a running session whose rows may be changed, of a binding that
	 * {@link RowSetBinding.AddMode#CHOOSE chooses} its rows and {@link RowSetBinding#offersCreation()
	 * offers} to add one, while the row set takes a further row (see
	 * {@link RowSetBinding#acceptsNewRow(TLObject, List)}).
	 * </p>
	 */
	public boolean offersChoice() {
		return _fieldModel != null && _editable && _binding.getAddMode() == RowSetBinding.AddMode.CHOOSE
			&& _binding.offersCreation() && _binding.acceptsNewRow(_owner.object(), currentRows());
	}

	/**
	 * The existing objects the user may choose a new row from: the options of the binding (see
	 * {@link RowSetBinding#getChoiceOptions(TLObject, OverlayLookup)}) without the objects that are
	 * rows of this session.
	 *
	 * <p>
	 * The options are computed for the owner as it is edited now. An object added in this session
	 * is not offered; an object removed in it is offered again.
	 * </p>
	 *
	 * @return The options, empty while the session does not {@link #offersChoice() offer a choice}.
	 */
	public List<?> choiceOptions() {
		if (!offersChoice()) {
			return List.of();
		}
		Set<TLObject> rows = new HashSet<>();
		for (TLObject row : currentRows()) {
			rows.add(baseObject(row));
		}
		List<Object> result = new ArrayList<>();
		for (Object option : _binding.getChoiceOptions(_owner.object(), overlays())) {
			if (!rows.contains(option)) {
				result.add(option);
			}
		}
		return result;
	}

	/**
	 * Adds the given existing objects as rows to the row set, of a binding that
	 * {@link RowSetBinding.AddMode#CHOOSE chooses} its rows.
	 *
	 * <p>
	 * The objects follow the current rows in the given order. An object that is a row already is
	 * skipped, so is every object beyond the number of rows the row set takes (see
	 * {@link RowSetBinding#acceptsNewRow(TLObject, List)}). An object removed from the row set in
	 * this session becomes a row again. The membership change is published like that of an added
	 * row; the objects themselves are not changed.
	 * </p>
	 *
	 * @param objects
	 *        The stored objects to add.
	 * @return The rows added, the buffers the objects are displayed through; empty if the session
	 *         offers no {@link #offersChoice() choice}.
	 */
	public List<TLObject> chooseRows(Collection<? extends TLObject> objects) {
		if (!offersChoice()) {
			return List.of();
		}
		List<TLObject> currentList = new ArrayList<>(_fieldModel.getCurrentList());
		List<TLObject> added = new ArrayList<>();
		for (TLObject object : objects) {
			TLObject stored = baseObject(object);
			if (findRow(stored) != null || containsBase(currentList, stored)) {
				continue;
			}
			if (!_binding.acceptsNewRow(_owner.object(), currentList)) {
				break;
			}
			TLObjectOverlay row = (TLObjectOverlay) _level.buffer(stored);
			forgetRemoved(row);
			_rowModels.add(observeRow(row));
			currentList.add(row);
			added.add(row);
		}
		if (added.isEmpty()) {
			return added;
		}
		// Replace the list instead of mutating it in place, see createRow().
		_fieldModel.setValue(currentList);
		// A change of the rows is an input in the row set: its errors are shown from now on.
		_fieldModel.setRevealed(true);
		membershipChanged(currentList);
		return added;
	}

	private boolean containsBase(List<TLObject> rows, TLObject stored) {
		for (TLObject row : rows) {
			if (baseObject(row) == stored) {
				return true;
			}
		}
		return false;
	}

	private TLObject createRow(TLClass type, TLObject container, RowPlace place, Consumer<TLObject> initializer) {
		TLObjectOverlay row = _level.create(type, container);
		// The initial values are values of the new object, not changes of the row.
		Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written =
			initializer == null ? Map.of() : initialize(row.getBase(), initializer);
		TLObject result = insertRow(row, place, -1);
		if (!written.isEmpty()) {
			try {
				recordChangesWith(row.getBase(), written);
				checkChangesWith(result);
			} catch (RuntimeException ex) {
				withdrawNewRow(result);
				throw ex;
			}
		}
		return result;
	}

	/**
	 * Initializes the given new object.
	 *
	 * @return The attributes of other buffers the initializer has written, in a session saving its rows one
	 *         by one, with the values they had before: to be stored with the row, see
	 *         {@link #changedWith(TLObject)}.
	 */
	private Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> initialize(TLObject newObject,
			Consumer<TLObject> initializer) {
		if (!savesRowsAlone()) {
			initializer.accept(newObject);
			return Map.of();
		}
		Map<TLObjectOverlay, Map<TLStructuredTypePart, Object>> written = new LinkedHashMap<>();
		boolean initialized = false;
		_writtenWithRow = written;
		try {
			initializer.accept(newObject);
			initialized = true;
		} finally {
			_writtenWithRow = null;
			if (!initialized) {
				takeBack(written);
			}
		}
		return written;
	}

	/**
	 * Makes the given buffer of a new object a row of this session.
	 *
	 * @param row
	 *        The buffer of the new object, see {@link EditLevel#create(TLClass, TLObject)}.
	 * @param place
	 *        Where the row is created when it is stored; kept until then.
	 * @param index
	 *        The position of the new row in the current rows, {@code -1} for the end.
	 * @return The new row.
	 */
	private TLObject insertRow(TLObjectOverlay row, RowPlace place, int index) {
		if (insertsAt(place)) {
			_places.put(row.getBase(), place);
			recordOrder(place, row.getBase());
		}

		// Register with validation model so constraints are evaluated.
		watchValidation(row, row.getBase());

		row.addValueChangeListener(_rowListener);

		// Replace the list instead of mutating it in place, so dirty tracking (comparison against
		// the initial snapshot) and value-change events observe the membership change.
		List<TLObject> currentList = new ArrayList<>(_fieldModel.getCurrentList());
		// The row models are in the order of the rows, see removeRows().
		CompositionRowModel rowModel = CompositionRowModel.forNew(row);
		if (index < 0) {
			_rowModels.add(rowModel);
			currentList.add(row);
		} else {
			_rowModels.add(index, rowModel);
			currentList.add(index, row);
		}
		_fieldModel.setValue(currentList);
		// A change of the rows is an input in the row set: its errors are shown from now on.
		_fieldModel.setRevealed(true);

		insertIntoBuffer(row);
		membershipChanged(currentList);
		return row;
	}

	/**
	 * Whether the user may change the order of the rows now.
	 *
	 * <p>
	 * This is the case for a running session whose rows may be changed, of a multi-valued
	 * {@link TLStructuredTypePart#isOrdered() ordered} reference - a composition or not -: its
	 * value is a list whose order is stored, see {@link #moveRows(Collection, TLObject)}; unless the
	 * binding switches the reorder off, see {@link RowSetBinding#offersReorder()}.
	 * </p>
	 */
	public boolean offersReorder() {
		TLStructuredTypePart part = _binding.getBoundPart();
		return _fieldModel != null && _editable && part != null && part.isMultiple() && part.isOrdered()
			&& _binding.offersReorder();
	}

	/**
	 * Moves the given rows to the place before the given row, keeping their order among each other.
	 *
	 * <p>
	 * The new order is a change of the value of the reference like an added or a removed row: it is
	 * written into the editing buffer of the owner, so that a field of the same reference shows it,
	 * stored when the form is saved and dropped when it is cancelled.
	 * </p>
	 *
	 * @param rowObjects
	 *        The rows (the overlays they are edited in) to move; objects that are no rows are
	 *        skipped.
	 * @param before
	 *        The row to move them before, {@code null} to move them to the end.
	 * @return Whether the order of the rows changed; {@code false} if the session offers no
	 *         {@link #offersReorder() reorder}, the place is one of the moved rows or no row.
	 */
	public boolean moveRows(Collection<? extends TLObject> rowObjects, TLObject before) {
		if (!offersReorder()) {
			return false;
		}
		List<TLObject> current = _fieldModel.getCurrentList();
		Set<TLObject> moved = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject row : rowObjects) {
			if (current.contains(row)) {
				moved.add(row);
			}
		}
		if (moved.isEmpty() || (before != null && (moved.contains(before) || !current.contains(before)))) {
			return false;
		}
		List<TLObject> movedRows = new ArrayList<>(moved.size());
		for (TLObject row : current) {
			if (moved.contains(row)) {
				movedRows.add(row);
			}
		}
		List<TLObject> order = new ArrayList<>(current.size());
		for (TLObject row : current) {
			if (moved.contains(row)) {
				continue;
			}
			if (row == before) {
				order.addAll(movedRows);
			}
			order.add(row);
		}
		if (before == null) {
			order.addAll(movedRows);
		}
		if (order.equals(current)) {
			return false;
		}
		setRows(order);
		return true;
	}

	/**
	 * Whether the current user may remove the given row.
	 *
	 * <p>
	 * When the binding {@link RowSetBinding.RemoveMode#DELETE deletes} removed rows, the save
	 * deletes the stored object of a removed row, which needs the right to delete it and which no
	 * approval rule may refuse, see {@link #checkApplyState()}. A new row stores nothing, a row that
	 * is only unlinked keeps its object, and the save does not delete a row someone else deleted in
	 * the meantime. The rows of an attribute of a transient owner are only taken out of it.
	 * </p>
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in).
	 */
	public boolean mayRemove(TLObject rowObject) {
		return removeRefusal(rowObject) == null;
	}

	/**
	 * Why the current user {@link #mayRemove(TLObject) may not remove} the given row, {@code null} if
	 * the user may.
	 */
	public ResKey removeRefusal(TLObject rowObject) {
		if (_binding.getRemoveMode() != RowSetBinding.RemoveMode.DELETE || followsNewOwner()) {
			return null;
		}
		TLObject stored = storedObject(rowObject);
		return stored == null || !stored.tValid() ? null : StoreRights.deleteRefusal(stored);
	}

	/**
	 * Removes the given row from the row set. The binding's remove semantics are applied on commit,
	 * not here.
	 *
	 * @param rowObject
	 *        The row object (the overlay it is edited in) to remove.
	 */
	public void removeRow(TLObject rowObject) {
		removeRows(List.of(rowObject));
	}

	/**
	 * Removes the given rows from the row set, with a single change of its membership. The
	 * binding's remove semantics are applied on commit, not here.
	 *
	 * <p>
	 * When the binding {@link RowSetBinding.RemoveMode#DELETE deletes} removed rows, the rows that
	 * are parts of a removed row (through its compositions, at any depth) are removed with it:
	 * they are deleted together with their container, so changes made to them are dropped rather
	 * than stored into objects the same save deletes.
	 * </p>
	 *
	 * <p>
	 * Removing rows is an input in the row set, as adding one is: from then on, the
	 * {@link #fieldModel() field model of the row set} shows the errors of the constraints of the
	 * row set, e.g. a minimum number of rows, without waiting for the save.
	 * </p>
	 *
	 * @param rowObjects
	 *        The row objects (the overlays they are edited in) to remove; objects that are no rows are
	 *        skipped.
	 */
	public void removeRows(Collection<? extends TLObject> rowObjects) {
		if (_fieldModel == null || !_editable) {
			return;
		}
		if (_binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE) {
			rowObjects = withContainedRows(rowObjects);
		}

		// Replace the list instead of mutating it in place, so dirty tracking (comparison against
		// the initial snapshot) and value-change events observe the membership change.
		List<TLObject> currentList = new ArrayList<>(_fieldModel.getCurrentList());
		List<TLObject> removedRows = new ArrayList<>();
		List<CompositionRowModel> removedModels = new ArrayList<>();
		for (TLObject rowObject : rowObjects) {
			int rowIndex = currentList.indexOf(rowObject);
			if (rowIndex < 0) {
				continue;
			}
			currentList.remove(rowIndex);
			removedRows.add(rowObject);
			// The row models are in the order of the rows.
			removedModels.add(rowIndex < _rowModels.size() ? _rowModels.remove(rowIndex) : null);
		}
		if (removedRows.isEmpty()) {
			return;
		}
		_fieldModel.setValue(currentList);
		// A change of the rows is an input in the row set: its errors are shown from now on.
		_fieldModel.setRevealed(true);
		// The checks running when the first row is dropped see the removal of all of them.
		removedRows.forEach(this::recordRemoved);
		for (CompositionRowModel removedModel : removedModels) {
			dropRowModel(removedModel);
		}
		Set<TLObject> removedNew = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject removedRow : removedRows) {
			if (storedObject(removedRow) == null) {
				removedNew.add(baseObject(removedRow));
				removedNew.add(removedRow);
			}
		}
		if (!removedNew.isEmpty()) {
			dropFromBuffers(removedNew);
		}
		if (_binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE) {
			dropMoves(removedRows);
		}
		membershipChanged(currentList);
		revalidateErrors();
	}

	/**
	 * Checks the rights of the user on the rows and the inputs in them after a commit that may have
	 * changed them.
	 *
	 * <p>
	 * An input the user was allowed to make and may not save any longer is dropped, see
	 * {@link InputRights}, and the user is told so, see {@link RightsRecheck}; every other input
	 * stays. A session committed into the level of its owner lets its rows be changed only while the
	 * user may write the attribute holding them. The
	 * {@link Listener#onRightsChecked(RowSetEditSession) listeners} learn about the check, also when
	 * no input was dropped.
	 * </p>
	 *
	 * <p>
	 * An object deleted meanwhile has no rights to ask for: its row, and the input in it, stay until
	 * the row is {@link #commitPendingInput() dropped}, which tells the user that the input is lost.
	 * When the object holding the rows is deleted, there is nothing to check at all.
	 * </p>
	 *
	 * @return Whether an input was dropped.
	 */
	private boolean recheckRights() {
		if (_fieldModel == null || isOwnerDeleted()) {
			return false;
		}
		if (_followsOwner) {
			_editable = AttributeModeTracker.isWritable(_owner.object(), _binding.getBoundPart());
		}
		// What is saved already is not lost to the user.
		DroppedInputs droppedInputs = _rowSaved ? new DroppedInputs() : _owner.rights().dropped();
		boolean dropped = _inputRights.recheck(droppedInputs, this::dropForbiddenInput);
		// Dropping an input may have made a value listener write another value.
		recordMembership();
		_inputRights.checkBuffers(storedBuffers(), new ArrayList<>());

		for (CompositionRowModel row : _rowModels) {
			// An error in a cell that cannot be edited any longer could not be corrected.
			if (hasCellError(row)) {
				updateCellRights(row.getRowObject());
			}
		}
		if (_owner.form() == null) {
			// A form does this itself after all checks.
			inputsChanged();
		}
		for (Listener listener : new ArrayList<>(_listeners)) {
			listener.onRightsChecked(this);
		}
		return dropped;
	}

	/**
	 * Drops the inputs the user may not save any longer.
	 *
	 * @return Whether there was one.
	 */
	private boolean dropForbiddenInput() {
		// A row that comes back brings its input with it.
		List<TLObject> buffers = new ArrayList<>(_fieldModel.getOriginalList());
		buffers.removeAll(_fieldModel.getCurrentList());
		buffers.addAll(storedBuffers());

		boolean dropped = checkMembership();
		Set<TLObject> rejected = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject buffer : buffers) {
			if (_inputRights.checkBuffers(List.of(buffer), rejected)) {
				dropped = true;
				inputDropped(buffer);
			}
		}
		dropRejected(rejected);
		return dropped;
	}

	/**
	 * Drops the rows of the given new objects, which were taken out of a composition of another row: a
	 * new row that is no part of another row any longer is no row.
	 */
	private void dropRejected(Set<TLObject> rejected) {
		if (rejected.isEmpty()) {
			return;
		}
		List<TLObject> rows = new ArrayList<>(_fieldModel.getCurrentList());
		if (rows.removeIf(row -> rejected.contains(baseObject(row)) || isPartOf(baseObject(row), Set.of(), rejected, NOT_MOVED))) {
			setRows(rows);
		}
	}

	/**
	 * Takes back the rows added and removed that the user may not save any longer.
	 */
	private boolean checkMembership() {
		if (followsNewOwner() || isOwnerDeleted()) {
			// Created together with the owner, or gone with it.
			return false;
		}
		List<TLObject> permitted = _inputRights.checkMembers(_owner.object(), _binding.getBoundPart(),
			_fieldModel.getOriginalList(), _fieldModel.getCurrentList(),
			ownsRows() ? this::rowCreateRefusal : row -> null,
			_binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE);
		if (permitted == null) {
			return false;
		}
		setRows(permitted);
		return true;
	}

	/**
	 * Remembers the rights the rows were added and removed with.
	 */
	private void recordMembership() {
		if (_unfollowRights != null && !_inputRights.isRechecking()) {
			checkMembership();
		}
	}

	/**
	 * Shows the values of a buffer again after an input in it, or in a buffer in its compositions,
	 * was dropped.
	 */
	private void inputDropped(TLObject buffer) {
		CompositionRowModel rowModel = findRowModel(buffer);
		if (rowModel == null) {
			return;
		}
		rowModel.refreshColumnModels();
		for (Listener listener : new ArrayList<>(_listeners)) {
			listener.onRowChanged(this, buffer, List.of());
		}
	}

	/**
	 * Adjusts the field models of the cells of the given row to the rights of the user: the model of
	 * a cell that cannot be edited any longer is disposed, with an error it has, any other one
	 * {@link CellEditing#updateRights(Object, BoundFieldModel) follows the rights}. The cells of a
	 * deleted object are left as they are until its row is dropped.
	 */
	void updateCellRights(TLObject row) {
		CompositionRowModel rowModel = findRowModel(row);
		if (rowModel == null || !row.tValid()) {
			return;
		}
		for (String column : new ArrayList<>(rowModel.getColumnModels().keySet())) {
			CellEditing editing = _cellEditings.get(column);
			if (editing.canEdit(row)) {
				editing.updateRights(row, rowModel.getColumnModel(column));
			} else {
				BoundFieldModel cell = rowModel.getColumnModels().remove(column);
				if (cell.getInputError() != null && cell instanceof AttributeFieldModel attributeCell) {
					_owner.rights().dropped().addValue(row, attributeCell.getPart());
				}
				cell.dispose();
			}
		}
	}

	/**
	 * Whether this session still edits the given owner: it is {@link #isRunning() running} within
	 * the edit session its form has now.
	 */
	boolean isEditing(TLObject ownerObject) {
		return _fieldModel != null && _observedOwner != null && _observedOwner == ownerObject
			&& _validationModel != null && _validationModel == _owner.validationModel();
	}

	/**
	 * Makes the given rows the rows of this session: rows it has now, rows it had before, which
	 * come back as they were edited, and buffers of the session's level of objects that were no
	 * rows.
	 *
	 * <p>
	 * A row left out is removed: a stored object is taken out of the row set, to which the save
	 * applies the remove semantics of the binding, a new object is not created. An object that a
	 * buffer has moved into another composition stays there.
	 * </p>
	 */
	private void setRows(List<TLObject> rows) {
		Map<TLObject, CompositionRowModel> models = new IdentityHashMap<>();
		for (CompositionRowModel rowModel : _rowModels) {
			models.put(rowModel.getRowObject(), rowModel);
		}
		_rowModels.clear();
		for (TLObject row : rows) {
			CompositionRowModel rowModel = models.remove(row);
			if (rowModel == null) {
				forgetRemoved(row);
				rowModel = observeRow((TLObjectOverlay) row);
			}
			_rowModels.add(rowModel);
		}
		_fieldModel.setValue(rows);
		models.keySet().forEach(this::recordRemoved);
		for (CompositionRowModel removedRow : models.values()) {
			dropRowModel(removedRow);
		}
		dropNewObjects(models.values());
		membershipChanged(rows);
		revalidateErrors();
	}

	/**
	 * Records that the given row was removed, before its model is
	 * {@link #dropRowModel(CompositionRowModel) dropped}: the checks that run then see what the save
	 * deletes.
	 */
	private void recordRemoved(TLObject row) {
		TLObject stored = storedObject(row);
		if (stored != null) {
			_removedObjects.add(stored);
			if (_binding.getRemoveMode() == RowSetBinding.RemoveMode.DELETE) {
				_level.delete(stored, ownPlace());
			}
		} else {
			TLObject newObject = baseObject(row);
			_removedNewObjects.add(newObject);
			if (!_level.isHeld(row, _levelListener)) {
				_level.delete(newObject, ownPlace());
			}
		}
	}

	/**
	 * The composition the rows are taken from, {@code null} if they are not the parts of an object.
	 */
	private BufferSave.Place ownPlace() {
		TLObject owner = _owner.base();
		return owner != null && _binding.getBoundPart() instanceof TLReference reference && reference.isComposite()
			? new BufferSave.Place(owner, reference) : null;
	}

	/**
	 * Takes back {@link #recordRemoved(TLObject)} for a row that comes back.
	 */
	private void forgetRemoved(TLObject row) {
		TLObject object = baseObject(row);
		_removedObjects.remove(object);
		_removedNewObjects.remove(object);
		_level.undelete(object);
	}

	/**
	 * Re-runs the failed checks after rows were removed: the parts of a removed row, which are no rows,
	 * may have been in conflict with an edited object.
	 */
	private void revalidateErrors() {
		if (_validationModel != null) {
			_validationModel.revalidateErrors();
		}
	}

	/**
	 * Takes the new objects among the given removed rows out of the session, so that the save does
	 * not create them, except those that a buffer has moved into another composition.
	 */
	private void dropNewObjects(Collection<CompositionRowModel> removedRows) {
		List<TLObject> newRows = removedRows.stream().map(CompositionRowModel::getRowObject)
			.filter(row -> storedObject(row) == null).toList();
		if (newRows.isEmpty()) {
			return;
		}
		BufferSave buffers = editedBuffers();
		Set<TLObject> removedNew = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject row : newRows) {
			TLObject newObject = baseObject(row);
			if (!isMoved(newObject, buffers)) {
				removedNew.add(newObject);
				removedNew.add(row);
			}
		}
		if (!removedNew.isEmpty()) {
			dropFromBuffers(removedNew);
		}
	}

	/**
	 * Takes the given new objects and their buffers out of the references of the buffers of this
	 * session and of its owner, so that a removed new row is not created on save because another row,
	 * or another reference of the owner, still refers to it.
	 *
	 * <p>
	 * A session that does not {@link #ownsRows() own its rows} only unlinks a new object: the object
	 * stays where it is held or referred to otherwise.
	 * </p>
	 *
	 * @param removed
	 *        The new objects of removed rows and their buffers.
	 */
	private void dropFromBuffers(Set<TLObject> removed) {
		if (!ownsRows()) {
			return;
		}
		TLObject owner = _owner.object();
		for (TLObject buffer : valueBuffers()) {
			if (!(buffer instanceof TLObjectOverlay overlay)) {
				continue;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (!(part instanceof TLReference) || (buffer == owner && isBoundPart(part))) {
					// The rows themselves are published by membershipChanged().
					continue;
				}
				Object value = overlay.tValue(part);
				if (value instanceof Collection<?> collection) {
					List<Object> kept = new ArrayList<>(collection.size());
					for (Object element : collection) {
						if (!removed.contains(element)) {
							kept.add(element);
						}
					}
					if (kept.size() < collection.size()) {
						overlay.tUpdate(part, collection instanceof Set<?> ? new LinkedHashSet<>(kept) : kept);
					}
				} else if (value != null && removed.contains(value)) {
					overlay.tUpdate(part, null);
				}
			}
		}
	}

	/**
	 * The buffers of this session and the one of its owner, whose values refer to the rows.
	 */
	private List<TLObject> valueBuffers() {
		List<TLObject> result = new ArrayList<>(_fieldModel.getCurrentList());
		result.addAll(_editedObjects);
		TLObject owner = _owner.object();
		if (!isNested() && !_editedObjects.contains(owner)) {
			result.add(owner);
		}
		return result;
	}

	/**
	 * Takes the stored objects of the given removed rows out of the compositions the edit has added
	 * them to: the save deletes the object of a removed row, also if the row was moved before.
	 */
	private void dropMoves(List<TLObject> removedRows) {
		Set<TLObject> removed = new HashSet<>();
		for (TLObject row : removedRows) {
			TLObject stored = storedObject(row);
			if (stored != null) {
				removed.add(stored);
			}
		}
		if (removed.isEmpty()) {
			return;
		}
		for (TLObject buffer : valueBuffers()) {
			if (!(buffer instanceof TLObjectOverlay overlay)) {
				continue;
			}
			for (TLStructuredTypePart part : overlay.getChangedParts()) {
				if (!(part instanceof TLReference reference) || !reference.isComposite()
					|| (buffer == _owner.object() && isBoundPart(part))) {
					// The rows themselves are published by membershipChanged().
					continue;
				}
				Set<TLObject> added = new HashSet<>(removed);
				for (Object element : SearchExpression.asCollection(overlay.getBaseValue(part))) {
					added.remove(baseObject((TLObject) element));
				}
				Object value = overlay.tValue(part);
				List<Object> kept = new ArrayList<>(SearchExpression.asCollection(value));
				if (kept.removeIf(element -> added.contains(baseObject((TLObject) element)))) {
					overlay.tUpdate(part, !(value instanceof Collection<?>) ? null
						: value instanceof Set<?> ? new LinkedHashSet<>(kept) : kept);
				}
			}
		}
	}

	/**
	 * The given rows and the current rows that are parts of one of them, in the order of the rows.
	 *
	 * <p>
	 * Containment is decided by the objects the rows edit and by the edit: a row is part of a
	 * removed row when the object the removed row edits is one of the containers of the object it
	 * edits, where an object moved in the edit has the container it was moved to.
	 * </p>
	 */
	private List<TLObject> withContainedRows(Collection<? extends TLObject> rowObjects) {
		Set<TLObject> removedObjects = new HashSet<>();
		Set<TLObject> removedNewObjects = Collections.newSetFromMap(new IdentityHashMap<>());
		for (TLObject row : rowObjects) {
			TLObject stored = storedObject(row);
			if (stored != null) {
				removedObjects.add(stored);
			} else {
				removedNewObjects.add(baseObject(row));
			}
		}
		BufferSave buffers = editedBuffers();
		List<TLObject> result = new ArrayList<>(rowObjects);
		for (TLObject row : _fieldModel.getCurrentList()) {
			if (result.contains(row)) {
				continue;
			}
			if (isPartOf(baseObject(row), removedObjects, removedNewObjects, buffers)) {
				result.add(row);
			}
		}
		return result;
	}

	/**
	 * The stored object the given row edits, {@code null} for a new row.
	 */
	private static TLObject storedObject(TLObject row) {
		TLObject base = row instanceof TLObjectOverlay overlay ? overlay.getBase() : row;
		return base == null || base.tTransient() ? null : base;
	}

	/**
	 * Whether one of the containers of the given object, at any depth, is one of the given stored
	 * objects or new objects.
	 *
	 * <p>
	 * The container of a new object is the object it was created within, which may be the buffer
	 * of a row: such a container stands for the object it buffers.
	 * </p>
	 *
	 * @param buffers
	 *        The buffers that tell where an object was moved to, {@link #NOT_MOVED} for the
	 *        containers the objects have without the edit.
	 */
	private static boolean isPartOf(TLObject object, Set<TLObject> storedContainers, Set<TLObject> newContainers,
			BufferSave buffers) {
		if ((storedContainers.isEmpty() && newContainers.isEmpty()) || !object.tValid()) {
			// A deleted object has no container any more.
			return false;
		}
		for (TLObject container : buffers.containers(object)) {
			if (newContainers.contains(container)
				|| (!container.tTransient() && storedContainers.contains(container))) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Whether the given object is a part of a removed row that was not moved: a moved row keeps its
	 * parts.
	 */
	private boolean isPartOfRemoved(TLObject object, BufferSave buffers) {
		return isPartOf(object, notMoved(_removedObjects, buffers), notMoved(_removedNewObjects, buffers), buffers);
	}

	/**
	 * Releases the model of a removed row and unregisters the row from the validation.
	 *
	 * @param removedRow
	 *        The model of the row, {@code null} for none.
	 */
	private void dropRowModel(CompositionRowModel removedRow) {
		if (removedRow == null) {
			return;
		}
		// A removed row takes no part in the save, nor do edits within its cells.
		disposeCells(removedRow);
		stopObserving(removedRow);
		TLObjectOverlay removedOverlay = removedRow.getRowOverlay();
		_fieldModel.removeRowOverlay(removedOverlay);
		unwatchValidation(_validationModel, removedOverlay);
	}

	/**
	 * Publishes a changed row list to the owner, the validation and the form's dirty state, and
	 * notifies the listeners.
	 */
	private void membershipChanged(List<TLObject> currentList) {
		if (!isNested()) {
			publishMembership(currentList);
		}
		rowsChanged();
	}

	/**
	 * Announces changed rows to the validation, the dirty state and the validity of the form and
	 * the {@link Listener}s.
	 */
	private void rowsChanged() {
		// Notify the validation model that the bound attribute changed, so that constraints on the
		// attribute (e.g. min count) are re-evaluated.
		TLObject owner = _owner.object();
		TLStructuredTypePart boundPart = _binding.getBoundPart();
		if (_validationModel != null && owner != null && boundPart != null) {
			_validationModel.onValueChanged(owner, boundPart);
		}

		inputsChanged();

		_owner.updateDirtyState();
		recordMembership();

		for (Listener listener : _listeners) {
			listener.onRowsChanged(this);
		}

		// The errors shown in a removed row are gone with it.
		_owner.fireValidityChanged();
	}

	private void fireValidationChanged() {
		for (Listener listener : _listeners) {
			listener.onRowSetValidationChanged(this);
		}
	}

	// -- Cell Model Support --

	/**
	 * The field model holding the edited value of a cell: created by the column's
	 * {@link CellEditing} once per row and column, and wired for validation and dirty tracking.
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @param column
	 *        The column whose cell is edited.
	 * @return The field model of the cell, or {@code null} if the cell cannot be edited (the rows
	 *         may not be changed, the session does not {@link #ownsRows() own its rows}, the column
	 *         offers no edit on this row, or the row is not part of the session).
	 */
	public BoundFieldModel cellModel(TLObject row, ColumnSetup column) {
		return editedModel(row, column.name(), column.label(), column.editing());
	}

	/**
	 * The field model holding the edited value of an attribute of a row, for a presentation of the
	 * rows that shows the attribute in a field of its own instead of a table cell.
	 *
	 * <p>
	 * The model is the one the cell of a table column of the attribute has, see
	 * {@link AttributeCellEditing}: it writes an input into the buffer of the row, shows the errors
	 * of the constraints of the attribute (and its mandatory state), follows the mode of the
	 * attribute on the row, makes the session dirty, and is named by the row and the label of the
	 * attribute in the errors the session reports when the form is saved. It is created once per row
	 * and attribute, shared with a table column named like the attribute, and disposed when the row
	 * is removed or the session ends.
	 * </p>
	 *
	 * @param row
	 *        The row object (the overlay it is edited in).
	 * @param part
	 *        The attribute of the row whose value is edited. It is resolved by its name at the type
	 *        of the row.
	 * @return The field model of the attribute, or {@code null} if it cannot be edited (the rows may
	 *         not be changed, the session does not {@link #ownsRows() own its rows}, the row does
	 *         not hold the attribute, the user may not read or change it there, or the row is not
	 *         part of the session).
	 */
	public BoundFieldModel attributeModel(TLObject row, TLStructuredTypePart part) {
		String name = part.getName();
		return editedModel(row, name, TLModelI18N.getI18NKey(part),
			new AttributeCellEditing(name, part.isMandatory()));
	}

	/**
	 * The field model of the value of a row the given {@link CellEditing} edits.
	 *
	 * @param columnName
	 *        The name the model is registered under in the row, the name of the column showing it.
	 * @param label
	 *        The label naming the value in an error.
	 * @see #cellModel(TLObject, ColumnSetup)
	 */
	private BoundFieldModel editedModel(TLObject row, String columnName, ResKey label, CellEditing editing) {
		if (!_editable || !ownsRows() || editing == null || !editing.canEdit(row)) {
			return null;
		}
		CompositionRowModel rowModel = findRowModel(row);
		if (rowModel == null) {
			return null;
		}
		_columnLabels.put(columnName, label);
		BoundFieldModel cellFieldModel = rowModel.getColumnModel(columnName);
		_cellEditings.put(columnName, editing);
		if (cellFieldModel != null) {
			// The rights may have changed while the cell was not displayed.
			editing.updateRights(row, cellFieldModel);
		} else {
			cellFieldModel = editing.createModel(row, _owner, _level);
			cellFieldModel.setEditable(true);
			rowModel.putColumnModel(columnName, cellFieldModel);

			wireCell(cellFieldModel, row);
			editing.followRow(row, cellFieldModel, rowChanges(row));
		}
		return cellFieldModel;
	}

	/**
	 * Wires a freshly created cell model into the form: the validation of the attribute it edits,
	 * dirty propagation and the live re-evaluation of constraints.
	 *
	 * <p>
	 * Constraints are declared on attributes, so a cell holding a value no attribute holds has none
	 * to show.
	 * </p>
	 */
	private void wireCell(BoundFieldModel cellFieldModel, TLObject row) {
		TLStructuredTypePart part =
			cellFieldModel instanceof AttributeFieldModel attributeModel ? attributeModel.getPart() : null;
		if (part != null) {
			if (_owner.form() == null) {
				((AttributeFieldModel) cellFieldModel).followEdit(allChanges());
			}
			wireCellValidation(cellFieldModel, row, part);
		}
		addCellListener(cellFieldModel, row, part);
	}

	/**
	 * Wires a {@link ConstraintValidationListener} that propagates validation results from the
	 * {@link FormValidationModel} to the cell's field model.
	 */
	private void wireCellValidation(BoundFieldModel model, TLObject rowObject, TLStructuredTypePart part) {
		FormValidationModel validationModel = _validationModel;
		if (validationModel == null) {
			return;
		}

		// Apply initial validation state.
		model.applyValidationResult(validationModel.getValidation(rowObject, part));

		// Listen for future changes on this specific (object, attribute).
		ConstraintValidationListener listener = (overlay, attr, result) -> {
			if (overlay == rowObject && attr.equals(part)) {
				model.applyValidationResult(result);
			}
		};
		validationModel.addConstraintValidationListener(listener);
		_validationListeners.add(listener);
	}

	/**
	 * Adds a listener to a cell field model that propagates dirty state, reveals the field after
	 * user interaction, and triggers live constraint re-evaluation via the
	 * {@link FormValidationModel}.
	 *
	 * @param cellFieldModel
	 *        The field model holding the cell's edited value.
	 * @param rowObject
	 *        The row the cell belongs to.
	 * @param part
	 *        The attribute the cell writes to, or {@code null} for a cell holding a value no
	 *        attribute holds - there is then no constraint to re-evaluate.
	 */
	private void addCellListener(BoundFieldModel cellFieldModel, TLObject rowObject, TLStructuredTypePart part) {
		cellFieldModel.addDroppedEditListener(() -> fireInputRejected(rowObject));
		cellFieldModel.addListener(new FieldModelListener() {
			@Override
			public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
				_owner.updateDirtyState();

				// Reveal validation errors after user interaction.
				cellFieldModel.revealUnlessStoredValue();

				// Trigger live constraint re-evaluation.
				FormValidationModel validationModel = _validationModel;
				if (validationModel != null && part != null) {
					validationModel.onValueChanged(rowObject, part);
				}

				if (part != null) {
					for (Listener listener : _listeners) {
						listener.onRowValueChanged(RowSetEditSession.this, rowObject, part);
					}
					announceToForm(rowObject, part);
				}
			}

			@Override
			public void onEditabilityChanged(FieldModel source, boolean editable) {
				// No-op.
			}

			@Override
			public void onValidationChanged(FieldModel source) {
				// The cell's displayed validation changed, so commands gated on visible errors
				// must re-evaluate - after the new result was applied, not while it is computed.
				_owner.fireValidityChanged();
				if (cellFieldModel.getInputError() != null) {
					fireInputRejected(rowObject);
				}
			}
		});
	}

	private void fireInputRejected(TLObject rowObject) {
		for (Listener listener : new ArrayList<>(_listeners)) {
			listener.onInputRejected(this, rowObject);
		}
	}

	/**
	 * Takes the changes a committed dialog wrote into a row, or into an object edited with the
	 * rows, as an input in it: the cells of a row read the values again, the constraints are
	 * evaluated again, the session becomes dirty, and the {@link Listener}s learn about the change
	 * and about the values written - a table editing its rows one by one starts the edit of the
	 * row.
	 */
	private void onBufferChanged(TLObject buffer, Collection<TLStructuredTypePart> parts) {
		CompositionRowModel rowModel = findRowModel(buffer);
		boolean edited = buffer instanceof TLObjectOverlay overlay && _editedObjects.contains(overlay)
			&& isOwnEditedObject(overlay);
		if (rowModel == null && !edited) {
			return;
		}
		if (rowModel != null) {
			rowModel.refreshColumnModels();
		}
		FormValidationModel validationModel = _validationModel;
		if (validationModel != null) {
			for (TLStructuredTypePart part : parts) {
				validationModel.onValueChanged(buffer, part);
			}
			// The commit may have changed or deleted objects that are not registered.
			validationModel.revalidateErrors();
		}
		if (rowModel != null) {
			for (Listener listener : new ArrayList<>(_listeners)) {
				listener.onRowChanged(this, buffer, parts);
			}
		}
		// The commit is an input in the buffer, also where its values stand for the same objects as
		// before - a part changed without being added or removed -, which no listener of the values
		// learns about.
		_owner.updateDirtyState();
		for (TLStructuredTypePart part : parts) {
			announceToForm(buffer, part);
			fireValueWritten(buffer, part);
		}
	}

	/**
	 * The row model tracking the given row object, or {@code null} if unknown.
	 */
	public CompositionRowModel findRowModel(TLObject rowObject) {
		for (CompositionRowModel row : _rowModels) {
			if (row.getRowObject() == rowObject) {
				return row;
			}
		}
		return null;
	}

}
