/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import java.util.Set;
import java.util.function.Function;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelCondition;
import com.top_logic.layout.view.security.UnitAccess.Display;

/**
 * Shared access-control enforcement for UI units (navigation items, sidebar groups, tabs, accordion
 * sections, side rail sections, tiles).
 *
 * <p>
 * Every securable unit runs the same steps, each accepting {@code null} for a unit without
 * {@link AccessControl}:
 * </p>
 * <ol>
 * <li>{@link #contentContext(UnitAccess, ViewContext)} when its content context is created: the
 * {@link SecuredObject} of the unit is published to the content.</li>
 * <li>{@link #guard(UnitAccess, ChannelCondition, ViewContext, Function, boolean)} when the content is
 * created: the content is displayed as the access check decides for the current object of the
 * unit, and is not created at all while the user can perform the operation on no object.</li>
 * <li>{@link #hiding(UnitAccess, ChannelCondition, ViewContext)} when the container builds the
 * entry of the unit: the unit is left out of its container for as long as the user can perform its
 * operation on no object, and a unit {@link DeniedUnitDisplay#HIDE hidden} while it is denied for as
 * long as the check fails on its object.</li>
 * </ol>
 *
 * <p>
 * A unit is always built: whether the user can perform its operation at all is part of its current
 * display, decided anew after every commit, since the user may gain or lose a role during the
 * session.
 * </p>
 *
 * <p>
 * The last two steps also take the visibility condition of the unit, if it has one: while it does
 * not hold, the unit is left out of its container and shows no content, and the access check is
 * not consulted.
 * </p>
 */
public class AccessChecks {

	/** The outcomes of a check that leave out a unit {@link DeniedUnitDisplay#HIDE hidden} while denied. */
	private static final Set<Display> LEFT_OUT_WHEN_HIDDEN = Set.of(Display.DENIED);

	/** The outcomes of a check that do not allow the content of a unit. */
	private static final Set<Display> LEFT_OUT_UNLESS_ALLOWED = Set.of(Display.HIDDEN, Display.EMPTY, Display.DENIED);

	/**
	 * Whether the current user can currently perform the operation of the given access check on
	 * any object.
	 *
	 * @param access
	 *        The access check of the unit, {@code null} when the unit is not guarded.
	 * @return {@code true} for a unit without access check.
	 *
	 * @see UnitAccess#isOffered()
	 */
	public static boolean isOffered(UnitAccess access) {
		return access == null || access.isOffered();
	}

	/**
	 * The context the content of a UI unit with the given access check is built in.
	 *
	 * <p>
	 * Publishes the {@link SecuredObject} of the unit in the given context, so that commands in the
	 * content can check their operation on it (see {@link SecuredObject#of(ViewContext)}).
	 * </p>
	 *
	 * @param access
	 *        The access check of the unit, {@code null} when the unit is not guarded.
	 * @param context
	 *        The context of the content without the unit's object.
	 */
	public static ViewContext contentContext(UnitAccess access, ViewContext context) {
		if (access == null) {
			return context;
		}
		return context.withScope(SecuredObject.class, access.bind(context));
	}

	/**
	 * The state telling whether a UI unit is currently left out of its container: while its
	 * visibility condition does not hold, while the current user can perform its operation on no
	 * object at all (see {@link UnitAccess#isOffered()}), or while its operation is refused on its
	 * object and it is configured to be {@link DeniedUnitDisplay#HIDE hidden} then.
	 *
	 * <p>
	 * Each container implements the state once for its kind of entry: it builds the entry as
	 * {@link UnitHiding#isHidden() hidden} or not, and {@link UnitHiding#bind(ReactControl,
	 * java.util.function.Consumer) binds} the state to its control to draw or leave out the entry
	 * when the state changes.
	 * </p>
	 *
	 * @param access
	 *        The access check of the unit, {@code null} when the unit is not guarded.
	 * @param visible
	 *        The visibility condition of the unit bound to the session, {@code null} when the unit
	 *        has none.
	 * @param context
	 *        The context the unit is displayed in.
	 * @return {@code null} when the unit is never left out: it has neither a visibility condition
	 *         nor an access check.
	 */
	public static UnitHiding hiding(UnitAccess access, ChannelCondition visible, ViewContext context) {
		if (access == null) {
			if (visible == null) {
				return null;
			}
			return new UnitHiding(visible, null, null, LEFT_OUT_WHEN_HIDDEN, context);
		}
		boolean hidesDenied = access.isReactive() && access.getDenied() == DeniedUnitDisplay.HIDE;
		return new UnitHiding(visible, access, hidesDenied ? access.bind(context) : null, LEFT_OUT_WHEN_HIDDEN,
			context);
	}

	/**
	 * The state telling whether the container of a UI unit must not show anything derived from the
	 * content of the unit, e.g. a badge counting it: always, except while the visibility condition of
	 * the unit holds and its access check allows the content.
	 *
	 * <p>
	 * In contrast to {@link #hiding(UnitAccess, ChannelCondition, ViewContext)}, the state also covers a
	 * unit that is shown with a placeholder or without an object.
	 * </p>
	 *
	 * @param access
	 *        The access check of the unit, {@code null} when the unit is not guarded.
	 * @param visible
	 *        The visibility condition of the unit bound to the session, {@code null} when the unit
	 *        has none.
	 * @param context
	 *        The context the unit is displayed in.
	 * @return {@link UnitHiding#isHidden() Hidden} while nothing may be shown; {@code null} for a unit
	 *         without access check, which has nothing to withhold.
	 */
	public static UnitHiding withholding(UnitAccess access, ChannelCondition visible, ViewContext context) {
		if (access == null) {
			return null;
		}
		return new UnitHiding(visible, access, access.bind(context), LEFT_OUT_UNLESS_ALLOWED, context);
	}

	/**
	 * Creates the content of a UI unit with the given access check.
	 *
	 * <p>
	 * The content is wrapped in an {@link AccessGuardControl} that creates and displays it while the
	 * operation is allowed on the current object of the unit (the security root for a unit without
	 * object). While the given visibility condition does not hold, the guard shows no content and
	 * does not consult the check.
	 * </p>
	 *
	 * @param access
	 *        The access check of the unit, {@code null} when the unit is not guarded.
	 * @param visible
	 *        The visibility condition of the unit bound to the session, {@code null} when the unit
	 *        has none.
	 * @param contentContext
	 *        The context created by {@link #contentContext(UnitAccess, ViewContext)}.
	 * @param content
	 *        Creates the content in the given context.
	 * @param flush
	 *        Whether the content reaches the edges of its place: the placeholder is then inset, like the
	 *        content of a page or a pane. {@code false} where the place itself keeps its content off its
	 *        edges, as the section of an accordion does.
	 */
	public static ReactControl guard(UnitAccess access, ChannelCondition visible, ViewContext contentContext,
			Function<ViewContext, ReactControl> content, boolean flush) {
		if (access == null) {
			return content.apply(contentContext);
		}
		// The content is built anew each time it becomes accessible again, from inside a channel
		// notification: a failure replaces only the content.
		return new AccessGuardControl(contentContext, access, access.bind(contentContext), visible,
			() -> ViewUnitControl.create(contentContext, content::apply), flush);
	}

}
