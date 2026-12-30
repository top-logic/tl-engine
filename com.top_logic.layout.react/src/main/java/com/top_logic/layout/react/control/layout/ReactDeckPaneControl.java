/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.control.layout;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ScriptingControl;
import com.top_logic.layout.react.control.ReactCommandHandler;
import com.top_logic.layout.react.control.ReactControl;


/**
 * A {@link ReactControl} that shows one child at a time from a list, driven by a server-side
 * active index.
 *
 * <p>
 * Previously visited children are cached so that re-selecting them preserves their state. This
 * follows the same lazy-creation pattern as {@code ReactTabBarControl}.
 * </p>
 *
 * <p>
 * A deck pane without cards ({@link #ReactDeckPaneControl(ReactContext)}) shows one exchangeable
 * content instead: whatever {@link #showContent(ReactControl)} hands it, e.g. the view an
 * expression currently yields, or the content an access check currently allows. The content is
 * laid out as if it stood in the container of the deck pane itself.
 * </p>
 *
 * <p>
 * The React component {@code TLDeckPane} receives the following state:
 * </p>
 * <ul>
 * <li>{@code activeIndex} - the index of the currently active child</li>
 * <li>{@code activeChild} - the active child's control descriptor (or {@code null})</li>
 * <li>{@code childCount} - total number of children</li>
 * </ul>
 */
public class ReactDeckPaneControl extends ReactControl {

	private static final String REACT_MODULE = "TLDeckPane";

	private static final String ACTIVE_INDEX = "activeIndex";

	private static final String ACTIVE_CHILD = "activeChild";

	private static final String CHILD_COUNT = "childCount";

	/** The {@link ReactCommandHandler} that activates a child pane. */
	public static final String SELECT_CHILD_COMMAND = "selectChild";

	/**
	 * The child definitions. Each entry provides a factory for lazy creation.
	 */
	public interface ChildFactory {

		/**
		 * Creates the child control.
		 */
		ReactControl create();
	}

	private final List<ChildFactory> _childFactories = new ArrayList<>();

	private final LinkedHashMap<Integer, ReactControl> _childCache = new LinkedHashMap<>();

	private int _activeIndex;

	/**
	 * Creates a new {@link ReactDeckPaneControl}.
	 *
	 * @param childFactories
	 *        The factories for lazily creating child controls; empty for a deck pane without
	 *        cards, see {@link #ReactDeckPaneControl(ReactContext)}.
	 * @param initialActiveIndex
	 *        The initially active child index.
	 */
	public ReactDeckPaneControl(ReactContext context, List<ChildFactory> childFactories, int initialActiveIndex) {
		super(context, null, REACT_MODULE);
		_childFactories.addAll(childFactories);
		_activeIndex = initialActiveIndex;

		putState(ACTIVE_INDEX, Integer.valueOf(_activeIndex));
		putState(CHILD_COUNT, Integer.valueOf(_childFactories.size()));
		// activeChild is null until the first render creates it.
	}

	/**
	 * Creates a new {@link ReactDeckPaneControl} without cards, which shows the content given to
	 * {@link #showContent(ReactControl)}, none at first.
	 */
	public ReactDeckPaneControl(ReactContext context) {
		this(context, List.of(), 0);
	}

	/**
	 * Creates a new {@link ReactDeckPaneControl} with the first child active.
	 */
	public ReactDeckPaneControl(ReactContext context, List<ChildFactory> childFactories) {
		this(context, childFactories, 0);
	}

	/**
	 * Selects the child at the given index.
	 *
	 * @param index
	 *        The index of the child to select.
	 */
	public void selectChild(int index) {
		if (index == _activeIndex) {
			return;
		}
		if (index < 0 || index >= _childFactories.size()) {
			throw new IllegalArgumentException("Index out of bounds: " + index);
		}
		ReactControl previousContent = _childCache.get(Integer.valueOf(_activeIndex));
		_activeIndex = index;

		if (!isSSEAttached()) {
			putState(ACTIVE_INDEX, Integer.valueOf(_activeIndex));
			return;
		}

		ReactControl content = getOrCreateChild(index);

		Object tx = beginUpdate();
		putState(ACTIVE_INDEX, Integer.valueOf(index));
		putState(ACTIVE_CHILD, content);
		commitUpdate(tx);

		if (previousContent != null) {
			previousContent.detach();
		}
		if (isAttached()) {
			content.attach();
		}
	}

	/**
	 * Shows the given content in place of the content shown so far, in a deck pane without cards.
	 *
	 * <p>
	 * The content shown so far is {@link ReactControl#detach() detached} but not disposed: the
	 * caller decides what becomes of it - disposing it, or keeping it to show it again later. The
	 * given content is {@link ReactControl#attach() attached} while the deck pane is displayed.
	 * </p>
	 *
	 * @param content
	 *        The content to show, {@code null} for none.
	 * @throws IllegalStateException
	 *         If the deck pane has cards, see {@link #selectChild(int)}.
	 */
	public void showContent(ReactControl content) {
		if (!_childFactories.isEmpty()) {
			throw new IllegalStateException("A deck pane with cards shows the selected card, see selectChild().");
		}
		ReactControl previous = getContent();
		putState(ACTIVE_CHILD, content);
		// The given content is displayed before the previous one leaves, so that what both contribute
		// to their surroundings (e.g. the commands of a form in the toolbar of the enclosing panel) is
		// exchanged without passing through having nothing.
		if (content != null && isAttached()) {
			content.attach();
		}
		if (previous != null && previous != content) {
			previous.detach();
		}
	}

	/**
	 * The content shown right now: the active card, or the content given to
	 * {@link #showContent(ReactControl)}; {@code null} for none.
	 */
	public ReactControl getContent() {
		return (ReactControl) getState(ACTIVE_CHILD);
	}

	/**
	 * The currently active child index.
	 */
	public int getActiveIndex() {
		return _activeIndex;
	}

	@Override
	protected void onBeforeWrite() {
		super.onBeforeWrite();
		createDisplayedContent();
	}

	/**
	 * Creates the active card.
	 */
	@Override
	public boolean createDisplayedContent() {
		if (getState(ACTIVE_CHILD) != null || _childFactories.isEmpty()) {
			return false;
		}
		ReactControl activeChild = getOrCreateChild(_activeIndex);
		putState(ACTIVE_CHILD, activeChild);
		if (isAttached()) {
			activeChild.attach();
		}
		return true;
	}

	/**
	 * Also disposes the panes built earlier but not displayed right now: only the active one is part
	 * of the state, the others are only reachable through the cache.
	 */
	@Override
	protected void cleanupChildren() {
		super.cleanupChildren();
		for (ReactControl cached : _childCache.values()) {
			cached.cleanupTree();
		}
		_childCache.clear();
	}

	private ReactControl getOrCreateChild(int index) {
		ReactControl cached = _childCache.get(Integer.valueOf(index));
		if (cached != null) {
			return cached;
		}

		ReactControl child = _childFactories.get(index).create();
		_childCache.put(Integer.valueOf(index), child);
		return child;
	}

	// -- Commands --

	/**
	 * Handles child selection from the client.
	 */
	@ReactCommandHandler(SELECT_CHILD_COMMAND)
	void handleSelectChild(SelectChildArguments args) {
		selectChild(args.getIndex());
	}

	/**
	 * The selection of a card, in a deck pane without cards.
	 */
	@Override
	protected Set<String> scriptingHiddenCommands() {
		if (!_childFactories.isEmpty()) {
			return super.scriptingHiddenCommands();
		}
		Set<String> result = new LinkedHashSet<>(super.scriptingHiddenCommands());
		result.add(SELECT_CHILD_COMMAND);
		return result;
	}

	/**
	 * Addresses the active card's content by its stable index (e.g. {@code pane[0]}), so content
	 * addresses encode which card they belong to. The content of a deck pane without cards is
	 * addressed as a plain child.
	 */
	@Override
	public String scriptingChildSlot(ReactControl child) {
		if (!_childFactories.isEmpty() && child == getState(ACTIVE_CHILD)) {
			return ScriptingControl.slotSegment("pane", Integer.toString(_activeIndex));
		}
		return null;
	}
}
