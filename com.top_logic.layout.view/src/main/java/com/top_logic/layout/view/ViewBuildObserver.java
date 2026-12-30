/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.function.Supplier;

import com.top_logic.basic.config.Location;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;

/**
 * Follows how a page is built, for a check that builds it without displaying it.
 *
 * <p>
 * A unit of a page that cannot be built is replaced by a placeholder, and the content of a tab, a
 * navigation item or another unit is built when the user opens it. Neither is visible to the one
 * building the page. An observer is told about both. It is established as
 * {@link ViewContext#withScope(Class, Object) scope} of the page and is also in scope of the contexts
 * created within the page.
 * </p>
 */
public interface ViewBuildObserver {

	/**
	 * A part of the page could not be loaded or built, and a placeholder takes its place.
	 *
	 * @param viewPath
	 *        The full path of the view file the part belongs to, {@code null} when the part belongs to
	 *        the page itself.
	 * @param problem
	 *        The failure, also one the user is told about because it is no malfunction.
	 */
	void unitFailed(String viewPath, Throwable problem);

	/**
	 * The page has a unit whose content is built on demand.
	 *
	 * @param location
	 *        Where the unit is configured.
	 * @param content
	 *        Builds the content.
	 * @return What the page uses to build the content.
	 */
	Supplier<ReactControl> deferred(Location location, Supplier<ReactControl> content);

	/**
	 * Announces a unit whose content is built on demand.
	 *
	 * @param context
	 *        The context of the unit.
	 * @param location
	 *        Where the unit is configured.
	 * @param content
	 *        Builds the content.
	 * @return The supplier to build the content with.
	 */
	static Supplier<ReactControl> announce(ViewContext context, Location location, Supplier<ReactControl> content) {
		ViewBuildObserver observer = context.getScope(ViewBuildObserver.class);
		return observer == null ? content : observer.deferred(location, content);
	}

	/**
	 * Reports a part of the page that could not be loaded or built.
	 *
	 * @param context
	 *        The context the part should have been built in.
	 * @param viewPath
	 *        The full path of the view file the part shows, {@code null} for a part of the view file
	 *        around it.
	 * @param problem
	 *        The failure.
	 */
	static void reportFailure(ReactContext context, String viewPath, Throwable problem) {
		if (context instanceof ViewContext viewContext) {
			ViewBuildObserver observer = viewContext.getScope(ViewBuildObserver.class);
			if (observer != null) {
				observer.unitFailed(viewPath != null ? viewPath : ViewUnitControl.enclosingView(viewContext), problem);
			}
		}
	}

}
