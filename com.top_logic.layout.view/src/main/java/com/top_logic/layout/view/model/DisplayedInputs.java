/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.model;

import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.list.AliveValues;

/**
 * The values of the input channels a display was computed with.
 *
 * <p>
 * A display is built before it is attached, and it follows its inputs only while it is attached. An
 * input written in between - a channel bound to the URL taking up the value a deep link carries, a
 * channel another display fills when it is attached - reaches no listener. A display computing
 * something from the inputs apart from its objects - a label, which of them can be selected, the
 * children of a tree - takes this snapshot before it computes anything, and hands it to what
 * observes its objects, which then takes up such an input when the observation begins.
 * </p>
 *
 * <p>
 * An object that was deleted is no value, see {@link AliveValues#aliveOrNull(Object)}: an input whose
 * object was deleted meanwhile has changed.
 * </p>
 *
 * @see RowSourceObserver#withDisplayedInputs(DisplayedInputs)
 * @see ObservableTreeModel#withDisplayedInputs(DisplayedInputs)
 */
public final class DisplayedInputs {

	private final Map<ViewChannel, Object> _values = new LinkedHashMap<>();

	private DisplayedInputs() {
		// See of(...).
	}

	/**
	 * The current values of the given channels.
	 *
	 * @param inputs
	 *        The channels a display is going to be computed from.
	 */
	public static DisplayedInputs of(Collection<? extends ViewChannel> inputs) {
		return of(inputs, List.of());
	}

	/**
	 * The current values of the given channels.
	 *
	 * @param inputs
	 *        The channels the objects of a display are computed from.
	 * @param cellInputs
	 *        Further channels only what is displayed for the objects reads, see
	 *        {@link RowSourceObserver#withCellInputs(Collection)}.
	 */
	public static DisplayedInputs of(Collection<? extends ViewChannel> inputs,
			Collection<? extends ViewChannel> cellInputs) {
		DisplayedInputs result = new DisplayedInputs();
		result.read(inputs);
		result.read(cellInputs);
		return result;
	}

	private void read(Collection<? extends ViewChannel> channels) {
		for (ViewChannel channel : channels) {
			_values.put(channel, AliveValues.aliveOrNull(channel.get()));
		}
	}

	/**
	 * The channels holding another value now.
	 */
	public Set<ViewChannel> changed() {
		Set<ViewChannel> result = new HashSet<>();
		for (Map.Entry<ViewChannel, Object> entry : _values.entrySet()) {
			ViewChannel channel = entry.getKey();
			if (!Objects.equals(entry.getValue(), AliveValues.aliveOrNull(channel.get()))) {
				result.add(channel);
			}
		}
		return result;
	}

}
