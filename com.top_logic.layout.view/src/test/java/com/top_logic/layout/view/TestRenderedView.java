/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.view;

import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

import junit.framework.Test;

import test.com.top_logic.layout.view.navigation.FixtureViews;
import test.com.top_logic.layout.view.security.AbstractModelAccessTest;

import com.top_logic.knowledge.wrap.person.Person;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.RegionalSettings;

/**
 * Tests the decision whether the control tree a browser tab holds is rendered again, kept for its
 * unsaved changes, or replaced: {@link RenderedView#matches(String, ViewElement, RegionalSettings, Person)} and
 * {@link RenderedView#unsavedChangesLost(boolean, Person, DialogManager)}.
 */
public class TestRenderedView extends AbstractModelAccessTest {

	/** The view file both view elements of the tests are read from. */
	private static final String VIEW = "rendered-view.view.xml";

	private static final String VIEW_PATH = "/WEB-INF/views/" + VIEW;

	private static final String OTHER_PATH = "/WEB-INF/views/other.view.xml";

	private ViewElement _view;

	private ViewElement _editedView;

	private DirtyChannel _window;

	private SSEUpdateQueue _queue;

	private ReactDialogManagerControl _dialogs;

	private static final RegionalSettings ENGLISH =
		new RegionalSettings(Locale.ENGLISH, TimeZone.getTimeZone("UTC"));

	private RenderedView _rendered;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_view = new FixtureViews(TestRenderedView.class).getView(VIEW);
		// Read again, as the loader does after the file was edited: another element tree.
		_editedView = new FixtureViews(TestRenderedView.class).getView(VIEW);
		_window = new DirtyChannel();
		_queue = new SSEUpdateQueue();
		_dialogs = new ReactDialogManagerControl(
			new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test")));
		_rendered = new RenderedView(VIEW_PATH, _view, ENGLISH, _responsible, _window);
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * Tests that the same view in the same language for the same user is rendered again, whatever
	 * it holds.
	 */
	public void testSameViewIsRenderedAgain() {
		_window.updateState(new Unsaved("form"), true);

		assertTrue(_rendered.matches(VIEW_PATH, _view, ENGLISH, _responsible));
	}

	/**
	 * Tests that another view file does not replace a tree holding unsaved changes.
	 */
	public void testOtherViewKeepsUnsaved() {
		Unsaved form = new Unsaved("form");
		_window.updateState(form, true);

		assertFalse(_rendered.matches(OTHER_PATH, _view, ENGLISH, _responsible));
		assertEquals(List.of(form), unsaved(false, _responsible));
	}

	/**
	 * Tests that an edited view file does not replace a tree holding unsaved changes.
	 */
	public void testEditedViewKeepsUnsaved() {
		Unsaved form = new Unsaved("form");
		_window.updateState(form, true);

		assertFalse(_rendered.matches(VIEW_PATH, _editedView, ENGLISH, _responsible));
		assertEquals(List.of(form), unsaved(false, _responsible));
	}

	/**
	 * Tests that a language change does not replace a tree holding unsaved changes.
	 */
	public void testLocaleChangeKeepsUnsaved() {
		Unsaved form = new Unsaved("form");
		_window.updateState(form, true);

		assertFalse(_rendered.matches(VIEW_PATH, _view, new RegionalSettings(Locale.GERMAN, ENGLISH.timeZone()), _responsible));
		assertEquals(List.of(form), unsaved(false, _responsible));
	}

	/**
	 * Tests that a tree displaying points in time in another time zone is not rendered again.
	 */
	public void testTimeZoneChange() {
		RegionalSettings elsewhere = new RegionalSettings(Locale.ENGLISH, TimeZone.getTimeZone("Asia/Tokyo"));

		assertFalse(_rendered.matches(VIEW_PATH, _view, elsewhere, _responsible));
	}

	/**
	 * Tests that the unsaved input of an open dialog keeps the tree as well, and that a form
	 * reported to both the window and its dialog is named once.
	 */
	public void testDialogInputKeepsUnsaved() {
		Unsaved dialogForm = new Unsaved("dialog form");
		DirtyChannel dialogChannel = new DirtyChannel(_window);
		dialogChannel.updateState(dialogForm, true);
		Unsaved detached = new Unsaved("detached dialog form");
		DirtyChannel detachedChannel = new DirtyChannel();
		detachedChannel.updateState(detached, true);
		openDialog(dialogChannel);
		openDialog(detachedChannel);

		assertEquals(List.of(dialogForm, detached), unsaved(false, _responsible));
	}

	/**
	 * Tests that a requested rebuild replaces the tree without asking.
	 */
	public void testRebuildReplaces() {
		_window.updateState(new Unsaved("form"), true);

		assertEquals(List.of(), unsaved(true, _responsible));
	}

	/**
	 * Tests that a tree built for another user is replaced without asking.
	 */
	public void testOtherUserReplaces() {
		_window.updateState(new Unsaved("form"), true);

		assertEquals(List.of(), unsaved(false, _outsider));
	}

	/**
	 * Tests that a tree holding nothing unsaved is replaced without asking.
	 */
	public void testNothingUnsavedReplaces() {
		openDialog(new DirtyChannel());

		assertEquals(List.of(), unsaved(false, _responsible));
	}

	private List<StateHandler> unsaved(boolean rebuildRequested, Person user) {
		return _rendered.unsavedChangesLost(rebuildRequested, user, _dialogs);
	}

	private void openDialog(DirtyChannel dirtyChannel) {
		ReactWindowControl window = new ReactWindowControl(_dialogs.getReactContext(), "dialog",
			DisplayDimension.px(450), () -> {
				// Not closed by these tests.
			});
		_dialogs.openDialog(false, window, dirtyChannel, result -> {
			// Not closed by these tests.
		});
	}

	/**
	 * A form with unsaved input.
	 */
	private static class Unsaved implements StateHandler {

		private final String _description;

		Unsaved(String description) {
			_description = description;
		}

		@Override
		public boolean isDirty() {
			return true;
		}

		@Override
		public boolean hasErrors() {
			return false;
		}

		@Override
		public void executeSave() {
			// Not exercised.
		}

		@Override
		public void executeDiscard() {
			// Not exercised.
		}

		@Override
		public String getDescription() {
			return _description;
		}
	}

	/**
	 * The suite, providing the persons the trees are built for.
	 */
	public static Test suite() {
		return suite(TestRenderedView.class);
	}

}
