/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;

import com.top_logic.basic.listener.Registration;
import com.top_logic.dob.identifier.ObjectKey;
import com.top_logic.knowledge.objects.KnowledgeItem;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.channel.ChannelInputs;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.model.TLObject;
import com.top_logic.model.TLStructuredType;
import com.top_logic.model.listen.ModelChangeEvent;
import com.top_logic.model.listen.ModelListener;
import com.top_logic.model.listen.ModelScope;
import com.top_logic.model.listen.SeenRevision;
import com.top_logic.table.impl.ListRowSource;

/**
 * Keeps a displayed element list in sync with the persistent model: observes object changes via
 * {@link ModelScope} and input changes via {@link ViewChannel}, and on any relevant change re-runs
 * the element function and pushes the fresh elements into a sink (typically a
 * {@link ListRowSource}, but any consumer of the element list works).
 *
 * <p>
 * Listeners are registered only for the observed types (to catch creates), the currently displayed
 * persistent objects (to catch their updates / deletes) and the input channels, so any received
 * notification simply means "re-evaluate". The persistent objects the channels hold are observed
 * as well, see {@link ChannelObjectObserver} and below.
 * </p>
 *
 * <p>
 * What an input change triggers depends on the channel:
 * </p>
 * <ul>
 * <li>A change of a {@link #withRowIndependentInputs(Collection) row-independent input} - a channel
 * the element function receives but whose value cannot change the elements, such as the selection of
 * the very table displaying them - re-evaluates nothing; it only runs the
 * {@link #onInputsChanged(Collection, Runnable) inputs-changed handler}.</li>
 * <li>A change of an input {@link #onInputsChanged(Collection, Runnable) declared to the handler}
 * re-evaluates the elements; elements equal to the ones at hand are not delivered, the handler runs
 * instead.</li>
 * <li>A change of any other input re-evaluates the elements and delivers them to the sink, even
 * where they equal the ones at hand: what the display builds from the elements may read that
 * input.</li>
 * <li>A change of a {@link #withCellInputs(Collection) cell input} - a channel the element function
 * does not receive, but what the display builds from the elements reads - re-evaluates nothing and
 * delivers the elements at hand to the sink again.</li>
 * <li>A model change re-evaluates the elements and delivers them in any case, even where they equal
 * the ones at hand: the displayed objects themselves may have changed.</li>
 * </ul>
 *
 * <p>
 * A change of a persistent object held by a channel - the channel keeps its value, but an attribute
 * of the object it points to is edited - is answered as a change of that channel's value would be,
 * except for an ordinary input: there it counts as a model change, which delivers the elements even
 * where they equal the ones at hand, since what the display builds from them may read the changed
 * attribute. So the elements of a table computed from the attributes of its input object follow an
 * edit of that object without any {@link ObservedTypes observed type}.
 * </p>
 *
 * <p>
 * The elements never contain a deleted object, whatever the order in which the channels and the
 * objects announce a deletion: the element function receives the values of the channels without the
 * deleted objects they still hold, a deleted object it yields is left out, and those among the
 * elements at hand are dropped before the display is told about a change that does not read the
 * elements again. Such a change then delivers the elements that are left to the sink, also where
 * only the inputs-changed handler would run otherwise, which runs afterwards. A display drawing the
 * elements again for a change the observer does not follow has them dropped by
 * {@link #dropDeletedElements()} before. Only an element that is itself an object can be deleted: a
 * value holding a deleted object is delivered as it is.
 * </p>
 *
 * <p>
 * The element function receives the values of all input channels in their declared order, the
 * row-independent ones included.
 * </p>
 *
 * @param <R>
 *        The element business object type.
 */
public class RowSourceObserver<R> implements ModelListener, ViewChannel.ChannelListener {

	private final Function<Object[], Collection<?>> _rowFunction;

	private final Set<TLStructuredType> _observedTypes;

	private final List<ViewChannel> _inputChannels;

	private final Consumer<List<R>> _sink;

	/** @see #withRowIndependentInputs(Collection) */
	private Set<ViewChannel> _rowIndependentInputs = Set.of();

	/** @see #withCellInputs(Collection) */
	private List<ViewChannel> _cellInputs = List.of();

	/** @see #onInputsChanged(Collection, Runnable) */
	private Set<ViewChannel> _handledInputs = Set.of();

	/** @see #onInputsChanged(Collection, Runnable) */
	private Runnable _onInputsChanged;

	/**
	 * The values the display was computed with, {@code null} once the observation began.
	 *
	 * @see #withDisplayedInputs(DisplayedInputs)
	 */
	private DisplayedInputs _displayedInputs;

	/**
	 * The registrations observing the persistent objects among {@link #_elements}, one per object.
	 */
	private final Map<ObjectKey, Registration> _objectRegistrations = new HashMap<>();

	/**
	 * The registrations on the {@link #_observedTypes}, the {@link #_inputChannels} and the
	 * {@link #_cellInputs}.
	 */
	private final List<Registration> _registrations = new ArrayList<>();

	/**
	 * Observers of the objects held by the input channels that the elements depend on, by the
	 * {@link #withRowIndependentInputs(Collection) row-independent inputs} and by the
	 * {@link #withCellInputs(Collection) cell inputs}; created when the observation begins for the
	 * first time, when the roles of the channels are known.
	 */
	private List<ChannelObjectObserver> _channelObjectObservers;

	/** The currently displayed elements, whose updates / deletes are observed. */
	private List<R> _elements;

	private ModelScope _scope;

	private boolean _attached;

	/** Whether the observation was stopped and has not begun again. */
	private boolean _suspended;

	/** The state of the objects the display was built from. */
	private final SeenRevision _builtFrom = new SeenRevision();

	/**
	 * Creates a {@link RowSourceObserver} pushing fresh elements into a {@link ListRowSource}.
	 *
	 * @param source
	 *        The row source to refresh.
	 * @param rowFunction
	 *        Computes the row objects from the input channel values.
	 * @param observedTypes
	 *        Types whose creates trigger a refresh (empty disables create detection).
	 * @param inputChannels
	 *        Input channels whose changes trigger a refresh.
	 * @param onChange
	 *        Run after the source has been refreshed (e.g. to rebuild the control's state).
	 */
	public RowSourceObserver(ListRowSource<R> source, Function<Object[], Collection<?>> rowFunction,
			Set<TLStructuredType> observedTypes, List<ViewChannel> inputChannels, Runnable onChange) {
		this(new ArrayList<>(source.elements()), rowFunction, observedTypes, inputChannels,
			elements -> {
				source.setElements(elements);
				onChange.run();
			});
	}

	/**
	 * Creates a {@link RowSourceObserver} pushing fresh elements into an arbitrary sink.
	 *
	 * @param initialElements
	 *        The elements displayed at construction time, whose updates / deletes are observed
	 *        until the first re-evaluation.
	 * @param rowFunction
	 *        Computes the element objects from the input channel values.
	 * @param observedTypes
	 *        Types whose creates trigger a refresh (empty disables create detection).
	 * @param inputChannels
	 *        Input channels whose changes trigger a refresh.
	 * @param sink
	 *        Receives the fresh element list after each re-evaluation.
	 */
	public RowSourceObserver(List<R> initialElements, Function<Object[], Collection<?>> rowFunction,
			Set<TLStructuredType> observedTypes, List<ViewChannel> inputChannels, Consumer<List<R>> sink) {
		_elements = new ArrayList<>(initialElements);
		_rowFunction = rowFunction;
		_observedTypes = observedTypes;
		_inputChannels = inputChannels;
		_sink = sink;
	}

	/**
	 * Declares input channels whose changes cannot change the elements.
	 *
	 * <p>
	 * A change of such a channel does not re-evaluate the element function and leaves the elements
	 * as they are, except for the deleted objects among them; it only runs the
	 * {@link #onInputsChanged(Collection, Runnable) inputs-changed handler}, so it
	 * counts among the channels declared to the handler in any case. The element function still
	 * receives the channel's value at its declared position. A channel that is not among the input
	 * channels is ignored.
	 * </p>
	 *
	 * @param channels
	 *        Input channels the elements do not depend on, e.g. the selection channel of the table
	 *        displaying the elements.
	 * @return This instance, for call chaining.
	 */
	public RowSourceObserver<R> withRowIndependentInputs(Collection<? extends ViewChannel> channels) {
		_rowIndependentInputs = new HashSet<>(channels);
		return this;
	}

	/**
	 * Declares channels the element function does not receive, but what the display builds from
	 * the elements reads, e.g. the channels only the columns of a table read.
	 *
	 * <p>
	 * A change of such a channel cannot change the elements, so the element function is not
	 * evaluated again; the elements at hand are delivered to the sink again, so that the display
	 * builds anew what it builds from them. A channel that is among the input channels is
	 * followed as an input channel and ignored here.
	 * </p>
	 *
	 * @param channels
	 *        The channels whose changes deliver the elements at hand again.
	 * @return This instance, for call chaining.
	 */
	public RowSourceObserver<R> withCellInputs(Collection<? extends ViewChannel> channels) {
		List<ViewChannel> cellInputs = new ArrayList<>();
		for (ViewChannel channel : channels) {
			if (!_inputChannels.contains(channel) && !cellInputs.contains(channel)) {
				cellInputs.add(channel);
			}
		}
		_cellInputs = cellInputs;
		return this;
	}

	/**
	 * Sets what to run when one of the given inputs changed but the elements did not.
	 *
	 * <p>
	 * The handler runs after a change of a {@link #withRowIndependentInputs(Collection)
	 * row-independent input}, and after a change of one of the given channels that yields elements
	 * equal to the ones at hand - which are then not delivered to the sink. It takes up what
	 * depends on the inputs apart from the elements themselves, e.g. criteria of filters or CSS
	 * classes of rows. A change of any other input delivers the elements in any case, equal or not:
	 * the given channels are the ones nothing the display builds from the elements reads.
	 * </p>
	 *
	 * @param channels
	 *        The input channels whose change with equal elements only runs the handler. A channel
	 *        that is not among the input channels is ignored.
	 * @param handler
	 *        What to run, {@code null} for nothing.
	 * @return This instance, for call chaining.
	 */
	public RowSourceObserver<R> onInputsChanged(Collection<? extends ViewChannel> channels, Runnable handler) {
		_handledInputs = new HashSet<>(channels);
		_onInputsChanged = handler;
		return this;
	}

	/**
	 * Declares that the display computes something from the inputs apart from the elements.
	 *
	 * <p>
	 * When the observation begins for the first time, an input that changed since the given values
	 * were read is answered as its change is answered while the observation runs, though the elements
	 * stay equal. Without this declaration, such an input is taken up only through the elements.
	 * </p>
	 *
	 * @param displayedInputs
	 *        The values the display was computed with, of all channels this instance follows.
	 * @return This instance, for call chaining.
	 */
	public RowSourceObserver<R> withDisplayedInputs(DisplayedInputs displayedInputs) {
		_displayedInputs = displayedInputs;
		return this;
	}

	/**
	 * Begins observing on the given {@link ModelScope}, and re-reads the elements.
	 *
	 * <p>
	 * The elements are re-read because what happened before the observation began is unknown here: an
	 * object created, an input channel written - a channel bound to the URL taking up the value a
	 * deep link carries, for instance - between the construction of the observer and this call
	 * reached no listener, so the elements at hand describe a state that may already be gone. Elements
	 * equal to the ones at hand are delivered only where a
	 * {@link #withDisplayedInputs(DisplayedInputs) declared} input changed meanwhile.
	 * </p>
	 *
	 * <p>
	 * An observation that resumes - one that was stopped by {@link #detach()} - delivers the elements
	 * it read in any case, even where they are the ones at hand: the objects in that list are the
	 * ones nobody followed while the display was suspended, so what they carry is unknown and the
	 * display rebuilds from them. So does an observation that begins after objects were
	 * {@link SeenRevision#isOutdated() stored} since this instance was created: the display was
	 * built from objects nobody followed until now.
	 * </p>
	 *
	 * @param scope
	 *        The scope the model listeners are registered on.
	 */
	public void attach(ModelScope scope) {
		if (_attached) {
			return;
		}
		_attached = true;
		_scope = scope;
		registerObjectListeners();
		registerTypeListeners();
		registerChannelListeners();
		for (ChannelObjectObserver observer : channelObjectObservers()) {
			observer.attach(scope);
		}
		catchUp();
	}

	/**
	 * The observers of the objects held by the channels, one for each role a channel plays.
	 */
	private List<ChannelObjectObserver> channelObjectObservers() {
		if (_channelObjectObservers == null) {
			List<ViewChannel> rowInputs = new ArrayList<>(_inputChannels);
			rowInputs.removeAll(_rowIndependentInputs);
			List<ViewChannel> rowIndependentInputs = new ArrayList<>(_inputChannels);
			rowIndependentInputs.retainAll(_rowIndependentInputs);

			_channelObjectObservers = List.of(
				new ChannelObjectObserver(rowInputs, Set.of(), this::inputObjectChanged),
				new ChannelObjectObserver(rowIndependentInputs, Set.of(), this::rowIndependentObjectChanged),
				new ChannelObjectObserver(_cellInputs, Set.of(), this::cellInputObjectChanged));
		}
		return _channelObjectObservers;
	}

	/**
	 * Observes while the given control is displayed: begins the observation on the
	 * {@link com.top_logic.layout.react.ReactContext#getModelScope() model scope} of the control
	 * whenever it is {@link ReactControl#addAttachListener(Runnable) attached}, and stops it whenever
	 * it is {@link ReactControl#addDetachListener(Runnable) detached}.
	 *
	 * <p>
	 * A control that is not displayed - the inactive child of a tab bar, a field of a hidden part of
	 * a form - does not follow the model, and catches up with it as soon as it is displayed again,
	 * see {@link #attach(ModelScope)}.
	 * </p>
	 *
	 * @param control
	 *        The control displaying the elements.
	 * @return This instance, for call chaining.
	 */
	public RowSourceObserver<R> observeWhileAttached(ReactControl control) {
		control.addAttachListener(() -> attach(control.getReactContext().getModelScope()));
		control.addDetachListener(this::detach);
		return this;
	}

	/**
	 * Re-evaluates the elements, and delivers them only where they differ from the ones at hand.
	 *
	 * <p>
	 * For an owner that knows of a change this instance does not observe: elements computed from
	 * other objects than those displayed and those the input channels hold. Without effect while
	 * nothing is observed.
	 * </p>
	 */
	public void recheck() {
		if (!_attached) {
			return;
		}
		List<R> elements = readElements();
		if (elements.equals(_elements)) {
			return;
		}
		replaceElements(elements);
		_sink.accept(elements);
	}

	/**
	 * Removes all listeners (called on cleanup).
	 */
	public void detach() {
		if (!_attached) {
			return;
		}
		_attached = false;
		_suspended = true;
		deregisterObjectListeners();
		for (ChannelObjectObserver observer : _channelObjectObservers) {
			observer.detach();
		}
		for (Registration registration : _registrations) {
			registration.dispose();
		}
		_registrations.clear();
		_scope = null;
	}

	@Override
	public void notifyChange(ModelChangeEvent event) {
		reEvaluate();
	}

	@Override
	public void handleNewValue(ViewChannel sender, Object oldValue, Object newValue) {
		if (_cellInputs.contains(sender)) {
			cellInputsChanged();
			return;
		}
		if (_rowIndependentInputs.contains(sender)) {
			inputsChanged();
			return;
		}
		List<R> elements = readElements();
		if (isHandled(sender) && elements.equals(_elements)) {
			inputsChanged();
			return;
		}
		replaceElements(elements);
		_sink.accept(elements);
	}

	/**
	 * An object held by an input the elements depend on changed: the elements are re-evaluated and
	 * delivered as for a model change.
	 */
	private void inputObjectChanged(ModelChangeEvent event) {
		if (!_attached) {
			return;
		}
		reEvaluate();
	}

	/**
	 * An object held by a {@link #withRowIndependentInputs(Collection) row-independent input}
	 * changed: as for a change of its value, only the inputs-changed handler runs.
	 */
	private void rowIndependentObjectChanged(ModelChangeEvent event) {
		if (!_attached) {
			return;
		}
		inputsChanged();
	}

	/**
	 * An object held by a {@link #withCellInputs(Collection) cell input} changed: as for a change of
	 * its value, the elements at hand are delivered again.
	 */
	private void cellInputObjectChanged(ModelChangeEvent event) {
		if (!_attached) {
			return;
		}
		cellInputsChanged();
	}

	/**
	 * Delivers the elements at hand again, without those deleted meanwhile.
	 */
	private void cellInputsChanged() {
		dropDeleted();
		_sink.accept(_elements);
	}

	/**
	 * Runs the {@link #onInputsChanged(Collection, Runnable) inputs-changed handler}, if any, after
	 * delivering the elements that are left where some of them were deleted.
	 */
	private void inputsChanged() {
		dropDeletedElements();
		if (_onInputsChanged != null) {
			_onInputsChanged.run();
		}
	}

	/**
	 * Drops the deleted objects among the elements at hand, and delivers the elements that are left
	 * if there were any.
	 *
	 * <p>
	 * To be called before the display draws the elements again for a reason this observer does not
	 * know, while the deletion may not have been reported yet.
	 * </p>
	 */
	public void dropDeletedElements() {
		if (dropDeleted()) {
			_sink.accept(_elements);
		}
	}

	/**
	 * Drops the deleted objects among the elements at hand.
	 *
	 * @return Whether there were any.
	 */
	private boolean dropDeleted() {
		List<R> remaining = withoutDeleted(_elements);
		if (remaining == _elements) {
			return false;
		}
		replaceElements(remaining);
		return true;
	}

	/**
	 * The given elements without the deleted objects among them, the same list if there are none.
	 */
	@SuppressWarnings("unchecked")
	private static <T> List<T> withoutDeleted(List<T> elements) {
		return (List<T>) DeletedObjects.withoutDeleted(elements);
	}

	private void reEvaluate() {
		List<R> elements = readElements();
		replaceElements(elements);
		_sink.accept(elements);
	}

	/**
	 * Re-reads the elements and delivers them where they differ from the ones at hand, where the
	 * display reads an input that changed since it was
	 * {@link #withDisplayedInputs(DisplayedInputs) computed}, and in any case where the observation
	 * resumes or objects were stored since the display was built.
	 *
	 * <p>
	 * Silent for an observation beginning on an unchanged list right after the display was built:
	 * nothing was missed then, and there is nothing to rebuild. Otherwise, an equal list says nothing
	 * about the objects in it - every change they saw while nobody followed them passed unnoticed -
	 * so their list is delivered as it is read.
	 * </p>
	 */
	private void catchUp() {
		boolean unfollowed = _suspended || _builtFrom.isOutdated();
		_suspended = false;
		Set<ViewChannel> changedInputs = inputsChangedBefore();
		List<R> elements = readElements();
		if (!unfollowed && elements.equals(_elements)
			&& changedInputs.stream().allMatch(this::isHandled)) {
			if (!changedInputs.isEmpty()) {
				inputsChanged();
			}
			return;
		}
		replaceElements(elements);
		_sink.accept(elements);
	}

	/**
	 * Whether a change of the given channel that leaves the elements equal only runs the
	 * {@link #onInputsChanged(Collection, Runnable) inputs-changed handler}.
	 */
	private boolean isHandled(ViewChannel channel) {
		return _rowIndependentInputs.contains(channel) || _handledInputs.contains(channel);
	}

	/**
	 * The channels that changed since the display was computed, empty where the display did not
	 * {@link #withDisplayedInputs(DisplayedInputs) declare} the values it was computed with, and for
	 * an observation that began before.
	 */
	private Set<ViewChannel> inputsChangedBefore() {
		DisplayedInputs displayedInputs = _displayedInputs;
		_displayedInputs = null;
		return displayedInputs == null ? Set.of() : displayedInputs.changed();
	}

	/**
	 * The elements the element function yields for the current input values, without the deleted
	 * objects an input still holds that has not announced its new value yet.
	 */
	private List<R> readElements() {
		Collection<?> rows = _rowFunction.apply(readChannelValues());
		List<R> elements = new ArrayList<>(rows.size());
		for (Object row : rows) {
			@SuppressWarnings("unchecked")
			R element = (R) row;
			elements.add(element);
		}
		return withoutDeleted(elements);
	}

	/**
	 * Makes the given elements the observed ones.
	 */
	private void replaceElements(List<R> elements) {
		deregisterObjectListeners();
		_elements = elements;
		if (_attached) {
			registerObjectListeners();
		}
	}

	private void registerObjectListeners() {
		for (Object row : _elements) {
			if (isObservable(row)) {
				TLObject object = (TLObject) row;
				ObjectKey key = key(object);
				if (key != null && !_objectRegistrations.containsKey(key)) {
					_objectRegistrations.put(key, _scope.addModelListener(object, this));
				}
			}
		}
	}

	private void deregisterObjectListeners() {
		for (Registration registration : _objectRegistrations.values()) {
			registration.dispose();
		}
		_objectRegistrations.clear();
	}

	/**
	 * Whether changes of the given element can be observed: it is a persistent object.
	 *
	 * <p>
	 * A transient object has no identity in the persistency layer and therefore no changes anyone
	 * could be notified of - it changes only where the display that holds it changes it.
	 * </p>
	 */
	private static boolean isObservable(Object row) {
		return row instanceof TLObject object && !object.tTransient();
	}

	private void registerTypeListeners() {
		for (TLStructuredType type : _observedTypes) {
			_registrations.add(_scope.addModelListener(type, this));
		}
	}

	private void registerChannelListeners() {
		for (ViewChannel channel : _inputChannels) {
			_registrations.add(channel.addListener(this));
		}
		for (ViewChannel channel : _cellInputs) {
			_registrations.add(channel.addListener(this));
		}
	}

	private Object[] readChannelValues() {
		return ChannelInputs.aliveArguments(_inputChannels);
	}

	private static ObjectKey key(TLObject object) {
		KnowledgeItem item = object.tHandle();
		return item != null ? item.tId() : null;
	}

}
