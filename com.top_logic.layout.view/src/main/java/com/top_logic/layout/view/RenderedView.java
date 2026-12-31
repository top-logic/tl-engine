/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.col.TypedAnnotatable;
import com.top_logic.basic.col.TypedAnnotatable.Property;
import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.window.RegionalSettings;
import com.top_logic.layout.react.window.WindowEntry;

/**
 * Which view a browser tab currently renders, so that a reload can tell whether the tree the tab
 * still holds may be rendered again instead of being replaced.
 *
 * <p>
 * A {@link com.top_logic.layout.react.control.ReactControl} tolerates being rendered more than once,
 * and the tree itself lives in the tab's {@link WindowEntry} together with the window's update queue
 * and model scope. What a rebuild would throw away is everything the tree holds that is neither in a
 * channel nor in the personalization: the scroll position and expansion of a table, the input of a
 * form, the position of a pager.
 * </p>
 *
 * <p>
 * Reusing it is only correct for the same view rendered in the same language, with the same formats
 * and time zone, for the same user, which is what this record establishes: a different view path,
 * or a view file that {@link ViewLoader} has re-read after an edit, yields a different
 * {@link ViewElement} instance and hence a rebuild - and so does a language the tree was not built
 * in, because a control resolves its labels when it is created. That a language change costs the
 * tab its transient view state is the point at which the two interests part: the labels the user
 * came for are worth more than a scroll position. A tree is never reused for a different user: a
 * login applies to the window it happens in and keeps the session, so the window's tree, built for
 * the previous user, must be replaced however the login reached the window. Kept in the browser
 * tab's {@link SubSessionContext}, which dies together with the window registry when
 * {@link com.top_logic.layout.view.login.PendingSessionAction a logout} replaces the session.
 * </p>
 *
 * <p>
 * A tree that no longer matches is replaced - unless it still holds unsaved changes the user has not
 * decided about, see {@link #unsavedChangesLost(boolean, Person, DialogManager)}.
 * </p>
 *
 * @param viewPath
 *        The path of the rendered {@code .view.xml}, {@code null} in a window whose content is not
 *        named by its URL but built by its {@link WindowEntry#getControlProvider() provider}.
 * @param source
 *        The {@link ViewElement} the tree was built from, compared by identity to detect a view file
 *        that has been edited in the meantime. {@code null} in a window without {@code viewPath}.
 * @param settings
 *        The language the tree resolved its labels in, with the formats and the time zone it displays
 *        numbers and dates in.
 * @param user
 *        The user the tree was built for, see {@link TLSubSessionContext#getPerson()}.
 * @param dirtyChannel
 *        The {@link DirtyChannel} of the window's root view context, to which every form of the tree
 *        reports its unsaved changes.
 */
public record RenderedView(String viewPath, ViewElement source, RegionalSettings settings, Person user,
		DirtyChannel dirtyChannel) {

	private static final Property<RenderedView> CURRENT =
		TypedAnnotatable.property(RenderedView.class, "renderedView");

	/**
	 * What the given browser tab renders, or {@code null} if it renders nothing yet.
	 */
	public static RenderedView lookup(SubSessionContext subSession) {
		return subSession == null ? null : subSession.get(CURRENT);
	}

	/**
	 * Remembers what the browser tab renders, replacing any previous entry.
	 *
	 * <p>
	 * Does nothing when there is no sub-session to remember it in; the tree is then simply rebuilt on
	 * the next request.
	 * </p>
	 */
	public static void store(SubSessionContext subSession, RenderedView view) {
		if (subSession != null) {
			subSession.set(CURRENT, view);
		}
	}

	/**
	 * Whether a tree built for this view can be rendered again for the given request.
	 *
	 * @param requestedPath
	 *        The requested view path.
	 * @param loaded
	 *        The {@link ViewElement} currently loaded for that path.
	 * @param requestedSettings
	 *        The language, formats and time zone the request renders in.
	 * @param requestedUser
	 *        The user the request renders for.
	 */
	public boolean matches(String requestedPath, ViewElement loaded, RegionalSettings requestedSettings,
			Person requestedUser) {
		return Objects.equals(viewPath, requestedPath) && source == loaded && settings.equals(requestedSettings)
			&& Objects.equals(user, requestedUser);
	}

	/**
	 * The unsaved changes that replacing the tree built for this view would throw away, where the
	 * user is to be asked about them first.
	 *
	 * <p>
	 * Called for a tree that does not
	 * {@link #matches(String, ViewElement, RegionalSettings, Person) match} the request but is
	 * still valid: another view file is requested, the view file was edited in the meantime, or the
	 * language, the formats or the time zone changed. Such a tree is replaced only once the user
	 * has decided about its unsaved changes - those of its forms and those of the dialogs open in
	 * the window.
	 * </p>
	 *
	 * <p>
	 * Nothing is asked where the tree has to go whatever it holds: what the tree was built from is
	 * gone, or another user is logged in, for whom the changes of the previous one are not to be
	 * kept.
	 * </p>
	 *
	 * @param unsavedDiscarded
	 *        Whether the window demands its tree to be replaced whatever it holds, see
	 *        {@link WindowEntry#isUnsavedDiscarded()}.
	 * @param requestedUser
	 *        The user the request renders for.
	 * @param dialogs
	 *        The dialogs open in the window, {@code null} for none.
	 * @return The handlers of the unsaved changes, each once; empty if the tree may be replaced
	 *         without asking.
	 */
	public List<StateHandler> unsavedChangesLost(boolean unsavedDiscarded, Person requestedUser,
			DialogManager dialogs) {
		if (unsavedDiscarded || !Objects.equals(user, requestedUser)) {
			return List.of();
		}
		return unsavedChanges(dialogs);
	}

	/**
	 * The unsaved changes the tree built for this view holds: those of its forms and those of the
	 * dialogs open in the window.
	 *
	 * @param dialogs
	 *        The dialogs open in the window, {@code null} for none.
	 * @return The handlers of the unsaved changes, each once.
	 */
	public List<StateHandler> unsavedChanges(DialogManager dialogs) {
		Set<StateHandler> result = new LinkedHashSet<>();
		if (dirtyChannel != null) {
			result.addAll(dirtyChannel.getDirtyHandlers());
		}
		if (dialogs != null) {
			result.addAll(dialogs.dirtyHandlers());
		}
		return List.copyOf(result);
	}

	/**
	 * The unsaved changes of the given browser tab, see {@link #unsavedChanges(DialogManager)}.
	 *
	 * <p>
	 * For a command that changes what the whole tab displays - its language, for instance - and
	 * asks about the unsaved changes before it does.
	 * </p>
	 *
	 * @param subSession
	 *        The sub-session of the browser tab.
	 * @param dialogs
	 *        The dialogs open in the tab, {@code null} for none.
	 * @return The handlers of the unsaved changes, each once.
	 */
	public static List<StateHandler> unsavedChanges(SubSessionContext subSession, DialogManager dialogs) {
		RenderedView rendered = lookup(subSession);
		if (rendered == null) {
			return dialogs == null ? List.of() : dialogs.dirtyHandlers();
		}
		return rendered.unsavedChanges(dialogs);
	}

}
