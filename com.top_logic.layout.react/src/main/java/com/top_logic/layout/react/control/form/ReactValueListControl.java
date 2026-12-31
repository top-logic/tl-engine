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
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import jakarta.servlet.http.Part;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.DisplayContext;
import com.top_logic.layout.form.model.FieldModel;
import com.top_logic.layout.form.model.FieldModelListener;
import com.top_logic.layout.react.I18NConstants;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.UploadHandler;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.RecordedCommand;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.upload.UploadArguments;
import com.top_logic.layout.react.control.upload.UploadSupport;
import com.top_logic.layout.react.field.FieldControlRegistry;
import com.top_logic.layout.react.field.FieldSpec;
import com.top_logic.layout.react.field.ReactFieldControlProvider;
import com.top_logic.layout.react.field.UploadValueFactory;
import com.top_logic.layout.react.state.FieldState;
import com.top_logic.tool.execution.ExecutableState;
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
 * An input the control of a value {@link FieldModel#getInputError() rejects} - a text that is
 * no number - is an error of the field as a whole as well, so that the field is not stored without the
 * rejected input. The field holds what was entered in which value as its
 * {@link FieldModel#getRejectedInput() rejected input}, so that a list created anew for the field shows
 * it again.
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

	/** The displayed values, in display order. */
	private List<Element> _elements = List.of();

	/**
	 * The displayed values after the change this control is making to the collection, {@code null}
	 * while it makes none.
	 */
	private List<Place> _changedPlaces;

	/** The values of the collection before the change this control is making to it. */
	private List<Object> _formerValues;

	/** Reports the input rejected in a value on the field, see {@link #updateInputError()}. */
	private final FieldModelListener _elementListener = new ValidationListener(this::updateInputError);

	/** Drops the rejected inputs with the error of the field, see {@link #followInputError()}. */
	private final FieldModelListener _listListener = new ValidationListener(this::followInputError);

	/** The inputs rejected in the values as reported on the field, {@code null} for none. */
	private RejectedElements _reportedInputs;

	private boolean _discardingInput;

	/** See {@link #setElementCommitListener(Consumer)}. */
	private Consumer<Object> _elementCommitListener;

	/**
	 * Runs an action when the validation of a field changes.
	 */
	private record ValidationListener(Runnable action) implements FieldModelListener {

		@Override
		public void onValueChanged(FieldModel source, Object oldValue, Object newValue) {
			// Only the validation is of interest.
		}

		@Override
		public void onEditabilityChanged(FieldModel source, boolean editable) {
			// Only the validation is of interest.
		}

		@Override
		public void onValidationChanged(FieldModel source) {
			action.run();
		}
	}

	/**
	 * The {@link FieldModel#getRejectedInput() rejected input} of a field edited value by value.
	 *
	 * @param elements
	 *        The inputs rejected in the values, in display order.
	 */
	private record RejectedElements(List<RejectedElement> elements) {

		/** The input rejected in the value at the given position, {@code null} for none. */
		RejectedElement at(int position) {
			return elements.stream().filter(element -> element.position() == position).findFirst().orElse(null);
		}
	}

	/**
	 * An input rejected in one of the values.
	 *
	 * @param position
	 *        The position of the value in the collection.
	 * @param error
	 *        The {@link FieldModel#getInputError() error} of the input.
	 * @param input
	 *        The {@link FieldModel#getRejectedInput() rejected input}.
	 */
	private record RejectedElement(int position, ResKey error, Object input) {
		// Pure data.
	}

	/**
	 * A displayed value.
	 *
	 * @param model
	 *        Addresses the value in the collection, see {@link ListElementFieldModel#getIndex()}.
	 * @param control
	 *        Edits the value; its {@link ReactControl#getID() ID} is the {@link ListedValueArguments#KEY
	 *        key} the client names the value by.
	 */
	private record Element(ListElementFieldModel model, ReactControl control) {
		// Pure data.
	}

	/**
	 * Where a value of a changed collection is displayed: the places are listed in display order.
	 *
	 * @param element
	 *        The element displaying the value, {@code null} for a value that has none yet.
	 * @param position
	 *        The position of the value in the collection.
	 */
	private record Place(Element element, int position) {
		// Pure data.
	}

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
		if (listModel.getRejectedInput() instanceof RejectedElements inputs) {
			// Shown again by the elements created now.
			_reportedInputs = inputs;
		}
		reconcile();
		updateInputError();
		listModel.addListener(_listListener);
	}

	/**
	 * The values as the control of a single value previews them, separated by commas.
	 */
	@Override
	public String formatValue(Object value) {
		String text = FieldControlRegistry.previewText(_fieldSpec, _elementProvider, value);
		return StringServices.isEmpty(text) ? null : text;
	}

	@Override
	protected void onCleanup() {
		getFieldModel().removeListener(_listListener);
		super.onCleanup();
	}

	/**
	 * Registers the listener reporting the collection each time the user has finished typing one of
	 * its values.
	 *
	 * <p>
	 * Any other change the user makes - a value added, dropped, moved or picked - is finished with the
	 * change itself and is not reported here. While a value is typed, {@link #isTyping()} tells the
	 * changes of the collection apart that are not finished yet.
	 * </p>
	 *
	 * @param listener
	 *        Receives the whole collection, {@code null} to stop reporting.
	 *
	 * @see #setCommitListener(Consumer)
	 */
	public void setElementCommitListener(Consumer<Object> listener) {
		_elementCommitListener = listener;
		for (Element element : _elements) {
			updateCommitListener(element.control());
		}
	}

	/**
	 * Whether the change of the collection being announced is a value the user types, whose edit is
	 * reported to the {@link #setElementCommitListener(Consumer) listener} when it is finished.
	 */
	public boolean isTyping() {
		return _elements.stream()
			.anyMatch(element -> element.model().isWriting() && commitsEdits(element.control()));
	}

	private void updateCommitListener(ReactControl control) {
		if (commitsEdits(control)) {
			((ReactFormFieldControl) control).setCommitListener(
				_elementCommitListener == null ? null
					: value -> _elementCommitListener.accept(getFieldModel().getValue()));
		}
	}

	private static boolean commitsEdits(ReactControl control) {
		return control instanceof ReactFormFieldControl field && field.commitsEdits();
	}

	/**
	 * Reports the inputs rejected in the values on the field, with the error of the first one, or
	 * withdraws the reported ones when there is none any longer.
	 */
	private void updateInputError() {
		List<RejectedElement> rejected = _elements.stream().map(Element::model)
			.filter(model -> model.getInputError() != null)
			.map(model -> new RejectedElement(model.getIndex(), model.getInputError(), model.getRejectedInput()))
			.toList();
		RejectedElements inputs = rejected.isEmpty() ? null : new RejectedElements(rejected);
		if (_discardingInput || Objects.equals(inputs, _reportedInputs)) {
			return;
		}
		_reportedInputs = inputs;
		if (inputs == null) {
			getFieldModel().discardRejectedInput();
		} else {
			getFieldModel().rejectInput(rejected.get(0).error(), inputs);
		}
	}

	/**
	 * Drops the inputs rejected in the values when the field does not have the reported error any
	 * longer, because the edit has ended for instance.
	 *
	 * <p>
	 * A change the user makes to the collection in this control ends the input in the value it is
	 * about only. The inputs rejected in the other values are reported again when the control takes
	 * over the changed collection, see {@link #reconcile()}.
	 * </p>
	 */
	private void followInputError() {
		if (_reportedInputs == null || getFieldModel().getInputError() != null) {
			return;
		}
		_reportedInputs = null;
		if (isChanging()) {
			return;
		}
		_discardingInput = true;
		try {
			for (Element element : _elements) {
				element.model().discardRejectedInput();
			}
		} finally {
			_discardingInput = false;
		}
	}

	/**
	 * Reconciles the elements with the collection the field model now holds.
	 *
	 * @implNote Called for every change of the collection-valued field, so it is written to cost
	 *           nothing where nothing changed: a value that stays displayed keeps its model and its
	 *           control, and only added, dropped and rearranged values rebuild the state property
	 *           holding the children. That is what makes an edit of one element - which writes the
	 *           whole collection back - leave every other element alone.
	 */
	@Override
	protected void handleModelValueChanged(FieldModel source, Object oldValue, Object newValue) {
		reconcile();
	}

	/**
	 * Gives each value of the collection its element: the one that displayed it before, a fresh one
	 * for a value that was not displayed.
	 *
	 * <p>
	 * An element never takes over the value of another one, because the client names a value by the
	 * control of its element: a command sent before the client has learned of a change still reaches the value
	 * the user worked on, or none if that value is gone.
	 * </p>
	 */
	private void reconcile() {
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		List<Element> elements = new ArrayList<>(values.size());
		for (Place place : places(values)) {
			int position = place.position();
			Object value = values.get(position);
			Element element = place.element();
			if (element == null) {
				element = createElement(position, value);
			} else {
				syncState(element.model());
				element.model().syncValue(position, value);
			}
			elements.add(element);
		}
		if (elements.equals(_elements)) {
			updateInputError();
			return;
		}

		// The controls of the dropped elements listen to their own element models, never to the
		// collection-valued model this reconciliation runs for. None of them is therefore pending
		// in the notification being delivered, and disposing them here cannot reach a control that
		// is torn down while the same notification still carries it.
		List<Element> dropped = new ArrayList<>(_elements);
		dropped.removeAll(elements);
		_elements = elements;
		putState(ELEMENTS, elements.stream().map(Element::control).collect(Collectors.toList()));
		TeardownScope.run(() -> {
			for (Element element : dropped) {
				element.control().cleanupTree();
			}
			updateInputError();
		});
	}

	/**
	 * The places of the given values in the order they are displayed in: the places the values have
	 * while the user edits one of them in this control, otherwise the
	 * {@link FieldSpec#inDisplayOrder(Collection) order of the field}.
	 *
	 * @implNote The values of a collection changed from elsewhere are matched by equality with the
	 *           displayed ones, because reading the value of an attribute again may answer new but
	 *           equal objects. Each element is taken by one value only, so that equal values have an
	 *           element each.
	 */
	private List<Place> places(List<Object> values) {
		List<Place> edited = _changedPlaces;
		if (edited != null && values.equals(_formerValues)) {
			// The change was refused: every value is where it was.
			edited = currentPlaces();
		} else if (edited == null && isChanging()) {
			edited = currentPlaces();
		}
		if (edited != null && edited.size() == values.size()) {
			return edited;
		}
		Map<Object, Deque<Integer>> positions = new IdentityHashMap<>();
		for (int n = 0; n < values.size(); n++) {
			positions.computeIfAbsent(values.get(n), value -> new ArrayDeque<>()).add(Integer.valueOf(n));
		}
		Map<Object, Deque<Element>> displayed = new HashMap<>();
		for (Element element : _elements) {
			displayed.computeIfAbsent(element.model().getValue(), value -> new ArrayDeque<>()).add(element);
		}
		List<Place> result = new ArrayList<>(values.size());
		for (Object value : _fieldSpec.inDisplayOrder(values)) {
			Deque<Element> candidates = displayed.get(value);
			Element element = candidates == null ? null : candidates.poll();
			result.add(new Place(element, positions.get(value).remove().intValue()));
		}
		return result;
	}

	/**
	 * Whether the user is changing the collection in this control.
	 */
	private boolean isChanging() {
		return _changedPlaces != null || _elements.stream().anyMatch(element -> element.model().isWriting());
	}

	/** The places of the displayed values. */
	private List<Place> currentPlaces() {
		List<Place> result = new ArrayList<>(_elements.size());
		for (Element element : _elements) {
			result.add(new Place(element, element.model().getIndex()));
		}
		return result;
	}

	/**
	 * Stores the given collection, displayed at the given places.
	 */
	private void store(List<Object> values, List<Place> places) {
		_formerValues = ListElementFieldModel.elementsOf(getFieldModel());
		_changedPlaces = places;
		try {
			getFieldModel().setValue(values);
		} finally {
			_changedPlaces = null;
			_formerValues = null;
		}
	}

	/**
	 * Stores the given collection, with the values added at its end displayed after all others.
	 */
	private void storeAdded(List<Object> values) {
		List<Place> places = currentPlaces();
		for (int n = places.size(); n < values.size(); n++) {
			places.add(new Place(null, n));
		}
		store(values, places);
	}

	/**
	 * The display position of the value with the given {@link ListedValueArguments#KEY key}, a
	 * negative number if none is displayed under it.
	 */
	private int displayPosition(String key) {
		for (int n = 0; n < _elements.size(); n++) {
			if (_elements.get(n).control().getID().equals(key)) {
				return n;
			}
		}
		return ListedValueArguments.NO_INDEX;
	}

	/**
	 * Hands the object on to the control of each value, and describes the values created later as
	 * belonging to it.
	 */
	@Override
	public void ownerChanged(Object owner) {
		_elementSpec.setOwner(owner);
		for (Element element : _elements) {
			OwnerDependentDisplay.notifyOwner(element.control(), owner);
		}
	}

	private Element createElement(int index, Object value) {
		ListElementFieldModel elementModel = new ListElementFieldModel(getFieldModel(), index, value);
		syncState(elementModel);
		RejectedElement rejected = _reportedInputs == null ? null : _reportedInputs.at(index);
		if (rejected != null) {
			elementModel.rejectInput(rejected.error(), rejected.input());
		}
		elementModel.addListener(_elementListener);
		ReactControl control = _elementProvider.createField(getReactContext(), _elementSpec, elementModel);
		if (_elementCommitListener != null) {
			updateCommitListener(control);
		}
		if (isAttached()) {
			control.attach();
		}
		return new Element(elementModel, control);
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
		if (_elements == null) {
			return;
		}
		for (Element element : _elements) {
			syncState(element.model());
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
			UploadSupport.addFailure(new TopLogicException(I18NConstants.FILE_UPLOAD_FAILED));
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

	@Override
	public ExecutableState scriptingCommandState(String command) {
		if (UploadArguments.COMMAND_NAME.equals(command) && _uploadValues == null) {
			return ExecutableState.NOT_EXEC_HIDDEN;
		}
		return super.scriptingCommandState(command);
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
	 * Drops the value the client names.
	 */
	@ReactCommandHandler(CMD_REMOVE_ELEMENT)
	final void handleRemoveElement(RemoveElementArguments args) {
		if (!acceptsClientValue()) {
			return;
		}
		int index = ListedValueArguments.position(args, this::displayPosition);
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		if (index < 0 || index >= values.size()) {
			return;
		}
		List<Place> places = currentPlaces();
		int removed = places.remove(index).position();
		values.remove(removed);
		places.replaceAll(
			place -> place.position() > removed ? new Place(place.element(), place.position() - 1) : place);
		store(values, places);
	}

	/**
	 * Moves the value the client names to the position it names, shifting the values in between.
	 */
	@ReactCommandHandler(CMD_MOVE_ELEMENT)
	final void handleMoveElement(MoveElementArguments args) {
		if (!acceptsClientValue()) {
			return;
		}
		if (!_ordered) {
			return;
		}
		int index = ListedValueArguments.position(args, this::displayPosition);
		int targetIndex = args.getTargetIndex();
		if (index == targetIndex) {
			return;
		}
		List<Object> values = ListElementFieldModel.elementsOf(getFieldModel());
		int count = values.size();
		if (index < 0 || index >= count || targetIndex < 0 || targetIndex >= count) {
			return;
		}
		// An ordered field displays the values in the order of the collection.
		values.add(targetIndex, values.remove(index));
		List<Element> elements = new ArrayList<>(_elements);
		elements.add(targetIndex, elements.remove(index));
		List<Place> places = new ArrayList<>(count);
		for (int n = 0; n < count; n++) {
			places.add(new Place(elements.get(n), n));
		}
		store(values, places);
	}

	/**
	 * Names the value a command works on by its position, since its key holds only for this control.
	 */
	@Override
	public RecordedCommand recordCommand(String command, Map<String, Object> arguments) {
		RecordedCommand recorded = super.recordCommand(command, arguments);
		ListedValueArguments.recordPosition(recorded.command(), this::displayPosition);
		return recorded;
	}

}
