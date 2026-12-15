/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import com.top_logic.basic.Logger;
import com.top_logic.layout.react.control.IReactControl;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.DeliveryScope;

/**
 * The elements of one displayed view that a command can move the keyboard focus to, addressed by
 * their {@link UIElement.Config#getId() id}.
 *
 * <p>
 * One instance per displayed instance of a view file, established by its {@link ViewElement} as
 * {@link ViewContext#getScope(Class) scope} of the context its content is built in. A view a
 * {@code <view-ref>} embeds establishes its own, so that an id addresses an element of the view
 * file it is written in.
 * </p>
 *
 * <p>
 * Whenever an element with an id is built - by {@link ViewContext#createControl(UIElement)} - its
 * control is recorded under that id. The content of a part of a container that has an id of its
 * own (a tab, a pane, a case of a {@code <switch>}, an item of a sidebar) is recorded under the id
 * of the part, see {@link ViewContext#createControl(UIElement, String)}.
 * </p>
 *
 * <p>
 * A {@link #focus(String) request} for an element that is not built right now waits until the
 * element is built, as long as the interaction that issued it lasts. A command that shows the
 * element first - selecting a tab, writing the channel of a {@code <switch>} - thus focuses the
 * element it has just built. An element that does not appear within the interaction is not
 * focused.
 * </p>
 */
public final class FocusTargets {

	private final Map<UIElement, String> _elementIds;

	private final Map<String, ReactControl> _controls = new HashMap<>();

	private final Set<String> _pending = new HashSet<>();

	/**
	 * Creates a {@link FocusTargets}.
	 *
	 * @param elementIds
	 *        The ids of the elements of the view file, by element, see
	 *        {@link ViewElement#getElementIds()}.
	 */
	public FocusTargets(Map<UIElement, String> elementIds) {
		_elementIds = elementIds;
	}

	/**
	 * Records the control just built for the given element, under the id of the element and the
	 * id of the part of a container it displays the content of.
	 *
	 * @param element
	 *        The element the control was built for.
	 * @param partId
	 *        The id of the part of a container whose content the control displays, {@code null} if
	 *        the element is not the content of such a part.
	 * @param control
	 *        The control built.
	 */
	public void built(UIElement element, String partId, IReactControl control) {
		register(_elementIds.get(element), control);
		register(partId, control);
	}

	/**
	 * Records the control displaying the content of a part of a container under the id of the
	 * part.
	 *
	 * @param context
	 *        The context the content was built in.
	 * @param partId
	 *        The id of the part, {@code null} for a part without id.
	 * @param control
	 *        The control displaying the content of the part.
	 */
	public static void contentBuilt(ViewContext context, String partId, IReactControl control) {
		FocusTargets targets = context.getScope(FocusTargets.class);
		if (targets != null) {
			targets.register(partId, control);
		}
	}

	private void register(String id, IReactControl control) {
		if (id == null || id.isEmpty() || !(control instanceof ReactControl reactControl)) {
			return;
		}
		_controls.put(id, reactControl);
		reactControl.addCleanupAction(() -> _controls.remove(id, reactControl));
		if (_pending.remove(id)) {
			reactControl.requestFocus();
		}
	}

	/**
	 * Moves the keyboard focus to the element with the given id.
	 *
	 * <p>
	 * An element that is built right now is asked to {@link ReactControl#requestFocus() take the
	 * focus}. Otherwise, the element takes the focus when it is built before the current
	 * interaction ends.
	 * </p>
	 *
	 * @param id
	 *        The id of the element, or of a part of a container.
	 */
	public void focus(String id) {
		ReactControl control = _controls.get(id);
		if (control != null && !control.isDisposed()) {
			control.requestFocus();
			return;
		}
		if (_pending.add(id)) {
			DeliveryScope.afterInteraction(() -> expire(id));
		}
	}

	/**
	 * Whether a {@link #focus(String) request} for the element with the given id waits for the
	 * element to be built.
	 */
	public boolean isPending(String id) {
		return _pending.contains(id);
	}

	private void expire(String id) {
		if (_pending.remove(id)) {
			Logger.debug(() -> "No focus for element '" + id + "': it was not built by the command.",
				FocusTargets.class);
		}
	}

}
