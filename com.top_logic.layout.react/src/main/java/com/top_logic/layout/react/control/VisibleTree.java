/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control;

import java.util.ArrayList;
import java.util.List;

/**
 * The tree of the controls the user sees: a control and, below it, its
 * {@link ReactControl#visibleChildren() visible children}.
 *
 * <p>
 * A control that is rendered but hidden - a covered frame of a tile stack, the content of a tab
 * that is not selected - is not part of it. Every question about what the user sees is answered
 * by a walk over this tree: the URL the display composes from the routing participants it
 * contains, and the {@link #lookup(ReactControl, String) values anchored} at its controls, such as
 * the help page describing what is displayed.
 * </p>
 */
public final class VisibleTree {

	private VisibleTree() {
		// Static utility.
	}

	/**
	 * Visitor of the {@link VisibleTree}, see {@link VisibleTree#walk(ReactControl, Visitor)}.
	 */
	@FunctionalInterface
	public interface Visitor {

		/**
		 * Called for a control of the visible tree, before its visible children.
		 *
		 * @param control
		 *        The control reached.
		 * @return Whether to visit the visible children of the control.
		 */
		boolean enter(ReactControl control);

		/**
		 * Called for a control after its visible children, or right after
		 * {@link #enter(ReactControl)} when they are not visited.
		 *
		 * @param control
		 *        The control left.
		 */
		default void leave(ReactControl control) {
			// Nothing to do by default.
		}
	}

	/**
	 * Visits the given control and the visible tree below it, depth-first in display order.
	 *
	 * @param root
	 *        The control to start at.
	 * @param visitor
	 *        The visitor deciding where to descend.
	 */
	public static void walk(ReactControl root, Visitor visitor) {
		if (visitor.enter(root)) {
			for (ReactControl child : root.visibleChildren()) {
				walk(child, visitor);
			}
		}
		visitor.leave(root);
	}

	/**
	 * The value {@link ReactControl#anchorValue(String, Object) anchored} under the given key that
	 * describes what the user sees in the visible tree of the given control.
	 *
	 * <p>
	 * A value anchored inside the part of the display another value describes is the more specific
	 * one and wins: the value of a view nested in another view describes what the user sees more
	 * closely than the value of the enclosing one. Of values equally deeply nested in other values,
	 * the first in display order wins.
	 * </p>
	 *
	 * <p>
	 * Content shown on top of the page (see {@link ReactControl#isContentOutsidePage()}), such as the
	 * modal dialogs of a dialog manager, is what the user deals with as long as it is open: a value
	 * found in the topmost dialog wins over everything below it, the page included. A dialog without
	 * such a value leaves the decision to the dialog below it, and finally to the page it was opened
	 * on.
	 * </p>
	 *
	 * @param root
	 *        The control whose visible tree to search.
	 * @param key
	 *        The key the value is anchored under.
	 * @return The value, {@code null} if no control of the visible tree anchors one under the key.
	 */
	public static Object lookup(ReactControl root, String key) {
		AnchoredValueSearch search = new AnchoredValueSearch(key);
		walk(root, search);

		List<ReactControl> outside = search.outsidePage();
		for (int n = outside.size() - 1; n >= 0; n--) {
			List<ReactControl> layers = outside.get(n).visibleChildren();
			for (int m = layers.size() - 1; m >= 0; m--) {
				Object found = lookup(layers.get(m), key);
				if (found != null) {
					return found;
				}
			}
		}
		return search.result();
	}

	/**
	 * Searches the page part of a visible tree for the most deeply nested value anchored under a
	 * key, collecting the controls showing content outside the page on the way.
	 */
	private static final class AnchoredValueSearch implements Visitor {

		private final String _key;

		private final List<ReactControl> _outsidePage = new ArrayList<>();

		/** The number of values anchored at the controls entered and not left yet. */
		private int _nesting;

		private int _resultNesting;

		private Object _result;

		AnchoredValueSearch(String key) {
			_key = key;
		}

		@Override
		public boolean enter(ReactControl control) {
			Object value = control.anchoredValue(_key);
			if (value != null) {
				_nesting++;
				if (_nesting > _resultNesting) {
					_result = value;
					_resultNesting = _nesting;
				}
			}
			if (control.isContentOutsidePage()) {
				_outsidePage.add(control);
				return false;
			}
			return true;
		}

		@Override
		public void leave(ReactControl control) {
			if (control.anchoredValue(_key) != null) {
				_nesting--;
			}
		}

		/**
		 * The controls showing content outside the page, in display order.
		 */
		List<ReactControl> outsidePage() {
			return _outsidePage;
		}

		/**
		 * The most deeply nested value found on the page, {@code null} for none.
		 */
		Object result() {
			return _result;
		}
	}

}
