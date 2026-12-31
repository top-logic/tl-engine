/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view.element;

import com.top_logic.basic.util.ResKey;
import com.top_logic.layout.view.ViewContext;

/**
 * The title of the nearest enclosing element that heads its content with one, e.g. a window, a panel
 * or the section of an accordion.
 *
 * <p>
 * A {@link CommandScopeElement} with a {@link CommandScopeElement#getContentTitle() title}, a
 * {@link ContentSection} and a section of a {@link SideRailElement} with a label establish this scope
 * in the {@link ViewContext} of their content, so that content can name itself
 * after the element displaying it - a form, for instance, in the confirmation about its unsaved
 * changes.
 * </p>
 */
public final class TitleScope {

	private final ResKey _title;

	/**
	 * Creates a {@link TitleScope}.
	 *
	 * @param title
	 *        See {@link #getTitle()}.
	 */
	public TitleScope(ResKey title) {
		_title = title;
	}

	/**
	 * The title of the enclosing element.
	 */
	public ResKey getTitle() {
		return _title;
	}

	/**
	 * The context for the content of an element with the given title.
	 *
	 * @param context
	 *        The context of the element.
	 * @param title
	 *        The title of the element, {@code null} for an element without one: the content keeps the
	 *        title around it.
	 */
	public static ViewContext titled(ViewContext context, ResKey title) {
		return title == null ? context : context.withScope(TitleScope.class, new TitleScope(title));
	}

	/**
	 * The title of the nearest enclosing titled element of the given context.
	 *
	 * @param context
	 *        The context of the content.
	 * @return The title, or {@code null} if no enclosing element has one.
	 */
	public static ResKey titleOf(ViewContext context) {
		TitleScope scope = context.getScope(TitleScope.class);
		return scope == null ? null : scope.getTitle();
	}

}
