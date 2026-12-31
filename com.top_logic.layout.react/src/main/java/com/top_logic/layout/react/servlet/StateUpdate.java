/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.servlet;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.protocol.StateEvent;

/**
 * What a {@link PatchEvent} or {@link StateEvent} waiting in the {@link SSEUpdateQueue} tells the
 * client, so that it can be written anew when that changes before it is sent.
 *
 * <p>
 * An event holds values of its own control, and the full state of every control that was written into
 * it as a child. The event is {@link #isStale() stale} as soon as one of them has another value: the
 * former one may be a value the user is not to see.
 * </p>
 */
final class StateUpdate {

	private final ReactControl _control;

	/** The entries of the state the event holds, {@code null} for the full state. */
	private final Set<String> _keys;

	/** Whether the event also holds values that are no part of the state. */
	private final boolean _separate;

	private SSEEvent _event;

	private boolean _behindWaiting;

	/** The {@link #_keys} that have another value than the event holds. */
	private final Set<String> _staleKeys = new HashSet<>();

	/** The IDs of the controls whose full state the event holds as part of its control. */
	private final Set<String> _described = new HashSet<>();

	/** Whether one of the {@link #_described} controls or a control described in full has changed. */
	private boolean _stateChanged;

	/**
	 * Creates a {@link StateUpdate}.
	 *
	 * @param control
	 *        The control the event addresses.
	 * @param keys
	 *        The entries of the state of the control the event holds, {@code null} for the full state.
	 * @param separate
	 *        Whether the event also holds values that are no part of the state, see
	 *        {@link SSEUpdateQueue#enqueueSeparately(PatchEvent)}.
	 */
	StateUpdate(ReactControl control, Collection<String> keys, boolean separate) {
		_control = control;
		_keys = keys == null ? null : new LinkedHashSet<>(keys);
		_separate = separate;
	}

	ReactControl getControl() {
		return _control;
	}

	/** The entries of the state the event holds, {@code null} for the full state. */
	Set<String> getKeys() {
		return _keys;
	}

	boolean isSeparate() {
		return _separate;
	}

	/** The event, {@code null} while it is being written. */
	SSEEvent getEvent() {
		return _event;
	}

	void setEvent(SSEEvent event) {
		_event = event;
	}

	/**
	 * Whether the event must not be merged into a patch waiting from before.
	 *
	 * <p>
	 * It holds the full state of a control of which an older event is waiting. Merged into a patch of
	 * its own control, it could reach the client ahead of that older event, which would overwrite the
	 * state.
	 * </p>
	 */
	boolean isBehindWaiting() {
		return _behindWaiting;
	}

	void setBehindWaiting() {
		_behindWaiting = true;
	}

	/** Whether the event addresses the control with the given ID. */
	boolean addresses(String controlId) {
		return _control.getID().equals(controlId);
	}

	/** Whether the event holds the full state of the control with the given ID. */
	boolean describes(String controlId) {
		return _described.contains(controlId) || (_keys == null && addresses(controlId));
	}

	/** Notes that the full state of the control with the given ID is written into the event. */
	void addDescribed(String controlId) {
		_described.add(controlId);
	}

	/** Notes that an entry of the state of the control with the given ID has another value. */
	void stateChanged(String controlId, String key) {
		if (describes(controlId)) {
			_stateChanged = true;
		} else if (_keys != null && _keys.contains(key) && addresses(controlId)) {
			_staleKeys.add(key);
		}
	}

	/** Whether the event holds a value that was replaced since it was written. */
	boolean isStale() {
		return _stateChanged || !_staleKeys.isEmpty();
	}

	/** Notes that the event is sent as it is. */
	void accept() {
		_stateChanged = false;
		_staleKeys.clear();
	}

	/** Notes that the given later update of the same control was merged into the event. */
	void merged(StateUpdate later) {
		_staleKeys.removeAll(later._keys);
		_staleKeys.addAll(later._staleKeys);
		_keys.addAll(later._keys);
		_described.addAll(later._described);
		_stateChanged |= later._stateChanged;
	}

	/** Notes that the given entries were taken out of the event. */
	void dropped(Set<String> keys) {
		_keys.removeAll(keys);
		_staleKeys.removeAll(keys);
	}

}
