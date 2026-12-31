/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import java.util.List;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.layout.CollapseForwarder;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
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
 * The control is transparent for its container: in a pane of a split panel, the shown content takes
 * part in the layout as if it stood in the pane itself (see {@link CollapsibleChild}), so that a panel
 * in it shrinks its pane when it is minimized. A swap opens the pane for the new content.
 * </p>
 *
 * <p>
 * <b>Covered by another page.</b> A control that is {@link #isDisplayPending() not displayed at the
 * moment} builds no content. What it built then would read outdated values - the channels of a view
 * follow the model only while the view is displayed - and would be built in vain when the choice
 * changes again. The branch needed is built once in {@link #beforeContentDisplayed()}, over the
 * current values. What happens to the shown content until then depends on whether it may hear of the
 * change:
 * </p>
 * <ul>
 * <li>Where a new value of a channel chooses another branch, the content is
 * {@link #dropContent() given up} at once. It may listen to the same channel, and must not evaluate
 * anything over a value it was not built for, see {@link ContentControls#retire(ReactControl)}. The
 * question about unsaved input in it is asked at that moment, too, before the channel takes the
 * value.</li>
 * <li>Where the choice depends on something the content is not told - an attribute of the input
 * object, the width of the window -, the content stays and is compared with what is needed when the
 * control is displayed again. It is kept if it still fits then.</li>
 * </ul>
 *
 * <p>
 * The shown branch is the {@link #showContent(ReactControl) content} of a
 * {@link ReactDeckPaneControl} without cards. While the shown branch is empty, the control is
 * {@link #setHidden(boolean) hidden}, so that it takes no place in its container.
 * </p>
 */
public abstract class ReactContentSwapControl extends ReactDeckPaneControl implements CollapsibleChild {

	private final ViewContext _context;

	private ReactControl _current;

	/** Whether {@link #_current} is kept without being displayed, see {@link #withholdContent()}. */
	private boolean _withheld;

	/** Makes the shown content take part in the layout around this control. */
	private final CollapseForwarder _collapse = new CollapseForwarder();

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
	 * Whether a branch is shown: one has been {@link #showContent(List, ViewContext, String) built} and
	 * was not {@link #dropContent() dropped}.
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
		// With nothing to show, the control takes no place among its siblings - no gap of the
		// enclosing container on either side of it.
		exchangeContent(createContent(elements, contentContext, partId), elements.isEmpty());
	}

	/**
	 * Shows the given control as content and retires the previously shown content.
	 *
	 * @param built
	 *        The control of the branch to show.
	 * @param hidden
	 *        Whether this control is {@link #setHidden(boolean) hidden} with this content, as it is for
	 *        a branch showing nothing.
	 */
	protected final void exchangeContent(ReactControl built, boolean hidden) {
		ReactControl old = _current;
		if (old != built) {
			_collapse.release(old);
		}
		_current = built;
		_withheld = false;
		_collapse.handOver(built);

		Object token = beginUpdate();
		showContent(built);
		setHidden(hidden);
		commitUpdate(token);

		if (old != null && old != built) {
			ContentControls.retire(old);
		}
	}

	/**
	 * Hands the given container on to the shown content, and to every one shown later.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_collapse.setCollapseContainer(container, _withheld ? null : _current);
	}

	/**
	 * Hands the information on to the shown content, and to every one shown later: the branches never
	 * stand beside each other.
	 */
	@Override
	public void setShownAlone(boolean shownAlone) {
		_collapse.setShownAlone(shownAlone, _current);
	}

	/**
	 * Builds the content of a branch, see {@link #showContent(List, ViewContext, String)}.
	 */
	protected static ReactControl createContent(List<UIElement> elements, ViewContext contentContext, String partId) {
		return ViewUnitControl.create(contentContext, ctx -> ContentControls.toControl(elements, ctx, partId));
	}

	/**
	 * Retires the shown content without building another one, for a control that is not displayed and
	 * whose content does not fit anymore.
	 *
	 * @see #isDisplayPending()
	 */
	protected final void dropContent() {
		ReactControl old = _current;
		if (old == null) {
			return;
		}
		_collapse.release(old);
		_current = null;
		_withheld = false;
		showContent(null);
		ContentControls.retire(old);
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
		_collapse.release(_current);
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
		_collapse.handOver(_current);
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
