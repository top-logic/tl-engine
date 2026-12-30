/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.function.Supplier;

import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.Location;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;

/**
 * Follows how a page is built, for a check that builds it without displaying it.
 *
 * <p>
 * A unit of a page that cannot be built is replaced by a placeholder, and the content of a tab, a
 * navigation item or another unit is built when the user opens it, the arrangement for another width
 * of the window when the window has it. Neither is visible to the one building the page. An observer
 * is told about both, and may provide the views the page references. It is established as
 * {@link ViewContext#withScope(Class, Object) scope} of the page and is also in scope of the contexts
 * created within the page.
 * </p>
 */
public interface ViewBuildObserver {

	/**
	 * The view to show for the given view file.
	 *
	 * @param viewPath
	 *        The full path of the view file.
	 * @return The view, {@code null} for the one {@link ViewLoader#getOrLoadView(String) loaded} from
	 *         the file.
	 * @throws ConfigurationException
	 *         If there is no usable view for the file.
	 */
	ViewElement provideView(String viewPath) throws ConfigurationException;

	/**
	 * The page shows a view file as a part of it.
	 *
	 * @param context
	 *        The context the view is about to be built in.
	 * @param viewPath
	 *        The full path of the view file.
	 * @return The context to build the view in.
	 */
	ViewContext enterView(ViewContext context, String viewPath);

	/**
	 * A part of the page could not be loaded or built, and a placeholder takes its place.
	 *
	 * @param context
	 *        The context the part should have been built in.
	 * @param viewPath
	 *        The full path of the view file the part belongs to, {@code null} when the part belongs to
	 *        the page itself.
	 * @param problem
	 *        The failure, also one the user is told about because it is no malfunction.
	 */
	void unitFailed(ViewContext context, String viewPath, Throwable problem);

	/**
	 * The page has a unit whose content is built on demand.
	 *
	 * @param context
	 *        The context the unit is displayed in.
	 * @param location
	 *        Where the unit is configured.
	 * @param content
	 *        Builds the content.
	 * @return What the page uses to build the content.
	 */
	Supplier<ReactControl> deferred(ViewContext context, Location location, Supplier<ReactControl> content);

	/**
	 * The page has content it does not display, because a condition does not hold or an access check
	 * does not allow it.
	 *
	 * @param context
	 *        The context the content would be displayed in.
	 * @param content
	 *        Builds the content. The page does not take it over, the caller has to dispose it.
	 */
	void withheld(ViewContext context, Supplier<ReactControl> content);

	/**
	 * Loads the view a part of the page shows.
	 *
	 * @param context
	 *        The context the view is shown in.
	 * @param viewPath
	 *        The full path of the view file.
	 * @throws ConfigurationException
	 *         If the view cannot be loaded.
	 */
	static ViewElement loadView(ViewContext context, String viewPath) throws ConfigurationException {
		ViewBuildObserver observer = context.getScope(ViewBuildObserver.class);
		ViewElement provided = observer == null ? null : observer.provideView(viewPath);
		return provided != null ? provided : ViewLoader.getOrLoadView(viewPath);
	}

	/**
	 * The context to build the content of the given view file in.
	 *
	 * @param context
	 *        The context the view is shown in.
	 * @param viewPath
	 *        The full path of the view file.
	 */
	static ViewContext enter(ViewContext context, String viewPath) {
		ViewBuildObserver observer = context.getScope(ViewBuildObserver.class);
		return observer == null ? context : observer.enterView(context, viewPath);
	}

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
		return observer == null ? content : observer.deferred(context, location, content);
	}

	/**
	 * Announces content that is not displayed when its container is built.
	 *
	 * @param context
	 *        The context the content would be displayed in.
	 * @param content
	 *        Builds the content.
	 */
	static void announceWithheld(ViewContext context, Supplier<ReactControl> content) {
		ViewBuildObserver observer = context.getScope(ViewBuildObserver.class);
		if (observer != null) {
			observer.withheld(context, content);
		}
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
				observer.unitFailed(viewContext,
					viewPath != null ? viewPath : ViewUnitControl.enclosingView(viewContext), problem);
			}
		}
	}

}
