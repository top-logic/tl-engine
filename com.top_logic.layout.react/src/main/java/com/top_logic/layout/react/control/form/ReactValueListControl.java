/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.form;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.Part;

import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.field.UploadValueFactory;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.util.error.TopLogicException;

import de.haumacher.msgbuf.data.DataObject;

/**
 * A field holding several values, each edited by the control its value type asks for.
 *
 * <p>
 * The field model holds the whole collection; one {@link ListElementFieldModel} per element
 * addresses a single position in it, and the element provider builds the control editing that
 * position. A text, a number, a date and a truth value are therefore displayed and entered exactly
 * as they are in a single-valued field - same format, same link, same checkbox - and the list
 * around them only adds the order, the separator between them and, while the field is editable, the
 * buttons that add and remove a value.
 * </p>
 *
 * <p>
 * Where the order of the values is part of the value - an {@link FieldSpec#isOrdered() ordered}
 * field - the user arranges them: a value is moved to another position, and the values it passes
 * shift to make room for it. The values of any other field are displayed
 * in the {@link FieldSpec#inDisplayOrder(Collection) order the field states for them}, which leaves
 * the order of the edited collection as it is, and moving one of them is refused, since it would
 * change nothing. While the user edits the values, each keeps its place and an added one follows the
 * others; they are arranged again when the collection changes from elsewhere and when the field
 * switches between being edited and being displayed.
 * </p>
 *
 * <p>
 * Where the element provider creates {@link ReactFieldControlProvider#uploadValues(FieldSpec)
 * values from files}, values are not added empty but uploaded: the add button opens a file picker
 * selecting several files, files can be dropped onto the list, and the control serves the upload
 * endpoint as an {@link UploadHandler}, appending the values created from the uploaded files.
 * </p>
 *
 * <p>
 * Where the field states a {@link FieldSpec#getMaxCount() maximum number of values}, the control
 * publishes it under {@link ValueCountLimit#MAX_COUNT}: once the field holds that many values, the
 * client offers no further one and an added value is refused. An upload of more files than there is
 * room for is refused as a whole with the problem of {@link ValueCountLimit#checkAdd(int, int)}.
 * </p>
 *
 * <p>
 * Which field is displayed this way is decided in
 * {@link FieldControlRegistry#createControl(ReactContext, FieldSpec, FieldModel, ReactFieldControlProvider)}:
 * every multi-valued field whose provider edits one value at a time.
 * </p>
 */
public class ReactValueListControl extends ReactFormFieldControl implements UploadHandler, OwnerDependentDisplay {

	private static final String REACT_MODULE = "TLValueList";

	/** Command sent by the client to append an empty value. */
	public static final String CMD_ADD_ELEMENT = "addElement";

	/** Command sent by the client to drop one of the values. */
	public static final String CMD_REMOVE_ELEMENT = "removeElement";

	/** Command sent by the client to move one of the values to another position. */
	public static final String CMD_MOVE_ELEMENT = "moveElement";

	/** State key for the controls editing the single values, one per element and in element order. */
	protected static final String ELEMENTS = "elements";

	/**
	 * State key for whether the user may arrange the values, see {@link FieldSpec#isOrdered()}.
	 */
	public static final String ORDERED = "ordered";

	/**
	 * State key for how the values are arranged, either {@link #LAYOUT_INLINE} or
	 * {@link #LAYOUT_BLOCK}.
	 */
	protected static final String LAYOUT = "layout";

	/** {@link #LAYOUT} of values that read as one text, separated from each other. */
	public static final String LAYOUT_INLINE = "inline";

	/** {@link #LAYOUT} of values that each take a line of their own. */
	public static final String LAYOUT_BLOCK = "block";

	/**
	 * State key for whether values are added by uploading files rather than as empty values, see
	 * {@link ReactFieldControlProvider#uploadValues(FieldSpec)}.
	 *
	 * <p>
	 * Where they are, the control also publishes the file types its file picker offers under
	 * {@link UploadSupport#ACCEPT} and the {@link #maxUploadSize() upload limit} under
	 * {@link UploadSupport#MAX_UPLOAD_SIZE}.
	 * </p>
	 */
	public static final String UPLOAD = "upload";

	private final FieldSpec _fieldSpec;

	private final FieldSpec _elementSpec;

	private final boolean _ordered;

	private final ReactFieldControlProvider _elementProvider;

	/** Creates the values from uploaded files, {@code null} if values are added empty. */
	private final UploadValueFactory _uploadValues;

	/** The size limit of one uploaded file, see {@link #maxUploadSize()}. */
	private final long _maxUploadSize;

	/** The maximum number of values, see {@link FieldSpec#getMaxCount()}. */
	private final ValueCountLimit _maxCount;

	private final List<ListElementFieldModel> _elementModels = new ArrayList<>();

	private final List<ReactControl> _elementControls = new ArrayList<>();

	/** The position in the collection of each displayed value, in display order. */
	private List<Integer> _positions = List.of();

	/**
	 * The {@link #_positions} after the change this control is making to the collection,
	 * {@code null} while it makes none.
	 */
	private List<Integer> _changedPositions;

	/**
	 * Creates a {@link ReactValueListControl}.
	 *
	 * @param context
	 *        The React context for ID allocation and SSE registration.
	 * @param listModel
	 *        Holds the whole collection of values.
	 * @param fieldSpec
	 *        Describes the multi-valued field as a whole; each of its values is described by
	 *        {@link FieldSpec#elementSpec()}, which is what the element controls are created with.
	 * @param elementProvider
	 *        Creates the control editing a single value.
	 */
	public ReactValueListControl(ReactContext context, FieldModel listModel, FieldSpec fieldSpec,
			ReactFieldControlProvider elementProvider) {
		super(context, listModel, REACT_MODULE);
		_fieldSpec = fieldSpec;
		_elementSpec = fieldSpec.elementSpec();
		_ordered = fieldSpec.isOrdered();
		_elementProvider = elementProvider;
		_uploadValues = elementProvider.uploadValues(_elementSpec);
		_maxUploadSize = UploadSupport.effectiveMaxUploadSize(_elementSpec.getMaxUploadSize());
		_maxCount = ValueCountLimit.of(fieldSpec.getMaxCount());
		putState(ValueCountLimit.MAX_COUNT, Integer.valueOf(_maxCount.getMax()));
		putState(UPLOAD, Boolean.valueOf(_uploadValues != null));
		if (_uploadValues != null) {
			putState(UploadSupport.ACCEPT, UploadSupport.acceptAttribute(_elementSpec.getAcceptedTypes()));
			putState(UploadSupport.MAX_UPLOAD_SIZE, Long.valueOf(_maxUploadSize));
		}
		// The values are the element controls; the collection itself is nothing the client draws.
		putState(FieldState.VALUE__PROP, null);
		putState(LAYOUT, _elementSpec.getMultilineRows() > 0 ? LAYOUT_BLOCK : LAYOUT_INLINE);
		putState(ORDERED, Boolean.valueOf(_ordered));
		reconcile();
	}

	/**
	 * Reconciles the elements with the collection the field model now holds.
	 *
	 * @implNote Called for every change of the collection-valued field, so it is written to cost
	 *           nothing where nothing changed: an element whose value is unchanged keeps its model
	 *           and its control, and only a changed length rebuilds the state property holding the
	 *           children. That is what makes an edit of one element - which writes the whole
	 *           collection back - leave every other element alone.
	 */
	@Override
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		reconcile();
	}

	private void reconcile() {
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		int count = values.size();
		_positions = positions(values);

		int kept = Math.min(count, _elementModels.size());
		for (int n = 0; n < kept; n++) {
			ListElementFieldModel element = _elementModels.get(n);
			syncState(element);
			int position = _positions.get(n).intValue();
			element.syncValue(position, values.get(position));
		}
		if (count == _elementModels.size()) {
			return;
		}

		// The controls of the dropped elements listen to their own element models, never to the
		// collection-valued model this reconciliation runs for. None of them is therefore pending
		// in the notification being delivered, and disposing them here cannot reach a control that
		// is torn down while the same notification still carries it.
		List<ReactControl> dropped = new ArrayList<>();
		while (_elementModels.size() > count) {
			int last = _elementModels.size() - 1;
			_elementModels.remove(last);
			dropped.add(_elementControls.remove(last));
		}
		for (int n = _elementModels.size(); n < count; n++) {
			int position = _positions.get(n).intValue();
			createElement(position, values.get(position));
		}
		putState(ELEMENTS, new ArrayList<>(_elementControls));
		for (ReactControl control : dropped) {
			control.cleanupTree();
		}
	}

	/**
	 * The positions of the given values in the order they are displayed in: the places the values
	 * have while the user edits one of them in this control, otherwise the
	 * {@link FieldSpec#inDisplayOrder(Collection) order of the field}.
	 */
	private List<Integer> positions(List<Object> values) {
		List<Integer> edited = _changedPositions;
		if (edited == null && _elementModels.stream().anyMatch(ListElementFieldModel::isWriting)) {
			edited = _positions;
		}
		if (edited != null && edited.size() == values.size()) {
			return edited;
		}
		Map<Object, Deque<Integer>> positions = new IdentityHashMap<>();
		for (int n = 0; n < values.size(); n++) {
			positions.computeIfAbsent(values.get(n), value -> new ArrayDeque<>()).add(Integer.valueOf(n));
		}
		List<Integer> result = new ArrayList<>(values.size());
		for (Object value : _fieldSpec.inDisplayOrder(values)) {
			result.add(positions.get(value).remove());
		}
		return result;
	}

	/**
	 * Stores the given collection, displayed in the given order.
	 *
	 * @param positions
	 *        The position of each displayed value in the given collection.
	 */
	private void store(List<Object> values, List<Integer> positions) {
		_changedPositions = positions;
		try {
			getFieldModel().setValue(values);
		} finally {
			_changedPositions = null;
		}
	}

	/**
	 * Stores the given collection, with the values added at its end displayed after all others.
	 */
	private void storeAdded(List<Object> values) {
		List<Integer> positions = new ArrayList<>(_positions);
		for (int n = positions.size(); n < values.size(); n++) {
			positions.add(Integer.valueOf(n));
		}
		store(values, positions);
	}

	/**
	 * Hands the object on to the control of each value, and describes the values created later as
	 * belonging to it.
	 */
	@Override
	public void ownerChanged(Object owner) {
		_elementSpec.setOwner(owner);
		for (ReactControl control : _elementControls) {
			OwnerDependentDisplay.notifyOwner(control, owner);
		}
	}

	private void createElement(int index, Object value) {
		ListElementFieldModel elementModel = new ListElementFieldModel(getFieldModel(), index, value);
		syncState(elementModel);
		ReactControl control = _elementProvider.createField(getReactContext(), _elementSpec, elementModel);
		_elementModels.add(elementModel);
		_elementControls.add(control);
		if (isAttached()) {
			control.attach();
		}
	}

	/**
	 * Gives a single value the editability and the disabled state of the list.
	 *
	 * <p>
	 * Both are set on every change of either: the effective editability of a
	 * {@link ListElementFieldModel} combines the two, so a value whose editability were set only
	 * while the list changes it would become editable again when the list stops being disabled
	 * while it stays read-only.
	 * </p>
	 *
	 * @implNote The editability is set first, so that a value never turns editable in passing on
	 *           the way to a state in which it is not.
	 */
	private void syncState(ListElementFieldModel element) {
		FieldModel list = getFieldModel();
		element.setEditable(list.isEditable());
		element.setDisabled(list.isDisabled());
	}

	/**
	 * Passes the editability on to the single values.
	 */
	@Override
	protected void setEditable(boolean editable) {
		super.setEditable(editable);
		syncElementStates();
	}

	/**
	 * Passes the disabled state on to the single values, so a disabled list shows each of them as
	 * an inactive input.
	 */
	@Override
	protected void setDisabled(boolean disabled) {
		super.setDisabled(disabled);
		syncElementStates();
	}

	private void syncElementStates() {
		// Called from the super constructor, before the elements exist; the reconciliation at the
		// end of the constructor sets their initial state.
		if (_elementModels == null) {
			return;
		}
		for (ListElementFieldModel element : _elementModels) {
			syncState(element);
		}
	}

	/**
	 * Appends an empty value, which the user then enters into the control that appears for it.
	 *
	 * <p>
	 * Refused where the field already holds the {@link FieldSpec#getMaxCount() maximum number of
	 * values}.
	 * </p>
	 */
	@ReactCommandHandler(CMD_ADD_ELEMENT)
	final void handleAddElement() {
		if (!acceptsClientValue()) {
			return;
		}
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		checkAdd(values.size(), 1);
		values.add(null);
		storeAdded(values);
	}

	/**
	 * Appends the values created from the uploaded files, in the order the client sent them.
	 *
	 * <p>
	 * Ignored where the element provider does not create values from files, see {@link #UPLOAD}.
	 * Refused as a whole where the files are more than the
	 * {@link FieldSpec#getMaxCount() maximum number of values} leaves room for.
	 * </p>
	 */
	@Override
	public DataObject handleUpload(DisplayContext context, Collection<Part> parts) {
		if (_uploadValues == null || !acceptsClientValue()) {
			return null;
		}
		List<BinaryData> files;
		try {
			files = UploadSupport.toBinaryData(parts);
		} catch (IOException ex) {
			Logger.error("Failed to process file upload.", ex, ReactValueListControl.class);
			return null;
		}
		if (files.isEmpty()) {
			return null;
		}
		List<?> created = _uploadValues.createValues(files);
		if (created.isEmpty()) {
			return null;
		}
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		checkAdd(values.size(), created.size());
		values.addAll(created);
		storeAdded(values);
		return null;
	}

	/**
	 * Refuses adding the given number of values to the given number of values the field holds,
	 * where they exceed the {@link FieldSpec#getMaxCount() maximum number of values}.
	 *
	 * @throws TopLogicException
	 *         The problem of {@link ValueCountLimit#checkAdd(int, int)}, shown in the window of the
	 *         control.
	 */
	private void checkAdd(int count, int added) {
		ResKey tooMany = _maxCount.checkAdd(count, added);
		if (tooMany != null) {
			throw new TopLogicException(tooMany);
		}
	}

	/**
	 * The {@link FieldSpec#getMaxUploadSize() limit of the field}, capped by the application-wide
	 * {@link UploadSupport#maxUploadSize() limit}.
	 */
	@Override
	public long maxUploadSize() {
		return _maxUploadSize;
	}

	/**
	 * Drops the value displayed at the position the client names.
	 */
	@ReactCommandHandler(CMD_REMOVE_ELEMENT)
	final void handleRemoveElement(RemoveElementArguments args) {
		if (!acceptsClientValue()) {
			return;
		}
		int index = args.getIndex();
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		if (index < 0 || index >= values.size()) {
			return;
		}
		int removed = _positions.get(index).intValue();
		values.remove(removed);
		List<Integer> positions = new ArrayList<>(_positions.size());
		for (Integer position : _positions) {
			if (position.intValue() != removed) {
				positions.add(position.intValue() > removed ? Integer.valueOf(position.intValue() - 1) : position);
			}
		}
		store(values, positions);
	}

	/**
	 * Moves the value the client names to the position it names, shifting the values in between.
	 *
	 * @implNote The elements are not moved: they keep their position and take over the values that
	 *           are now stored there, which is the same reconciliation a collection rearranged from
	 *           elsewhere goes through.
	 */
	@ReactCommandHandler(CMD_MOVE_ELEMENT)
	final void handleMoveElement(MoveElementArguments args) {
		if (!acceptsClientValue()) {
			return;
		}
		if (!_ordered) {
			return;
		}
		int index = args.getIndex();
		int targetIndex = args.getTargetIndex();
		if (index == targetIndex) {
			return;
		}
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		int count = values.size();
		if (index < 0 || index >= count || targetIndex < 0 || targetIndex >= count) {
			return;
		}
		values.add(targetIndex, values.remove(index));
		getFieldModel().setValue(values);
	}

}
