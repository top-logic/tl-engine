/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.ReactDeckPaneControl;
import com.top_logic.layout.view.UIElement;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;

/**
 * Base class of a control that shows exactly one of several content branches and swaps the shown
 * branch when the condition choosing it changes.
 *
 * <p>
 * A subclass decides which branch to show and when, and calls
 * {@link #showContent(List, ViewContext, String)} with the elements of that branch. Only the shown branch
 * exists as controls: a swap builds the elements of the new branch and retires the previously shown
 * content (see {@link ContentControls#retire(ReactControl)}) instead of caching it, so a hidden
 * branch leaves no contributions (e.g. a form's edit/save/cancel commands) behind in the enclosing
 * scope. Channels the branches share live in the enclosing {@link ViewContext}, so their values
 * survive a swap and are seen by the newly built branch.
 * </p>
 *
 * <p>
 * The shown branch is the {@link #showContent(ReactControl) content} of a
 * {@link ReactDeckPaneControl} without cards. While the shown branch is empty, the control is
 * {@link #setHidden(boolean) hidden}, so that it takes no place in its container.
 * </p>
 */
public abstract class ReactContentSwapControl extends ReactDeckPaneControl {

	private final ViewContext _context;

	private ReactControl _current;

	/** Whether {@link #_current} is kept without being displayed, see {@link #withholdContent()}. */
	private boolean _withheld;

	/**
	 * Creates a {@link ReactContentSwapControl}.
	 *
	 * @param context
	 *        The context of the element, in which the content branches are built.
	 */
	protected ReactContentSwapControl(ViewContext context) {
		super(context);
		_context = context;
	}

	/**
	 * The context of the element, from which a subclass derives the context a branch is built in.
	 */
	protected final ViewContext getViewContext() {
		return _context;
	}

	/**
	 * Whether a branch has been {@link #showContent(List, ViewContext, String) shown} yet.
	 */
	protected final boolean hasContent() {
		return _current != null;
	}

	/**
	 * Builds the given elements as the shown content and retires the previously shown content.
	 *
	 * @param elements
	 *        The elements of the branch to show, empty to show nothing (which hides this control).
	 * @param contentContext
	 *        The context the branch is built in, a child of {@link #getViewContext()} that names the
	 *        branch in its {@link ViewContext#getPersonalizationKey() personalization key}, so that
	 *        stateful elements in two branches keep apart personalizations.
	 * @param partId
	 *        The id of the branch (the id of a case), under which a command can move the focus into
	 *        the branch, {@code null} for a branch without id.
	 */
	protected final void showContent(List<UIElement> elements, ViewContext contentContext, String partId) {
		ReactControl built = createContent(elements, contentContext, partId);
		ReactControl old = _current;
		_current = built;
		_withheld = false;

		Object token = beginUpdate();
		showContent(built);
		// With nothing to show, the control takes no place among its siblings - no gap of the
		// enclosing container on either side of it.
		setHidden(elements.isEmpty());
		commitUpdate(token);

		if (old != null && old != built) {
			ContentControls.retire(old);
		}
	}

	/**
	 * Builds the content of a branch, see {@link #showContent(List, ViewContext, String)}.
	 */
	protected static ReactControl createContent(List<UIElement> elements, ViewContext contentContext, String partId) {
		return ViewUnitControl.create(contentContext, ctx -> ContentControls.toControl(elements, ctx, partId));
	}

	/**
	 * Takes the shown content from the client without retiring it: the content keeps its state, but
	 * nothing of it is displayed until {@link #restoreContent()} or the next
	 * {@link #showContent(List, ViewContext, String)}.
	 */
	protected final void withholdContent() {
		if (_withheld || _current == null) {
			return;
		}
		_withheld = true;
		Object token = beginUpdate();
		showContent(null);
		setHidden(true);
		commitUpdate(token);
	}

	/**
	 * Shows the content again that {@link #withholdContent()} took from the client.
	 */
	protected final void restoreContent() {
		if (!_withheld) {
			return;
		}
		_withheld = false;
		Object token = beginUpdate();
		showContent(_current);
		setHidden(false);
		commitUpdate(token);
	}

	@Override
	protected void onCleanup() {
		if (_withheld) {
			// Content that is displayed is disposed as part of the state.
			_current.cleanupTree();
		}
		super.onCleanup();
	}

}
