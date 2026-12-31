/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactAlertControl;
import com.top_logic.layout.react.control.layout.ReactInsetControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.view.ViewBuildObserver;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.channel.ChannelNotificationScope;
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
 * user a role granting the operation or take it away. Content the check no longer allows is
 * {@link ContentControls#retire(ReactControl) retired}, i.e. disposed at once. While the check allows
 * the content, also for another object, the displayed content stays as it is.
 * </p>
 *
 * <p>
 * The content does not hear of an object the check refuses: before any other listener learns a new
 * value the checked object is computed from (see {@link SecuredObject#guard(Runnable)}), the content
 * is retired if the new object is not allowed. This includes content listening to a channel derived
 * from an input of the check. The placeholder or new content is built only when all channels have
 * their new values.
 * </p>
 *
 * <p>
 * While the visibility condition of the unit does not hold, nothing is displayed and the access
 * check is not consulted: the unit is left out of its container then (see {@link UnitHiding}), and
 * the objects it is not meant for are not checked. The condition is followed like the inputs of the
 * check. Content displayed before is kept meanwhile, detached, with the input the user entered in it,
 * which counts as unsaved. It is displayed again when the condition holds again and the check, decided
 * anew, allows it. It is retired as soon as the checked object is another one than the check last
 * allowed, since nobody checks that object while the unit is hidden.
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
 * {@link ReactContentSwapControl}. What does not fit anymore is given up as soon as the guard learns
 * of it, whatever it learns it by: content the user must not see is not kept. What is needed is built
 * when the guard is displayed again.
 * </p>
 *
 * <p>
 * In a pane of a split panel, the content finds the pane as the user left it when it is displayed
 * again, also if it was built anew: a minimized panel is minimized again. Kept content reports nothing
 * to the pane, and the pane stays as it is meanwhile. It opens for the placeholder, which could not be
 * read in a collapsed pane.
 * </p>
 */
public class AccessGuardControl extends ReactContentSwapControl {

	private final UnitAccess _access;

	private final SecuredObject _secured;

	private final ChannelCondition _visible;

	private final Supplier<ReactControl> _contentFactory;

	/** Whether the placeholder needs an inset of its own. */
	private final boolean _flush;

	private final ChannelObjectObserver _observer;

	private Display _display;

	/**
	 * Whether the {@link #hasContent() content} of this control is the one of the unit, displayed or
	 * {@link #isWithheld() kept} while the visibility condition does not hold, and not what replaces it.
	 */
	private boolean _unitContent;

	/**
	 * The object the check last allowed the {@link #_unitContent content of the unit} for.
	 */
	private Object _allowedObject;

	/**
	 * Whether what is displayed does not correspond to {@link #_display}: nothing was displayed yet, or
	 * the content was taken away and what replaces it is not decided.
	 */
	private boolean _pending = true;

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
	 * @param flush
	 *        Whether the content reaches the edges of its place: the placeholder is then inset, like the
	 *        content of a page or a pane. {@code false} where the place itself keeps its content off its
	 *        edges, as the section of an accordion does.
	 */
	public AccessGuardControl(ViewContext context, UnitAccess access, SecuredObject secured,
			ChannelCondition visible, Supplier<ReactControl> content, boolean flush) {
		super(context, true);
		_flush = flush;
		_access = access;
		_secured = secured;
		_visible = visible;
		_contentFactory = content;

		Registration guard = secured.guard(this::retireRefusedContent);
		addCleanupAction(guard::dispose);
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
	 * The control currently displayed: the content, or what stands for refused content. {@code null}
	 * while the visibility condition does not hold, and between the retirement of the content and the
	 * display of what replaces it, also while the guard is not displayed.
	 */
	public ReactControl getActive() {
		return getContent();
	}

	@Override
	protected void beforeContentDisplayed() {
		super.beforeContentDisplayed();
		update();
	}

	/**
	 * Retires the content if it must not learn the checked object that is about to be announced.
	 *
	 * <p>
	 * Only takes away: other channels do not have their new values yet. What is displayed instead is
	 * decided when they do.
	 * </p>
	 */
	private void retireRefusedContent() {
		if (isDisposed() || !_unitContent || mayLearnUpcomingObject()) {
			return;
		}
		if (!isWithheld()) {
			_display = Display.EMPTY;
			_pending = true;
			// Usually the regular listener has decided until then. It is not told if the input of the
			// check turns out to keep its value.
			ChannelNotificationScope.current().afterNotification(() -> {
				if (_pending) {
					update();
				}
			});
		}
		giveUpContent();
	}

	private boolean mayLearnUpcomingObject() {
		try {
			Object upcoming = _secured.getUpcomingValue();
			if (Objects.equals(upcoming, _allowedObject)) {
				return true;
			}
			// Content that is not displayed was not checked for another object.
			return !isWithheld() && isVisible() && check(() -> upcoming) == Display.CONTENT;
		} catch (RuntimeException ex) {
			// The object is unknown, so nothing allows the content. A failure that persists is reported
			// by the decision that follows.
			return false;
		}
	}

	private void update() {
		if (isDisposed()) {
			return;
		}
		boolean visible = isVisible();
		if (_unitContent && (!visible || isWithheld()) && !isObjectUnchanged()) {
			try {
				giveUpContent();
			} finally {
				// Not in the teardown of the content: a failure of the content created is reported where it
				// is created.
				decide(visible);
			}
		} else {
			decide(visible);
		}
	}

	private void decide(boolean visible) {
		Object[] checked = new Object[1];
		Display display = visible ? check(() -> checked[0] = _secured.getValue()) : Display.EMPTY;
		if (display == Display.CONTENT) {
			_allowedObject = snapshot(checked[0]);
		}
		if (display == _display && !_pending) {
			return;
		}
		_display = display;
		if (isDisplayPending()) {
			// What is needed is built when the guard is displayed again.
			_pending = true;
			withdraw(!visible || display == Display.CONTENT);
			return;
		}
		_pending = false;

		switch (display) {
			case CONTENT:
				displayContent();
				return;
			case EMPTY:
				withdraw(!visible);
				return;
			case DENIED:
				displayInstead(placeholder());
				return;
			case HIDDEN:
				displayInstead(ContentControls.toControl(List.of(), getViewContext()));
				return;
		}
		throw new IllegalArgumentException("No such display: " + display);
	}

	private void displayContent() {
		if (_unitContent) {
			restoreContent(isHidden());
			return;
		}
		ReactControl created = _contentFactory.get();
		if (_unitContent || _display != Display.CONTENT || isDisposed()) {
			// Creating the content wrote a channel: the decision has changed since, or the content was
			// created there.
			created.cleanupTree();
			return;
		}
		_unitContent = true;
		exchangeContent(created, isHidden());
	}

	private void displayInstead(ReactControl replacement) {
		_unitContent = false;
		_allowedObject = null;
		exchangeContent(replacement, isHidden());
	}

	/**
	 * Displays nothing.
	 *
	 * @param keepContent
	 *        Whether content of the unit is kept, since nothing refuses it.
	 */
	private void withdraw(boolean keepContent) {
		if (keepContent && _unitContent) {
			withholdContent(isHidden());
		} else {
			giveUpContent();
		}
	}

	private void giveUpContent() {
		if (_unitContent) {
			_unitContent = false;
			_allowedObject = null;
		}
		dropContent();
	}

	private boolean isVisible() {
		return _visible == null || _visible.holds();
	}

	/**
	 * Whether the checked object is still the one the content was allowed for. No access check.
	 */
	private boolean isObjectUnchanged() {
		if (_secured.isSecurityRoot()) {
			return true;
		}
		try {
			return Objects.equals(_secured.getValue(), _allowedObject);
		} catch (RuntimeException ex) {
			// The expression need not cope with an object the unit is not meant for.
			return false;
		}
	}

	/**
	 * The given value, independent of later changes of a collection.
	 */
	private static Object snapshot(Object value) {
		if (value instanceof Set<?> set) {
			return new LinkedHashSet<>(set);
		}
		return value instanceof Collection<?> collection ? new ArrayList<>(collection) : value;
	}

	private Display check(Supplier<Object> object) {
		return _access.isOffered() ? _access.decide(_secured, object) : Display.HIDDEN;
	}

	private ReactControl placeholder() {
		Resources resources = Resources.getInstance();
		ReactAlertControl result = new ReactAlertControl(getViewContext());
		result.show(Variant.WARNING, resources.getString(I18NConstants.NO_ACCESS_TITLE),
			resources.getString(_access.deniedReason()));
		// Like any other content that is no panel, the message stands off the edge of its place.
		return _flush ? new ReactInsetControl(getViewContext(), result) : result;
	}

}
