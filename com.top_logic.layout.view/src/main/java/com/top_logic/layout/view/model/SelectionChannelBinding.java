/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.overlay.ContextMenuTarget;
import com.top_logic.layout.view.channel.DeletedObjects;
import com.top_logic.layout.view.channel.ViewChannel;

/**
 * Two-way binding between the selection a selector displays and a {@link ViewChannel}.
 *
 * <p>
 * The channel is the shared selection: several selectors, a detail panel and a command's
 * executability can all be bound to the same one. A selector is therefore only one of its writers,
 * and it writes it in exactly three situations:
 * </p>
 *
 * <ul>
 * <li>The selection changed in the selector itself (the user picked an element): one selected key
 * is written as that object, several as the {@link Set} of keys, none as the
 * {@link #noSelectionValue() value of no selection}, <code>null</code> by default.</li>
 * <li>A key this selector displayed as selected is gone after a {@link #refreshed() refresh} of its
 * elements - deleted, filtered away by a changed input, no longer matching the element criterion.
 * The value names something nobody can see any more, so the surviving selection is written in its
 * place: the one key that is left as that object, several as the {@link Set} of them, none as
 * <code>null</code>.</li>
 * <li>The value names a key this selector has an element for, but {@link #refusedKeys(Set) refuses}
 * to select - whoever wrote it, or because the selector refuses an element it displayed as selected
 * since a change of its data or its inputs. The value is written again without exactly the refused
 * objects, see below.</li>
 * </ul>
 *
 * <p>
 * The keys of the elements and the objects on the channel are related by {@link ChannelObjects};
 * unless the subclass says otherwise, a key stands for itself. All that this class says about the
 * keys of a channel value means the keys of the elements its objects stand for. An element without
 * representation on the channel is left out of what is written, and a channel value not naming it
 * does not take it out of the selection.
 * </p>
 *
 * <p>
 * The elements of a selector are its data, not the part of it the selector currently shows: an
 * element a filter hides, or one inside a collapsed group, is still an element of the selector. It
 * takes a channel value naming it as its selection, and keeps that selection as long as it is part
 * of the data - which it shows once it is visible again. Only an element gone from the data gives
 * the selection up.
 * </p>
 *
 * <p>
 * A value the selector merely does not have an element for means no more than "nothing selected
 * here": the selector shows no selection and leaves the channel alone. Clearing it would destroy
 * what another writer put there - the element a second selector over a different set of elements
 * selected, or the object a create command wrote before this selector's elements caught up with it.
 * </p>
 *
 * <p>
 * A value that is a {@link Collection} is the selection of several elements. A selector that
 * {@link #canDisplaySeveral() can show several} selected elements displays the ones it has for
 * those keys and ignores the rest - a collection none of whose keys it has is "nothing selected
 * here" like any other foreign value, and leaves the channel alone. A selector showing a single
 * selected element displays the element of a collection naming exactly one, but cannot display one
 * naming several at all: it shows no selection and leaves the channel alone for the same reason.
 * </p>
 *
 * <p>
 * An element the selector {@link #refusedKeys(Set) refuses} to select is displayed as part of no
 * selection, and its object is taken out of the channel value: a single one leaves
 * <code>null</code>, one of several the others - also those the selector has no element for, which
 * are not its to remove, and also where the selector shows a single selected element only. The
 * channel is written once the notification telling about the value has completed, so that all its
 * listeners end up with the reduced value. A channel that cannot be written, or refuses the write
 * for unsaved changes, keeps its value; the selector displays it as if it did not name the refused
 * elements.
 * </p>
 *
 * <p>
 * A selector that {@link #keepsUndisplayedSelection() keeps the undisplayed selection} - a diagram
 * showing only some of the objects another selector lists - treats the channel value as two parts:
 * the keys it has an element for, and the rest. It only ever changes the first part: a refresh
 * drops the vanished keys it displayed, and a selection made in it incrementally (a click with a
 * modifier key, see {@link #selectionChanged(Set, boolean)}) adds or removes its own keys. The rest
 * stays on the channel, unless it names a deleted object, and is only replaced by a selection that
 * replaces the whole selection (a plain click).
 * </p>
 *
 * <p>
 * A channel drops an object it holds once that object is deleted (see
 * {@link com.top_logic.layout.view.channel.DefaultViewChannel}): the value then is the displayed
 * selection without the deleted keys - <code>null</code> where nothing else was selected. That value
 * announces the deletion, it asks for no selection: the selector keeps its selection and the
 * memory of the keys it displayed (see {@link DeletedObjects#dropsDeletedOnly(Collection, Object)}),
 * and the {@link #refreshed() refresh} removing the deleted elements writes what survives. The same
 * value written by another writer asks for it (see {@link ViewChannel#isRequested()}) and is
 * displayed.
 * </p>
 *
 * <p>
 * The selector's own echo of an applied channel value never writes the channel back: a
 * {@link #selectionChanged(Set)} reported while the value is being applied is not a selection made
 * in the selector.
 * </p>
 *
 * <p>
 * A write the channel refuses - unsaved changes in a form the selection would replace - propagates
 * out of the selector's selection push, which restores the selection it displayed before. The
 * binding therefore records the displayed keys only once the write has gone through, so what it
 * remembers is what the selector shows.
 * </p>
 *
 * <p>
 * A subclass connects the binding to its selector: it stores the selector and registers its
 * selection listener in its constructor and calls {@link #attach()} as the last statement there -
 * the binding reads the selector from {@link #attach()} on, so the subclass' fields must hold it by
 * then. {@link #detach()} gives the listener back up.
 * </p>
 */
public abstract class SelectionChannelBinding {

	private final ViewChannel _channel;

	private final ChannelObjects _channelObjects;

	private final RefusedObjects _refused;

	/** The registration on the {@link #_channel}, while {@link #attach() attached}. */
	private Registration _channelRegistration = Registration.NONE;

	/**
	 * Whether a channel value is currently being applied, so the selector's echo is not written
	 * back.
	 */
	private boolean _applyingFromChannel;

	/** The keys the selector last displayed as selected. */
	private Set<Object> _displayedKeys = Set.of();

	/**
	 * Creates a {@link SelectionChannelBinding} whose keys stand for themselves on the channel.
	 *
	 * @param channel
	 *        The channel holding the selection.
	 */
	protected SelectionChannelBinding(ViewChannel channel) {
		this(channel, ChannelObjects.IDENTITY);
	}

	/**
	 * Creates a {@link SelectionChannelBinding}.
	 *
	 * @param channel
	 *        The channel holding the selection.
	 * @param channelObjects
	 *        How the keys of the elements are represented on the channel.
	 */
	protected SelectionChannelBinding(ViewChannel channel, ChannelObjects channelObjects) {
		_channel = channel;
		_channelObjects = channelObjects;
		_refused = new RefusedObjects(channel, channelObjects, this::refusedKeys);
	}

	/**
	 * Starts listening to the channel and displays its current value.
	 *
	 * <p>
	 * To be called as the last statement of the subclass constructor, once the selector is
	 * reachable through {@link #getSelectedKeys()}, {@link #displaySelection(Set)} and
	 * {@link #canDisplaySeveral()}.
	 * </p>
	 */
	protected final void attach() {
		_channelRegistration = _channel.addListener((sender, oldValue, newValue) -> applyChannelValue());

		applyChannelValue();
	}

	/**
	 * Re-establishes the binding after the selector's elements have been refreshed.
	 *
	 * <p>
	 * To be called by the owner of the selector directly after the refresh: the channel value is
	 * applied again, so an element that appears only now (the just-created object the channel
	 * already names) is selected; and when an element this selector displayed as selected is no
	 * longer among its elements, the surviving selection is written to the channel -
	 * <code>null</code> when nothing of it is left. A channel that cannot be written keeps its
	 * value.
	 * </p>
	 *
	 * <p>
	 * To be called as well after the answer of {@link #refusedKeys(Set)} may have changed: an
	 * element that is refused now leaves the selection and the channel, which keeps everything else.
	 * </p>
	 */
	public void refreshed() {
		// The refresh has silently dropped vanished keys from the selector's selection, so what the
		// selector still holds tells which of the displayed elements survived. The refresh itself
		// does not report a selection change, hence the last reported selection is the one
		// displayed before it.
		Set<Object> displayedBefore = _displayedKeys;
		Set<Object> survivors = new LinkedHashSet<>(getSelectedKeys());
		if (survivors.removeAll(_refused.among(survivors))) {
			display(survivors);
		}
		Set<Object> dropped = new LinkedHashSet<>(displayedBefore);
		dropped.removeAll(survivors);
		// An element still there, but refused, is taken out of the value when the value is applied.
		dropped.removeAll(_refused.among(dropped));
		boolean displayedElementGone = !dropped.isEmpty();
		_displayedKeys = survivors;

		// The part of the value this selector did not display before is not its to adjust, unless
		// it names deleted objects.
		Set<Object> undisplayed = new LinkedHashSet<>();
		boolean deletedKept = false;
		if (keepsUndisplayedSelection()) {
			for (Object key : channelKeys()) {
				if (displayedBefore.contains(key)) {
					continue;
				}
				if (DeletedObjects.isDeleted(key)) {
					deletedKept = true;
				} else {
					undisplayed.add(key);
				}
			}
		}

		if ((displayedElementGone || deletedKept) && _channel.isWritable()) {
			// The value names elements nobody can see any more, so it is replaced by what is left
			// of the selection - which is no selection at all when every displayed element
			// vanished. It is replaced before it is applied: applying it would drop the surviving
			// elements it cannot name.
			undisplayed.addAll(survivors);
			writeSelection(undisplayed);
		}

		applyChannelValue();
	}

	/**
	 * What a context menu opened on the element with the given key acts on, see
	 * {@link ChannelObjects#contextMenuTarget(Object, Set, Object)}.
	 */
	public final ContextMenuTarget contextMenuTarget(Object key) {
		return _channelObjects.contextMenuTarget(key, getSelectedKeys(), _channel.get());
	}

	/**
	 * Detaches from the selector and the channel.
	 *
	 * <p>
	 * To be called by the owner when the selector goes away.
	 * </p>
	 */
	public final void dispose() {
		_channelRegistration.dispose();
		_refused.dispose();

		detach();
	}

	/**
	 * Reports a selection the selector now displays, writing it to the channel when it is a
	 * selection made in the selector.
	 *
	 * <p>
	 * To be called by the subclass from the selector's selection listener, also when the selection
	 * was pushed by this binding: the echo of an applied value is recognized here and not written
	 * back.
	 * </p>
	 *
	 * <p>
	 * A refused write leaves the method through the veto, so the recorded keys stay the ones the
	 * selector displays after it has restored the refused change.
	 * </p>
	 *
	 * @param selectedKeys
	 *        The keys the selector displays as selected.
	 */
	protected final void selectionChanged(Set<Object> selectedKeys) {
		selectionChanged(selectedKeys, true);
	}

	/**
	 * Reports a selection the selector now displays, telling whether it replaces the whole
	 * selection.
	 *
	 * <p>
	 * Like {@link #selectionChanged(Set)}, but for a selector that
	 * {@link #keepsUndisplayedSelection() keeps the undisplayed selection}: a change that does not
	 * replace the selection (a click with a modifier key, or no selection change at all) keeps the
	 * keys of the channel value the selector has no element for.
	 * </p>
	 *
	 * @param selectedKeys
	 *        The keys the selector displays as selected.
	 * @param replacing
	 *        Whether the user replaced the whole selection, so that also the keys of the channel
	 *        value the selector has no element for are dropped.
	 */
	protected final void selectionChanged(Set<Object> selectedKeys, boolean replacing) {
		if (!_applyingFromChannel) {
			Set<Object> writtenKeys;
			if (replacing || !keepsUndisplayedSelection()) {
				writtenKeys = selectedKeys;
			} else {
				writtenKeys = withUndisplayedKeys(selectedKeys);
			}
			if (writtenKeys.isEmpty()) {
				_channel.set(noSelectionValue());
			} else {
				writeSelection(writtenKeys);
			}
		}
		_displayedKeys = new LinkedHashSet<>(selectedKeys);
	}

	/**
	 * The value written to the channel when a selection made in the selector leaves no key to
	 * write.
	 *
	 * <p>
	 * Used by {@link #selectionChanged(Set, boolean)} (and {@link #selectionChanged(Set)}) for a
	 * selection the user made in the selector, after the keys of the channel value the selector
	 * has no element for are kept or dropped: when no key is left, this value is written instead of
	 * <code>null</code>. It is not used for a selection of elements that have no representation on
	 * the channel, which is written as <code>null</code>, not for the echo of an applied channel
	 * value, and not by {@link #refreshed()}: a refresh dropping every displayed element writes
	 * <code>null</code>.
	 * </p>
	 *
	 * <p>
	 * By default <code>null</code>: the user gave up the selection. A selector whose "nothing
	 * selected" stands for an object of its own - a diagram, whose empty area stands for the object
	 * it displays - returns that object.
	 * </p>
	 */
	protected Object noSelectionValue() {
		return null;
	}

	/**
	 * The given keys the selector displays, together with the keys of the channel value it has no
	 * element for.
	 */
	private Set<Object> withUndisplayedKeys(Set<Object> selectedKeys) {
		Set<Object> result = new LinkedHashSet<>();
		if (canDisplaySeveral() || selectedKeys.isEmpty()) {
			for (Object key : channelKeys()) {
				if (!hasElement(key) && !DeletedObjects.isDeleted(key)) {
					result.add(key);
				}
			}
		}
		// Else a displayed key replaces an undisplayed one, since the selector shows only one.
		result.addAll(selectedKeys);
		return result;
	}

	/**
	 * The keys of the current channel value.
	 */
	private Set<Object> channelKeys() {
		return _channelObjects.toKeys(_channel.get());
	}

	/**
	 * Writes the given keys to the channel, see {@link ChannelObjects#toValue(Collection)}.
	 */
	private void writeSelection(Set<Object> selectedKeys) {
		_channel.set(_channelObjects.toValue(selectedKeys));
	}

	/**
	 * Displays the channel's current value as the selector's selection, showing nothing where the
	 * selector has no such element, and takes the objects the selector refuses out of it.
	 */
	private void applyChannelValue() {
		Object value = _channel.get();
		if (!_channel.isRequested() && _channelObjects.dropsDeletedOnly(_displayedKeys, value)) {
			// The channel announces the deletion of displayed elements. The refresh removing them
			// writes what is left of the selection; until then, the selector keeps showing it.
			return;
		}
		if (_channelObjects.isDisplayed(getSelectedKeys(), value)) {
			// The selector already shows this selection: it is the selector's own, echoed back
			// through the channel. Re-applying it would reduce a multiple selection to nothing and
			// scroll to the element the user just picked.
			return;
		}
		Object accepted = _refused.accepted(value);
		if (accepted == value) {
			display(requestedKeys(value));
		} else {
			if (!_channelObjects.isDisplayed(getSelectedKeys(), accepted)) {
				display(requestedKeys(accepted));
			}
			_refused.withdraw();
		}
	}

	/**
	 * Displays the given selection without writing the selector's echo to the channel.
	 */
	private void display(Set<?> keys) {
		_applyingFromChannel = true;
		try {
			displaySelection(keys);
		} finally {
			_applyingFromChannel = false;
		}
	}

	/**
	 * The keys the given channel value asks the selector to display as selected.
	 */
	private Set<?> requestedKeys(Object value) {
		if (value instanceof Collection<?> objects && objects.size() > 1 && !canDisplaySeveral()) {
			// A selector showing one selected element at a time has no way of displaying a
			// selection of several.
			return Set.of();
		}
		return _channelObjects.toKeys(value);
	}

	/**
	 * The keys of the elements the selector currently displays as selected.
	 */
	protected abstract Set<Object> getSelectedKeys();

	/**
	 * Displays exactly the elements the selector has for the given keys as its selection, and no
	 * others.
	 *
	 * @param keys
	 *        The keys to display as selected, empty to display no selection. Keys the selector has
	 *        no element for are left out.
	 */
	protected abstract void displaySelection(Set<?> keys);

	/**
	 * Whether the selector can display more than one selected element at a time.
	 */
	protected abstract boolean canDisplaySeveral();

	/**
	 * Gives up the selection listener the subclass registered with the selector.
	 */
	protected abstract void detach();

	/**
	 * Whether keys of the channel value that this selector has no element for are kept, when the
	 * selection changes in the selector or the selector's elements are refreshed.
	 *
	 * <p>
	 * By default, a selection made in the selector and a refresh dropping a displayed element
	 * write only the keys the selector displays. A selector showing only some of the objects of a
	 * shared selection - a diagram rendering a part of the objects a table lists - returns
	 * <code>true</code> here, reports its selection changes through
	 * {@link #selectionChanged(Set, boolean)} and answers {@link #hasElement(Object)}.
	 * </p>
	 */
	protected boolean keepsUndisplayedSelection() {
		return false;
	}

	/**
	 * Whether the selector has an element for the given key.
	 *
	 * <p>
	 * Only asked when the selector {@link #keepsUndisplayedSelection() keeps the undisplayed
	 * selection}.
	 * </p>
	 */
	protected boolean hasElement(Object key) {
		return true;
	}

	/**
	 * Those of the given keys the selector has an element for, but refuses to select.
	 *
	 * <p>
	 * A key without an element is not among them. By default, every element can be selected. When
	 * the answer changes, the owner of the selector calls {@link #refreshed()}.
	 * </p>
	 *
	 * @param keys
	 *        The keys to look up, never empty and without the keys of deleted objects.
	 */
	protected Set<Object> refusedKeys(Set<Object> keys) {
		return Set.of();
	}

}
