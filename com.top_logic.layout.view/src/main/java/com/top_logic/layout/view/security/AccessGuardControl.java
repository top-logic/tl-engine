/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import java.util.Collections;
import java.util.List;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.layout.CollapsibleChild;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.element.ContentControls;
import com.top_logic.layout.view.element.ReactContentSwapControl;
import com.top_logic.layout.view.model.AnyChangeObserver;
import com.top_logic.layout.view.model.ChannelObjectObserver;
import com.top_logic.layout.view.security.UnitAccess.Display;
import com.top_logic.util.Resources;

/**
 * Control displaying the content of a UI unit with an {@link AccessControl} as the access check
 * decides for the current value of the unit's {@link SecuredObject}.
 *
 * <p>
 * Displays the content while the operation is allowed, nothing while there is no object or while
 * the current user can perform the operation on no object at all (see
 * {@link UnitAccess#isOffered()}), and a "no access" placeholder while the operation is refused on
 * a checked object (see {@link UnitAccess#decide(SecuredObject)}). The content is created only
 * when it is displayed. The decision is made anew when an input channel of the unit takes a new
 * value, and after every change of any object while the control is attached: a commit may give the
 * user a role granting the operation or take it away. Content that is no longer displayed is {@link ContentControls#retire(ReactControl) retired}:
 * it is disposed at once, so that the channel notification in progress does not reach it anymore,
 * although it may itself listen to the channel that caused the change. While the decision stays
 * the same, the displayed content stays as it is.
 * </p>
 *
 * <p>
 * While the visibility condition of the unit does not hold, nothing is displayed and the access
 * check is not consulted: the unit is left out of its container then (see {@link UnitHiding}), and
 * the objects it is not meant for are not checked. The condition is followed like the inputs of the
 * check.
 * </p>
 *
 * <p>
 * The placeholder is shown for a unit {@link DeniedUnitDisplay#HIDE hidden} while denied as well:
 * its container leaves the unit out (see {@link UnitHiding}), but where the user still sees the
 * content - the open page of a navigation item - the placeholder explains it.
 * </p>
 *
 * <p>
 * While its page is covered by another one, the guard builds nothing, see
 * {@link ReactContentSwapControl}. Content that does not fit anymore is given up as soon as the guard
 * learns of it, whatever it learns it by: content the user must not see is not kept. The content needed
 * is built when the guard is displayed again.
 * </p>
 */
public class AccessGuardControl extends ReactContentSwapControl implements CollapsibleChild {

	private final UnitAccess _access;

	private final SecuredObject _secured;

	private final ChannelCondition _visible;

	private final Supplier<ReactControl> _content;

	private final ChannelObjectObserver _observer;

	private Display _display;

	/** @see #setCollapseContainer(CollapsibleChild.CollapseContainer) */
	private CollapseContainer _collapseContainer;

	/**
	 * Creates a {@link AccessGuardControl}.
	 *
	 * @param context
	 *        The context of the content.
	 * @param access
	 *        The access check of the unit.
	 * @param secured
	 *        The object of the unit, bound to the channels of the session.
	 * @param visible
	 *        The visibility condition of the unit, bound to the channels of the session;
	 *        {@code null} for a unit without one.
	 * @param content
	 *        Creates the content of the unit, called each time the content becomes accessible
	 *        again.
	 */
	public AccessGuardControl(ViewContext context, UnitAccess access, SecuredObject secured,
			ChannelCondition visible, Supplier<ReactControl> content) {
		super(context);
		_access = access;
		_secured = secured;
		_visible = visible;
		_content = content;

		_observer =
			new ChannelObjectObserver(UnitHiding.channels(visible, secured), Collections.emptySet(), this::update);
		Registration registration = UnitHiding.observe(visible, secured, this::update);
		addCleanupAction(registration::dispose);
		addAttachListener(() -> _observer.attach(context.getModelScope()));
		addDetachListener(_observer::detach);
		AnyChangeObserver.bind(this, context, this::update);

		update();
		if (_display != Display.CONTENT) {
			ViewBuildObserver.announceWithheld(context, content);
		}
	}

	/**
	 * How the content is currently displayed, or will be when the guard is displayed again.
	 */
	public Display getDisplay() {
		return _display;
	}

	/**
	 * The control currently displayed: the content, an empty content, or the placeholder;
	 * {@code null} while the content is given up because the guard is not displayed.
	 */
	public ReactControl getActive() {
		return getContent();
	}

	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		update();
	}

	private void update() {
		if (isDisposed()) {
			return;
		}
		Display display = decide();
		if (display == _display && hasContent()) {
			return;
		}
		_display = display;
		if (isDisplayPending()) {
			dropContent();
			return;
		}

		if (_collapseContainer != null) {
			// The new content starts in its place, not in a window of its own.
			_collapseContainer.hidden(false);
		}
		exchangeContent(build(display), isHidden());
		forwardCollapseContainer();
	}

	/**
	 * Hands the given container on to the content.
	 */
	@Override
	public void setCollapseContainer(CollapseContainer container) {
		_collapseContainer = container;
		forwardCollapseContainer();
	}

	private void forwardCollapseContainer() {
		if (getContent() instanceof CollapsibleChild collapsible) {
			collapsible.setCollapseContainer(_collapseContainer);
		}
	}

	private Display decide() {
		if (_visible != null && !_visible.holds()) {
			return Display.EMPTY;
		}
		if (!_access.isOffered()) {
			return Display.HIDDEN;
		}
		return _access.decide(_secured);
	}

	private ReactControl build(Display display) {
		switch (display) {
			case CONTENT:
				return _content.get();
			case DENIED:
				return placeholder();
			case EMPTY:
			case HIDDEN:
				return ContentControls.toControl(List.of(), getViewContext());
		}
		throw new IllegalArgumentException("No such display: " + display);
	}

	private ReactControl placeholder() {
		Resources resources = Resources.getInstance();
		ReactAlertControl result = new ReactAlertControl(getViewContext());
		result.show(Variant.WARNING, resources.getString(I18NConstants.NO_ACCESS_TITLE),
			resources.getString(_access.deniedReason()));
		return result;
	}

}
