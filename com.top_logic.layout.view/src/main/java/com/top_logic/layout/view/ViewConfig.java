/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.List;

import com.top_logic.basic.config.ApplicationConfig;
import com.top_logic.basic.config.ConfigurationItem;
import com.top_logic.basic.config.annotation.EntryTag;
import com.top_logic.basic.config.annotation.Format;
import com.top_logic.basic.config.annotation.Key;
import com.top_logic.basic.config.annotation.Mandatory;
import com.top_logic.basic.config.annotation.Name;
import com.top_logic.basic.config.annotation.Nullable;
import com.top_logic.basic.config.annotation.defaults.BooleanDefault;
import com.top_logic.basic.config.annotation.defaults.FormattedDefault;
import com.top_logic.basic.config.constraint.annotation.Constraint;
import com.top_logic.basic.config.constraint.impl.NonNegative;
import com.top_logic.basic.config.format.MillisFormat;

/**
 * Application-level configuration for the view system.
 *
 * <p>
 * Registered via {@link ApplicationConfig} and accessible from any module. Applications override
 * properties in their {@code .conf.config.xml} files.
 * </p>
 */
public interface ViewConfig extends ConfigurationItem {

	/** Configuration name for {@link #getDefaultView()}. */
	String DEFAULT_VIEW = "default-view";

	/** Configuration name for {@link #getEntryPoints()}. */
	String ENTRY_POINTS = "entry-points";

	/** Configuration name for {@link #getLoginView()}. */
	String LOGIN_VIEW = "login-view";

	/** Configuration name for {@link #getBusyDelay()}. */
	String BUSY_DELAY = "busy-delay";

	/** Configuration name for {@link #getDialogTitleViews()}. */
	String DIALOG_TITLE_VIEWS = "dialog-title-views";

	/**
	 * The name of the default view file loaded when the {@link ViewServlet} is accessed without a
	 * path (e.g. {@code /view/}).
	 *
	 * <p>
	 * The file is resolved relative to {@code /WEB-INF/views/} in the webapp.
	 * </p>
	 *
	 * <p>
	 * The default view is an entry point of the application, so it needs no entry in
	 * {@link #getEntryPoints()}.
	 * </p>
	 */
	@Name(DEFAULT_VIEW)
	@FormattedDefault("app.view.xml")
	@Format(ViewRefFormat.class)
	ViewRef getDefaultView();

	/**
	 * The views that a URL may name as the contents of a browser tab, besides the
	 * {@link #getDefaultView()}.
	 *
	 * <p>
	 * A view file is only part of the application's surface where it is listed here: a URL naming
	 * any other view is answered with "not found". Most view files are fragments of a display - a
	 * dialog, a menu, a page of a tab - which the enclosing view supplies with the channels they
	 * read, and which alone in a browser tab show nothing or fail. An entry point is a view that
	 * stands on its own.
	 * </p>
	 *
	 * <p>
	 * Keyed by {@link EntryPoint#getView()} so that the registrations of several modules merge into
	 * one list.
	 * </p>
	 */
	@Name(ENTRY_POINTS)
	@EntryTag("entry-point")
	@Key(EntryPoint.VIEW)
	List<EntryPoint> getEntryPoints();

	/**
	 * The view rendered for a session that belongs to no account, in place of whatever the URL
	 * names.
	 *
	 * <p>
	 * Every visitor reaches the application under an anonymous session. An application that has
	 * nothing to show a visitor names a login view here: a visitor then sees that view and nothing
	 * else, whether the URL names a route, the {@link #getDefaultView()} or one of the
	 * {@link #getEntryPoints()}. The requested URL is kept while it is displayed, so the page the
	 * visitor asked for is the one they reach once they are logged in.
	 * </p>
	 *
	 * <p>
	 * The exception is an entry point marked {@link EntryPoint#isAnonymous() anonymous}: a URL
	 * naming such a view shows it, because it is a page written for a visitor who has no account
	 * here.
	 * </p>
	 *
	 * <p>
	 * Unset for an application that shows itself to visitors, which then reaches its login through
	 * the display it renders for them.
	 * </p>
	 *
	 * <p>
	 * The file is resolved relative to {@code /WEB-INF/views/} in the webapp.
	 * </p>
	 */
	@Name(LOGIN_VIEW)
	@Nullable
	@Format(ViewRefFormat.class)
	ViewRef getLoginView();

	/**
	 * How long a command the user waits for may run before the page is locked.
	 *
	 * <p>
	 * Once a command the user has triggered has been running on the server for longer than this
	 * delay, the page shows a spinner and takes no further input until the command is done. A
	 * command done within the delay shows nothing. A delay of {@code 0} locks the page as soon as a
	 * command is sent.
	 * </p>
	 *
	 * <p>
	 * Given in milliseconds, or with a unit, e.g. {@code 500ms} or {@code 1s}.
	 * </p>
	 *
	 * @see ViewServlet#BUSY_DELAY_ATTR
	 */
	@Name(BUSY_DELAY)
	@FormattedDefault("500ms")
	@Format(MillisFormat.class)
	@Constraint(NonNegative.class)
	long getBusyDelay();

	/**
	 * Views every dialog shows in the title bar of its window, in front of its own commands, e.g. the
	 * help button.
	 *
	 * <p>
	 * A modal dialog covers the page, so what the page offers in its app bar is out of reach while
	 * the dialog is open. An entry lists a view that a dialog shows in its title bar instead -
	 * where the content of the dialog asks for it, see {@link DialogTitleView#getRequires()}.
	 * </p>
	 *
	 * <p>
	 * Keyed by {@link DialogTitleView#getView()} so that the registrations of several modules merge
	 * into one list.
	 * </p>
	 */
	@Name(DIALOG_TITLE_VIEWS)
	@EntryTag(DialogTitleView.TAG_NAME)
	@Key(DialogTitleView.VIEW)
	List<DialogTitleView> getDialogTitleViews();

	/**
	 * A view shown in the title bar of a dialog, see {@link ViewConfig#getDialogTitleViews()}.
	 */
	interface DialogTitleView extends ConfigurationItem {

		/** Tag of an entry of {@link ViewConfig#getDialogTitleViews()}. */
		String TAG_NAME = "dialog-title-view";

		/** Configuration name for {@link #getView()}. */
		String VIEW = "view";

		/** Configuration name for {@link #getRequires()}. */
		String REQUIRES = "requires";

		/**
		 * The view file, relative to {@code /WEB-INF/views/} in the webapp, e.g.
		 * {@code help-button.view.xml}.
		 */
		@Name(VIEW)
		@Mandatory
		@Format(ViewRefFormat.class)
		ViewRef getView();

		/**
		 * The key of a value the content of the dialog must
		 * {@link com.top_logic.layout.react.control.ReactControl#anchorValue(String, Object) anchor}
		 * for the view to be shown, e.g. {@code help} for the help page a view of the dialog names
		 * with its attribute {@link ViewElement.Config#getHelp() help}.
		 *
		 * <p>
		 * Empty for a view shown in the title bar of every dialog.
		 * </p>
		 */
		@Name(REQUIRES)
		@Nullable
		String getRequires();
	}

	/**
	 * A view that a URL may name as the contents of a browser tab.
	 */
	interface EntryPoint extends ConfigurationItem {

		/** Configuration name for {@link #getView()}. */
		String VIEW = "view";

		/** Configuration name for {@link #isAnonymous()}. */
		String ANONYMOUS = "anonymous";

		/** Configuration name for {@link #isHoldUrl()}. */
		String HOLD_URL = "hold-url";

		/**
		 * The view file, relative to {@code /WEB-INF/views/} in the webapp, e.g.
		 * {@code demo/pdf-demo.view.xml}.
		 */
		@Name(VIEW)
		@Mandatory
		@Format(ViewRefFormat.class)
		ViewRef getView();

		/**
		 * Whether the view is shown to a session that belongs to no account as well.
		 *
		 * <p>
		 * An application with a {@link ViewConfig#getLoginView() login view} shows that view to
		 * every anonymous session in place of whatever the URL names; an entry point marked here is
		 * the exception - a URL naming it shows it, e.g. a page that explains something to a
		 * visitor before they can log in.
		 * </p>
		 *
		 * <p>
		 * An application without a login view shows a visitor what the URL names anyway, so the
		 * setting says nothing there.
		 * </p>
		 */
		@Name(ANONYMOUS)
		@BooleanDefault(false)
		boolean isAnonymous();

		/**
		 * Whether the page keeps the URL it was opened with, instead of showing the route of its
		 * display in the address bar.
		 *
		 * <p>
		 * An entry point usually is an application of its own: the address bar follows the
		 * navigation inside it, and its addresses are deep links. A page whose address carries
		 * what the page is about - e.g. an invitation opened as {@code join.view.xml?token=...} -
		 * would lose that: its display has no route for the query, so the address composed from
		 * the display drops it, and a reload shows the page without it. Such an entry point holds
		 * its URL, the way the {@link ViewConfig#getLoginView() login view} holds the URL it stands
		 * in for: the address bar keeps the view file and the query, and a reload shows the same
		 * page again. Navigating inside the page then no longer changes the address bar.
		 * </p>
		 */
		@Name(HOLD_URL)
		boolean isHoldUrl();
	}
}
