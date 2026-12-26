/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.overlay;

import java.util.function.Function;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;

/**
 * The part of a control displaying objects that tells the enclosing context menu which of them the
 * menu is opened on.
 *
 * <p>
 * The control publishes {@link #isEnclosed()} under the state key {@link #REPORTS_CONTEXT_MENU}. Its
 * client component then sends a command of the control naming the element whenever the user asks for
 * a context menu on one, and lets the gesture pass on to the menu. The control resolves the element
 * and {@link #report(Object, Object) reports} it.
 * </p>
 *
 * <p>
 * On the client, {@code useMenuTarget} of the {@code tl-react-bridge} is the counterpart: it marks
 * the element while the menu is open.
 * </p>
 *
 * @see ContextMenuTargetSink
 */
public class ContextMenuSupport {

	/**
	 * State key telling the client whether a context menu encloses the control that is to be told the
	 * element it is opened on. Without it, the client leaves the gesture to the browser.
	 */
	public static final String REPORTS_CONTEXT_MENU = "reportsContextMenu";

	private final ContextMenuTargetSink _sink;

	private Function<Object, ContextMenuTarget> _targets;

	/**
	 * Creates a {@link ContextMenuSupport}.
	 *
	 * @param context
	 *        The context of the {@link ReactControl} displaying the objects.
	 */
	public ContextMenuSupport(ReactContext context) {
		_sink = context.getContextMenuTargetSink();
	}

	/**
	 * Whether a context menu encloses the control that is to be told the element it is opened on.
	 */
	public boolean isEnclosed() {
		return _sink != null;
	}

	/**
	 * Sets what a menu opened on an element acts on.
	 *
	 * @param targets
	 *        Computes the {@link ContextMenuTarget} from the key of an element, typically by the
	 *        binding of the selection. {@code null} for a control without one: a menu then acts on
	 *        the object of the element alone.
	 */
	public void setTargets(Function<Object, ContextMenuTarget> targets) {
		_targets = targets;
	}

	/**
	 * Tells the enclosing context menu that it is about to be opened on the given element.
	 *
	 * @param key
	 *        The key of the element, as the {@link #setTargets(Function) target function} takes it.
	 * @param object
	 *        The object of the element, the target where there is no target function.
	 */
	public void report(Object key, Object object) {
		if (_sink == null) {
			return;
		}
		_sink.openingOn(_targets == null ? ContextMenuTarget.only(object) : _targets.apply(key));
	}

	/**
	 * Tells the enclosing context menu that it is about to be opened beside the elements, on an area
	 * standing for an object itself.
	 *
	 * @param areaObject
	 *        The object the menu acts on, {@code null} for none.
	 */
	public void reportArea(Object areaObject) {
		if (_sink == null) {
			return;
		}
		_sink.openingOn(new ContextMenuTarget(null, areaObject));
	}

}
