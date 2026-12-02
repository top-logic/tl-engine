/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.security;

import java.util.function.Function;

import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.view.ViewContext;
import com.top_logic.layout.view.ViewUnitControl;
import com.top_logic.layout.view.channel.ChannelCondition;

/**
 * Shared access-control enforcement for UI units (navigation items, sidebar groups, tabs, accordion
 * sections, tiles).
 *
 * <p>
 * Every securable unit runs the same steps, each accepting {@code null} for a unit without
 * {@link AccessControl}:
 * </p>
 * <ol>
 * <li>{@link #contentContext(UnitAccess, ViewContext)} when its content context is created: the
 * {@link SecuredObject} of the unit is published to the content.</li>
 * <li>{@link #guard(UnitAccess, ChannelCondition, ViewContext, Function)} when the content is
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
			return new UnitHiding(visible, null, null, context);
		}
		boolean hidesDenied = access.isReactive() && access.getDenied() == DeniedUnitDisplay.HIDE;
		return new UnitHiding(visible, access, hidesDenied ? access.bind(context) : null, context);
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
	 */
	public static ReactControl guard(UnitAccess access, ChannelCondition visible, ViewContext contentContext,
			Function<ViewContext, ReactControl> content) {
		if (access == null) {
			return content.apply(contentContext);
		}
		// The content is built anew each time it becomes accessible again, from inside a channel
		// notification: a failure replaces only the content.
		return new AccessGuardControl(contentContext, access, access.bind(contentContext), visible,
			() -> ViewUnitControl.create(contentContext, content::apply));
	}

}
