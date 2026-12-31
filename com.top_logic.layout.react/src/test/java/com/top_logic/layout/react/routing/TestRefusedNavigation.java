/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.layout.react.routing;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.gui.ThemeFactory;
import com.top_logic.layout.DisplayDimension;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.button.I18NConstants;
import com.top_logic.layout.react.control.button.MessageButtonType;
import com.top_logic.layout.react.control.button.ReactButtonControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.overlay.DialogHandle;
import com.top_logic.layout.react.control.overlay.DialogManager;
import com.top_logic.layout.react.control.overlay.ReactDialogManagerControl;
import com.top_logic.layout.react.control.overlay.ReactWindowControl;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.react.dirty.DirtyChannel;
import com.top_logic.layout.react.dirty.StateHandler;
import com.top_logic.layout.react.protocol.RouteResumeEvent;
import com.top_logic.layout.react.protocol.SSEEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.util.Resources;

/**
 * Tests how a move of the browser treats the dialogs opened on the page it leaves
 * ({@link RefusedNavigation#leavesPage(RouteManager, String)},
 * {@link RefusedNavigation#refuseForDialogs(SSEUpdateQueue)},
 * {@link RefusedNavigation#closeDialogs(SSEUpdateQueue)}).
 */
public class TestRefusedNavigation extends TestCase {

	/** The route of the default view the display shows, as the client requests it on a reload. */
	private static final String SHOWN = "constraints";

	/** Another route of the same view. */
	private static final String OTHER = "symbols";

	/** The page path of a view other than the default view. */
	private static final String VIEW_FILE = "demo/other.view.xml";

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	private ReactDialogManagerControl _dialogs;

	private RouteManager _routeManager;

	private List<String> _closed;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
		_dialogs = new ReactDialogManagerControl(_context);
		_queue.setRootControl(_dialogs);
		_routeManager = new RouteManager();
		_closed = new ArrayList<>();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * Tests that a URL other than the one shown leaves the page, also within the same view.
	 */
	public void testOtherUrlLeavesPage() {
		Navigation navigation = display(_routeManager, "", SHOWN);

		assertTrue(RefusedNavigation.leavesPage(_routeManager, OTHER));

		navigation.unload();
		assertTrue("Also while the tree is detached.", RefusedNavigation.leavesPage(_routeManager, OTHER));
	}

	/**
	 * Tests that a reload of the URL shown stays on the page, so that it neither refuses for the
	 * unsaved input of a dialog nor closes the dialogs.
	 *
	 * <p>
	 * The reload is decided as the page load does: after the old page unloaded, which detaches the
	 * tree, so that the display composes no URL any more, and with the route of the default view
	 * the request names.
	 * </p>
	 */
	public void testReloadStaysOnPage() {
		Navigation navigation = display(_routeManager, "", SHOWN);
		open("edited", dirtyChannel(new StubHandler("form")));
		open("plain", null);

		navigation.unload();
		assertEquals("A detached tree composes no URL.", "", _routeManager.currentUrl());
		assertEquals("The client still shows the URL of the page.", SHOWN, _routeManager.shownUrl());

		assertFalse("A reload is no move away from the page.",
			RefusedNavigation.leavesPage(_routeManager, SHOWN));
		assertEquals("The dialogs stay open.", 2, openDialogs());
	}

	/**
	 * Tests that a reload of the URL shown stays on the page for a view addressed by its file.
	 */
	public void testReloadOfNamedViewStaysOnPage() {
		Navigation navigation = display(_routeManager, VIEW_FILE, VIEW_FILE + "/" + SHOWN);
		navigation.unload();

		assertFalse(RefusedNavigation.leavesPage(_routeManager, VIEW_FILE + "/" + SHOWN));
		assertTrue(RefusedNavigation.leavesPage(_routeManager, VIEW_FILE + "/" + OTHER));
	}

	/**
	 * Tests that deciding in the question closes the dialogs, so that a dialog whose input was
	 * discarded never stays behind, even if the resumed move is refused again.
	 */
	public void testDiscardClosesDialogs() {
		StubHandler form = new StubHandler("form");
		open("edited", dirtyChannel(form));
		open("plain", null);

		RefusedNavigation.askAndResume(_queue,
			new ChannelVetoException(List.of(form), () -> {
				// Not retried.
			}), resume());
		click(topDialog(), Resources.getInstance().getString(I18NConstants.BUTTON_DISCARD));

		assertTrue("The input is discarded.", form._discarded);
		assertEquals("No dialog is left.", 0, openDialogs());
		assertEquals(List.of("plain", "edited"), _closed);
	}

	/**
	 * Tests that cancelling the question keeps the dialogs and their input.
	 */
	public void testCancelKeepsDialogs() {
		StubHandler form = new StubHandler("form");
		open("edited", dirtyChannel(form));

		RefusedNavigation.askAndResume(_queue,
			new ChannelVetoException(List.of(form), () -> {
				// Not retried.
			}), resume());
		click(topDialog(), Resources.getInstance().getString(MessageButtonType.CANCEL.getButtonLabelKey()));

		assertFalse("The input is kept.", form._discarded);
		assertEquals("The dialog stays open.", 1, openDialogs());
	}

	/**
	 * Tests that unsaved input in a dialog refuses leaving the page, naming its handler.
	 */
	public void testDirtyDialogRefuses() {
		StubHandler form = new StubHandler("form");
		open("edited", dirtyChannel(form));

		try {
			RefusedNavigation.refuseForDialogs(_queue);
			fail("Unsaved input in a dialog refuses leaving the page.");
		} catch (ChannelVetoException ex) {
			assertEquals(List.of(form), ex.getDirtyHandlers());
		}
		assertEquals("Refusing closes nothing.", 1, openDialogs());
	}

	/**
	 * Tests that dialogs without unsaved input do not refuse leaving the page, and are closed once it
	 * is left.
	 */
	public void testCleanDialogsAreClosed() {
		open("clean", new DirtyChannel());
		open("plain", null);

		RefusedNavigation.refuseForDialogs(_queue);
		RefusedNavigation.closeDialogs(_queue);

		assertEquals(List.of("plain", "clean"), _closed);
		assertEquals(0, openDialogs());
	}

	/**
	 * Tests that closing the dialogs of a left page keeps a dialog that is not closable, and the one
	 * below it.
	 */
	public void testSuspendedDialogStaysOpen() {
		open("bottom", null);
		DialogHandle suspended = open("suspended", null);
		open("top", null);
		suspended.setClosable(false);

		RefusedNavigation.closeDialogs(_queue);

		assertEquals(List.of("top"), _closed);
		assertEquals(2, openDialogs());
	}

	/**
	 * Tests that the question about a refused move names the unsaved input of the dialogs together
	 * with the handlers of the veto, each once.
	 */
	public void testQuestionNamesDialogAndVetoOnce() {
		StubHandler dialogForm = new StubHandler("dialog form");
		StubHandler pageForm = new StubHandler("page form");
		open("edited", dirtyChannel(dialogForm));

		ChannelVetoException veto = new ChannelVetoException(List.of(pageForm, dialogForm), () -> {
			// Not retried.
		});
		RefusedNavigation.askAndResume(_queue, veto, resume());

		assertEquals("The question opens above the dialog.", 2, openDialogs());
		assertEquals(List.of("• dialog form", "• page form"), entries(topDialog()));
	}

	/**
	 * Tests that a move refused while the question about an earlier one is open replaces that
	 * question, also after a cancelled one, and keeps the other dialogs.
	 */
	public void testQuestionReplacesPendingOne() {
		StubHandler form = new StubHandler("form");
		open("edited", dirtyChannel(form));
		ChannelVetoException veto = new ChannelVetoException(List.of(form), () -> {
			// Not retried.
		});

		RefusedNavigation.askAndResume(_queue, veto, resume());
		RefusedNavigation.askAndResume(_queue, veto, resume());
		assertEquals("There is one question above the dialog.", 2, openDialogs());

		click(topDialog(), Resources.getInstance().getString(MessageButtonType.CANCEL.getButtonLabelKey()));
		assertEquals("The dialog is left.", 1, openDialogs());

		RefusedNavigation.askAndResume(_queue, veto, resume());
		assertEquals(2, openDialogs());
		assertEquals("The dialog has never been closed.", List.of(), _closed);
	}

	/**
	 * Tests that a question about an earlier move that cannot be closed does not keep the current one
	 * from being asked, and that a queue shut down no longer refers to it.
	 */
	public void testQuestionInPlaceOfFailingOne() {
		StubHandler form = new StubHandler("form");
		DialogHandle failing = _dialogs.openDialog(false, new ReactTextControl(_context, "earlier"), result -> {
			throw new IllegalStateException("Failure provoked by the test.");
		});
		_queue.setPendingQuestion(failing);

		RefusedNavigation.askAndResume(_queue, new ChannelVetoException(List.of(form), () -> {
			// Not retried.
		}), resume());

		assertEquals(1, openDialogs());
		assertEquals(List.of("\u2022 form"), entries(topDialog()));
		assertNotSame(failing, _queue.getPendingQuestion());

		_queue.shutdown();
		assertNull(_queue.getPendingQuestion());
	}

	/**
	 * Tests that the browser makes its move once the user has decided, although a dialog of the page
	 * fails to be disposed.
	 */
	public void testResumeDespiteFailingDialog() {
		StubHandler form = new StubHandler("form");
		ReactTextControl content = new ReactTextControl(_context, "failing");
		content.addCleanupAction(() -> {
			throw new IllegalStateException("Failure provoked by the test.");
		});
		_dialogs.openDialog(false, content, result -> _closed.add("failing"));
		List<SSEEvent> sent = new ArrayList<>();
		SSEEvent resume = resume();
		RefusedNavigation.askAndResume(new SSEUpdateQueue() {
			@Override
			public DialogManager getDialogManager() {
				return _dialogs;
			}

			@Override
			public ReactControl getRootControl() {
				return _dialogs;
			}

			@Override
			public void enqueue(SSEEvent event) {
				sent.add(event);
			}
		}, new ChannelVetoException(List.of(form), () -> {
			// Not retried.
		}), resume);

		try {
			click(topDialog(), Resources.getInstance().getString(I18NConstants.BUTTON_DISCARD));
		} catch (IllegalStateException ex) {
			assertEquals("Failure provoked by the test.", ex.getMessage());
		}

		assertEquals(List.of(resume), sent);
		assertEquals(0, openDialogs());
		assertEquals(List.of("failing"), _closed);
	}

	/**
	 * Displays the given URL: adopted by a participant of the display, and reported to the client.
	 */
	private static Navigation display(RouteManager routeManager, String pagePath, String url) {
		routeManager.setPagePath(pagePath);
		routeManager.adoptUrl(url);
		Navigation participant = new Navigation(routeManager, List.of(
			RoutePattern.compile("/" + SHOWN, SHOWN),
			RoutePattern.compile("/" + OTHER, OTHER)));
		routeManager.register(participant);
		routeManager.finishAdoption();
		assertEquals(url, routeManager.currentUrl());
		return participant;
	}

	private static RouteResumeEvent resume() {
		return RouteResumeEvent.create().setUrl(OTHER);
	}

	private static void click(ReactControl control, String label) {
		ReactButtonControl button = findButton(control, label);
		assertNotNull("The question offers '" + label + "'.", button);
		button.executeCommand(ReactButtonControl.CMD_CLICK, Map.of());
	}

	private static ReactButtonControl findButton(ReactControl control, String label) {
		if (control instanceof ReactButtonControl button
			&& button.scriptingScalarState().containsValue(label)) {
			return button;
		}
		for (ReactControl child : control.displayedChildren()) {
			ReactButtonControl found = findButton(child, label);
			if (found != null) {
				return found;
			}
		}
		return null;
	}

	private DialogHandle open(String name, DirtyChannel dirtyChannel) {
		ReactWindowControl window = new ReactWindowControl(_context, name, DisplayDimension.px(450), () -> {
			// The window's own close button is not exercised here.
		});
		return _dialogs.openDialog(true, window, dirtyChannel, result -> _closed.add(name));
	}

	private static DirtyChannel dirtyChannel(StateHandler dirty) {
		DirtyChannel result = new DirtyChannel();
		result.updateState(dirty, true);
		return result;
	}

	private int openDialogs() {
		return _dialogs.displayedChildren().size();
	}

	private ReactControl topDialog() {
		List<ReactControl> dialogs = _dialogs.displayedChildren();
		return dialogs.get(dialogs.size() - 1);
	}

	private static List<String> entries(ReactControl control) {
		List<String> result = new ArrayList<>();
		collectEntries(control, result);
		return result;
	}

	private static void collectEntries(ReactControl control, List<String> result) {
		if (control instanceof ReactTextControl text) {
			String content = text.getText();
			if (content.startsWith("•")) {
				result.add(content);
			}
		}
		for (ReactControl child : control.displayedChildren()) {
			collectEntries(child, result);
		}
	}

	/**
	 * A navigation of the display, e.g. the sidebar choosing a view by its route.
	 */
	private static class Navigation implements RoutingParticipant {

		private final RouteManager _routeManager;

		private final List<RoutePattern> _routes;

		private RouteSegment _active;

		Navigation(RouteManager routeManager, List<RoutePattern> routes) {
			_routeManager = routeManager;
			_routes = routes;
		}

		/**
		 * Leaves the display, as the detach of the tree does when the page unloads, see
		 * {@link com.top_logic.layout.react.window.ReactWindowRegistry#windowUnloaded(String, String)}.
		 */
		void unload() {
			_routeManager.unreported(() -> _routeManager.unregister(this));
		}

		@Override
		public List<RoutePattern> declaredRoutes() {
			return _routes;
		}

		@Override
		public void activateRoute(RouteMatch match) {
			_active = new RouteSegment(match.pattern().produce(match.params()));
		}

		@Override
		public RouteSegment activeRouteSegment() {
			return _active;
		}

		@Override
		public void addRouteChangeListener(RouteChangeListener listener) {
			// The display is not changed by these tests.
		}

		@Override
		public void removeRouteChangeListener(RouteChangeListener listener) {
			// See addRouteChangeListener().
		}
	}

	/**
	 * A form with unsaved input, as far as the navigation is concerned.
	 */
	private static class StubHandler implements StateHandler {

		private final String _description;

		boolean _discarded;

		StubHandler(String description) {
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
			_discarded = true;
		}

		@Override
		public String getDescription() {
			return _description;
		}
	}

	/**
	 * The suite, providing the resources and the theme icons the question is built with.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestRefusedNavigation.class, TypeIndex.Module.INSTANCE,
				ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE,
				ThemeFactory.Module.INSTANCE));
	}

}
