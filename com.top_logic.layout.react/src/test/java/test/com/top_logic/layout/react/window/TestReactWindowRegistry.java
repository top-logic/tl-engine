/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.window;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.Test;
import junit.framework.TestCase;

import jakarta.servlet.http.HttpSession;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;

import com.top_logic.base.context.DefaultSessionContext;
import com.top_logic.base.context.TLSessionContext;
import com.top_logic.base.context.TLSubSessionContext;
import com.top_logic.basic.InteractionContext;
import com.top_logic.basic.Logger.LogEntry;
import com.top_logic.basic.SubSessionContext;
import com.top_logic.basic.logging.Level;
import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContext;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.tools.CollectingLogListener;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.ContentHandlersRegistry;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.protocol.PageNavigationEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;
import com.top_logic.layout.react.window.WindowEntry;
import com.top_logic.layout.react.window.WindowOptions;
import com.top_logic.util.Resources;
import com.top_logic.util.TLContext;
import com.top_logic.util.TLContextManager;

/**
 * Tests for {@link ReactWindowRegistry}.
 */
public class TestReactWindowRegistry extends TestCase {

	/** Session ID for the registries under test; they are never looked up by it here. */
	private static final String SESSION_ID = "testSession";

	/** Time in milliseconds a helper thread is given to do its part. */
	private static final long THREAD_TIMEOUT_MILLIS = 30_000;

	public void testOpenWindowCreatesEntry() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);

		SSEUpdateQueue openerQueue = registry.getOrCreateQueue("vOpener");
		ReactContext openerCtx = new DefaultReactContext("", "vOpener", openerQueue, registry);
		WindowOptions options = new WindowOptions().setWidth(1024).setTitle("Test");

		String windowId = registry.openWindow(openerCtx, options);

		assertNotNull(windowId);
		assertTrue("Window ID must start with 'v'", windowId.startsWith("v"));

		WindowEntry entry = registry.getWindow(windowId);
		assertNotNull(entry);
		assertEquals(windowId, entry.getWindowId());
		assertEquals("vOpener", entry.getOpenerWindowId());
		assertEquals(1024, entry.getOptions().getWidth());
		assertFalse(entry.isConnected());
	}

	/**
	 * A window found closed while its opener has a request to focus it still to handle is kept: the
	 * opener opens it again.
	 */
	public void testClosedWithFocusRequestOnItsWay() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		ReactContext opener = window(registry, "vOpener");
		WindowOptions options = new WindowOptions().setSingletonKey("help");
		String windowId = registry.openWindow(opener, options);

		assertEquals("The open window is reused.", windowId, registry.openWindow(opener, options));
		registry.windowClosed(windowId, 0);
		assertNotNull("The opener has not handled the request yet.", registry.getWindow(windowId));

		registry.windowClosed(windowId, 1);
		assertNull(registry.getWindow(windowId));
		assertFalse("A closed window is opened anew.", windowId.equals(registry.openWindow(opener, options)));
	}

	/**
	 * A window opened again builds its content anew, and is not collected as one whose page was
	 * unloaded.
	 */
	public void testReopened() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		String windowId = registry.openWindow(window(registry, "vOpener"), new WindowOptions());
		WindowEntry entry = registry.getWindow(windowId);
		registry.windowUnloaded(windowId, null);
		assertFalse("A reload keeps the content.", entry.isRebuildRequested());

		assertTrue(registry.windowReopened(windowId));

		assertTrue(entry.isRebuildRequested());
		assertEquals(0, entry.getUnloadedAt());
		assertFalse("Unknown window.", registry.windowReopened("vUnknown"));
		assertFalse(registry.windowReopened(null));
	}

	/**
	 * A window whose opener is gone cannot be focused, so another window gets one of its own. One
	 * that is reloading itself is reused.
	 */
	public void testSingletonOfClosedOpener() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		ReactContext opener = window(registry, "vOpener");
		ReactContext other = window(registry, "vOther");
		WindowOptions options = new WindowOptions().setSingletonKey("help");
		String windowId = registry.openWindow(opener, options);

		registry.windowUnloaded(windowId, null);
		assertEquals("The window is reloading.", windowId, registry.openWindow(other, options));

		registry.windowUnloaded("vOpener", null);
		assertFalse("Nobody can focus the window.", windowId.equals(registry.openWindow(other, options)));
	}

	/** The context of a window displaying a page. */
	private static ReactContext window(ReactWindowRegistry registry, String windowName) {
		return new DefaultReactContext("", windowName, registry.getOrCreateQueue(windowName), registry);
	}

	public void testWindowIdsAreUnique() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		SSEUpdateQueue openerQueue = registry.getOrCreateQueue("vOpener");
		ReactContext ctx = new DefaultReactContext("", "vOpener", openerQueue, registry);

		String id1 = registry.openWindow(ctx, new WindowOptions());
		String id2 = registry.openWindow(ctx, new WindowOptions());

		assertNotSame(id1, id2);
		assertFalse(id1.equals(id2));
	}

	public void testWindowClosed() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		SSEUpdateQueue openerQueue = registry.getOrCreateQueue("vOpener");
		ReactContext ctx = new DefaultReactContext("", "vOpener", openerQueue, registry);

		String windowId = registry.openWindow(ctx, new WindowOptions());
		assertNotNull(registry.getWindow(windowId));

		registry.windowClosed(windowId);
		assertNull(registry.getWindow(windowId));
	}

	public void testGetNonexistentWindow() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);

		assertNull(registry.getWindow("vDoesNotExist"));
	}

	public void testOpenWindowWithProvider() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		SSEUpdateQueue openerQueue = registry.getOrCreateQueue("vOpener");
		ReactContext openerCtx = new DefaultReactContext("", "vOpener", openerQueue, registry);

		WindowOptions options = new WindowOptions().setWidth(800).setTitle("Provider Test");

		String windowId = registry.openWindow(openerCtx,
			(ctx, model) -> new ReactControl(ctx, model, "test-module"),
			"testModel", options);

		assertNotNull(windowId);
		WindowEntry entry = registry.getWindow(windowId);
		assertNotNull(entry);
		assertNotNull("Provider must be stored", entry.getControlProvider());
		assertEquals("testModel", entry.getModel());
		assertNull("Root control must be null before ViewServlet builds it",
			entry.getRootControl());

		// Simulate what ViewServlet does: build the tree with the child's context.
		SSEUpdateQueue childQueue = registry.getOrCreateQueue(windowId);
		ReactContext childCtx = new DefaultReactContext("", windowId, childQueue, registry);
		ReactControl builtControl = entry.getControlProvider().createControl(
			childCtx, entry.getModel());
		entry.setRootControl(builtControl);
		// Rendering the page attaches its root, which makes it addressable.
		builtControl.attach();

		assertNotNull("Root control must be set after building", entry.getRootControl());
		// Verify the control is registered on the child's queue, not the opener's.
		assertNotNull("Control must be findable on child queue",
			childQueue.getControl(builtControl.getID()));
		assertNull("Control must NOT be on opener queue",
			openerQueue.getControl(builtControl.getID()));
	}

	/**
	 * A rebuild marks every window of the session and tells each of them to reload.
	 */
	public void testRebuildWindows() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);

		// The tab the user is working in, and a window opened from it.
		SSEUpdateQueue openerQueue = registry.getOrCreateQueue("vOpener");
		WindowEntry opener = registry.getWindow("vOpener");
		ReactContext openerCtx = new DefaultReactContext("", "vOpener", openerQueue, registry);
		String openedId = registry.openWindow(openerCtx, new WindowOptions());
		WindowEntry opened = registry.getWindow(openedId);
		SSEUpdateQueue openedQueue = opened.getQueue();

		// The tab displays a tree; the opened window is rendered only once its browser asks.
		opener.setRootControl(new ReactControl(openerCtx, null, "Demo"));
		int openerBefore = openerQueue.pendingEventCount();
		int openedBefore = openedQueue.pendingEventCount();
		assertFalse(opener.isRebuildRequested());
		assertFalse(opened.isRebuildRequested());

		registry.rebuildWindows();

		assertTrue("The tab must be rebuilt.", opener.isRebuildRequested());
		assertTrue("The opened window must be rebuilt.", opened.isRebuildRequested());
		assertEquals("One reload for the tab.", openerBefore + 1, openerQueue.pendingEventCount());
		assertEquals("One reload for the opened window.", openedBefore + 1,
			openedQueue.pendingEventCount());
		assertNotNull("The tree is disposed by the render the reload brings, not here.",
			opener.getRootControl());
	}

	/**
	 * Rebuilding one window marks that window and tells it to reload, while the other windows of the
	 * session keep their trees.
	 */
	public void testRebuildWindow() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		WindowEntry tab = registry.getOrCreateWindow("vTab");
		WindowEntry other = registry.getOrCreateWindow("vOther");
		int tabBefore = tab.getQueue().pendingEventCount();
		int otherBefore = other.getQueue().pendingEventCount();

		registry.rebuildWindow("vTab");
		// An unknown window is ignored.
		registry.rebuildWindow("vUnknown");

		assertTrue("The window must be rebuilt.", tab.isRebuildRequested());
		assertEquals("One reload for the window.", tabBefore + 1, tab.getQueue().pendingEventCount());
		assertFalse("The other window must keep its tree.", other.isRebuildRequested());
		assertEquals("No reload for the other window.", otherBefore, other.getQueue().pendingEventCount());
	}

	/**
	 * A window that displays nothing yet is marked like any other, and a session without windows has
	 * nothing to rebuild.
	 */
	public void testRebuildWindowsWithoutTree() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);

		// Nothing registered at all: must not fail.
		registry.rebuildWindows();

		WindowEntry entry = registry.getOrCreateWindow("vTab");
		assertNull(entry.getRootControl());

		registry.rebuildWindows();

		assertTrue(entry.isRebuildRequested());
		assertEquals(1, entry.getQueue().pendingEventCount());
	}

	/**
	 * The unload report of the displayed page detaches its tree and marks the window unloaded.
	 */
	public void testUnloadOfDisplayedPage() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		WindowEntry entry = registry.getOrCreateWindow("vTab");
		ReactControl tree = displayPage(registry, entry);
		String pageLoad = registry.issuePageLoad("vTab");

		registry.windowUnloaded("vTab", pageLoad);

		assertFalse("The tree of the unloaded page stops observing the model.", tree.isAttached());
		assertTrue("The window waits for its page to come back.", entry.getUnloadedAt() != 0);
	}

	/**
	 * The unload report of a page a reload has already replaced leaves the displayed page alone.
	 */
	public void testUnloadOfReplacedPage() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		WindowEntry entry = registry.getOrCreateWindow("vTab");
		ReactControl tree = displayPage(registry, entry);
		String replaced = registry.issuePageLoad("vTab");
		// The reload renders its page before the unload report of the page it replaces arrives.
		String displayed = registry.issuePageLoad("vTab");
		assertFalse(replaced.equals(displayed));

		registry.windowUnloaded("vTab", replaced);

		assertTrue("The displayed tree must stay attached.", tree.isAttached());
		assertEquals("The displayed window must not be collected.", 0, entry.getUnloadedAt());
		assertEquals(displayed, entry.getPageLoad());
	}

	/**
	 * An unload report naming no page speaks of the displayed one.
	 */
	public void testUnloadWithoutPageLoad() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		WindowEntry entry = registry.getOrCreateWindow("vTab");
		ReactControl tree = displayPage(registry, entry);
		registry.issuePageLoad("vTab");

		registry.windowUnloaded("vTab", null);

		assertFalse(tree.isAttached());
		assertTrue(entry.getUnloadedAt() != 0);
	}

	/**
	 * Page-load tokens are unique within the session, across windows as well.
	 */
	public void testPageLoadsAreUnique() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);

		String first = registry.issuePageLoad("vTab");
		String other = registry.issuePageLoad("vOther");
		String again = registry.issuePageLoad("vTab");

		assertFalse(first.equals(other));
		assertFalse(first.equals(again));
		assertFalse(other.equals(again));
		assertEquals(again, registry.getWindow("vTab").getPageLoad());
		assertEquals(other, registry.getWindow("vOther").getPageLoad());
	}

	/**
	 * The tree of an unloaded page is detached in the window's own subsession, although the unload
	 * report arrives in a request that has none, and the request's context is restored afterwards.
	 */
	public void testUnloadDetachesInWindowSubSession() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext windowSubSession = createSubSession(session, "vTab", Locale.GERMAN);
		WindowEntry entry = registry.getOrCreateWindow("vTab");
		ReactControl tree = displayPage(registry, entry);
		List<Observation> seen = new ArrayList<>();
		tree.addDetachListener(() -> seen.add(Observation.current()));
		String pageLoad = registry.issuePageLoad("vTab");

		inRequest(session, null, () -> {
			registry.windowUnloaded("vTab", pageLoad);

			assertNull("The request's missing subsession must be restored.",
				TLContextManager.getSubSession());
			assertSame(session, TLContextManager.getSession());
		});

		assertEquals(List.of(new Observation(windowSubSession, Locale.GERMAN)), seen);
	}

	/**
	 * The close callback and the disposal of a closed window's tree run in the window's own
	 * subsession, although the close is reported in a request of another window, and the
	 * subsession of that request is restored afterwards.
	 */
	public void testCloseRunsInWindowSubSession() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext openerSubSession = createSubSession(session, "vOpener", Locale.ENGLISH);
		SSEUpdateQueue openerQueue = registry.getOrCreateQueue("vOpener");
		ReactContext openerCtx = new DefaultReactContext("", "vOpener", openerQueue, registry);
		List<Observation> seen = new ArrayList<>();
		String windowId = registry.openWindow(openerCtx,
			(ctx, model) -> new ReactControl(ctx, model, "test-module"),
			null, new WindowOptions(), () -> seen.add(Observation.current()));
		TLSubSessionContext windowSubSession = createSubSession(session, windowId, Locale.GERMAN);
		ReactControl tree = displayPage(registry, registry.getWindow(windowId));
		tree.addCleanupAction(() -> seen.add(Observation.current()));

		inRequest(session, openerSubSession, () -> {
			registry.windowClosed(windowId);

			assertSame("The request's subsession must be restored.", openerSubSession,
				TLContextManager.getSubSession());
			assertEquals(Locale.ENGLISH, Resources.getCurrentLocale());
		});

		Observation inWindow = new Observation(windowSubSession, Locale.GERMAN);
		assertEquals("Close callback and tree disposal.", List.of(inWindow, inWindow), seen);
		assertNull(registry.getWindow(windowId));
	}

	/**
	 * The sweep collects a window whose page stayed away beyond the grace period, but not the window
	 * whose page the sweeping request displays: a tab that left the application for another site and
	 * comes back late keeps its subsession, so that the commands of the displayed page find it.
	 */
	public void testSweepSparesTheDisplayedWindow() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext returning = createSubSession(session, "vTab", Locale.GERMAN);
		createSubSession(session, "vGone", Locale.GERMAN);
		displayPage(registry, registry.getOrCreateWindow("vTab"));
		displayPage(registry, registry.getOrCreateWindow("vGone"));
		String tabPage = registry.issuePageLoad("vTab");
		String gonePage = registry.issuePageLoad("vGone");
		inRequest(session, null, () -> {
			registry.windowUnloaded("vTab", tabPage);
			registry.windowUnloaded("vGone", gonePage);
		});

		long muchLater = System.currentTimeMillis() + 10 * 60 * 1000;
		inRequest(session, null, () -> registry.sweepUnloadedWindows("vTab", muchLater));

		assertNull("A window that did not come back is collected.", registry.getWindow("vGone"));
		assertNull("...with its subsession.", session.getSubSession("vGone"));
		assertNotNull("The window displayed by the request is kept.", registry.getWindow("vTab"));
		assertSame("...with its subsession.", returning, session.getSubSession("vTab"));
		assertEquals("It is displayed again.", 0, registry.getWindow("vTab").getUnloadedAt());

		inRequest(session, null, () -> registry.sweepUnloadedWindows(null, muchLater + 10 * 60 * 1000));
		assertNotNull("A displayed window is no candidate of a later sweep.", registry.getWindow("vTab"));
	}

	/**
	 * Closing a window removes its subsession from the session, and only its own.
	 */
	public void testCloseRemovesWindowSubSession() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext callerSubSession = createSubSession(session, "vOther", Locale.ENGLISH);
		createSubSession(session, "vTab", Locale.GERMAN);
		displayPage(registry, registry.getOrCreateWindow("vTab"));

		inRequest(session, callerSubSession, () -> registry.windowClosed("vTab"));

		assertNull("The subsession of the closed window must be gone.", session.getSubSession("vTab"));
		assertSame("The subsession of another window must be kept.", callerSubSession,
			session.getSubSession("vOther"));
	}

	/**
	 * A window whose page was never rendered has no subsession, and is closed in the context of
	 * the request.
	 */
	public void testCloseWithoutWindowSubSession() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext callerSubSession = createSubSession(session, "vOther", Locale.ENGLISH);
		ReactControl tree = displayPage(registry, registry.getOrCreateWindow("vTab"));
		List<Observation> seen = new ArrayList<>();
		tree.addCleanupAction(() -> seen.add(Observation.current()));

		inRequest(session, callerSubSession, () -> registry.windowClosed("vTab"));

		assertEquals(List.of(new Observation(callerSubSession, Locale.ENGLISH)), seen);
		assertNull(registry.getWindow("vTab"));
		assertSame("The subsession of the calling window must be kept.", callerSubSession,
			session.getSubSession("vOther"));
	}

	/**
	 * The container ends a session in a thread without any context: the tree of a window is disposed
	 * in the subsession of that window, if the session still has it, and in a system context
	 * otherwise.
	 */
	public void testSessionEndProvidesContext() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext windowSubSession = createSubSession(session, "vTab", Locale.GERMAN);
		ReactControl tab = displayPage(registry, session, "vTab");
		ReactControl gone = displayPage(registry, session, "vGone");
		List<Observation> inTab = new CopyOnWriteArrayList<>();
		List<Boolean> inGone = new CopyOnWriteArrayList<>();
		tab.addDetachListener(() -> inTab.add(Observation.current()));
		gone.addDetachListener(
			() -> inGone.add(TLContextManager.getInteraction() != null && ThreadContext.isSystemContext()));
		SSEUpdateQueue tabQueue = registry.getQueue("vTab");
		SSEUpdateQueue goneQueue = registry.getQueue("vGone");

		List<LogEntry> errors = errorsOf(() -> inOtherThread(() -> {
			registry.valueUnbound(null);
			assertNull("No context must be left behind.", TLContextManager.getInteraction());
		}));

		assertEquals(List.of(), errors);
		assertEquals(List.of(new Observation(windowSubSession, Locale.GERMAN)), inTab);
		assertEquals("Without subsession, a system context is used.", List.of(true), inGone);
		assertReleased(registry, "vTab", tab, tabQueue);
		assertReleased(registry, "vGone", gone, goneQueue);
	}

	/**
	 * A window whose tree cannot be disposed keeps neither its own queue nor the other window from
	 * being released, and the failure is logged with the name of the window.
	 */
	public void testSessionEndReleasesWindowsAfterFailure() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		List<String> detached = new CopyOnWriteArrayList<>();
		List<String> names = List.of("vOne", "vTwo");
		List<ReactControl> trees = new ArrayList<>();
		List<SSEUpdateQueue> queues = new ArrayList<>();
		for (String name : names) {
			createSubSession(session, name, Locale.GERMAN);
			ReactControl tree = displayPage(registry, session, name);
			tree.addDetachListener(() -> {
				detached.add(name);
				if (detached.size() == 1) {
					// Whichever window comes first.
					throw new IllegalStateException("Expected in test.");
				}
			});
			trees.add(tree);
			queues.add(registry.getQueue(name));
		}

		List<LogEntry> errors = errorsOf(() -> inOtherThread(() -> registry.valueUnbound(null)));

		assertEquals("Both trees are disposed.", 2, detached.size());
		assertEquals(1, errors.size());
		assertTrue(errors.get(0).getMessage(), errors.get(0).getMessage().contains("'" + detached.get(0) + "'"));
		for (int n = 0; n < names.size(); n++) {
			assertReleased(registry, names.get(n), trees.get(n), queues.get(n));
		}
	}

	/**
	 * The windows are released even if the context to dispose their trees in cannot be set up.
	 */
	public void testSessionEndWithoutUsableContext() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = new DefaultSessionContext(new ContentHandlersRegistry()) {
			@Override
			public TLSubSessionContext getSubSession(String id) {
				throw new IllegalStateException("Expected in test.");
			}
		};
		ReactControl tree = displayPage(registry, session, "vTab");
		SSEUpdateQueue queue = registry.getQueue("vTab");

		List<LogEntry> errors = errorsOf(() -> inOtherThread(() -> registry.valueUnbound(null)));

		assertEquals(1, errors.size());
		assertTrue(errors.get(0).getMessage(), errors.get(0).getMessage().contains("'vTab'"));
		assertReleased(registry, "vTab", tree, queue);
	}

	/**
	 * A request that ends a session - its own by a logout, or the one of somebody else - has the same
	 * context afterwards, whether the ended windows have a subsession or not.
	 */
	public void testSessionEndRestoresContext() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		createSubSession(session, "vTab", Locale.GERMAN);
		ReactControl tab = displayPage(registry, session, "vTab");
		ReactControl gone = displayPage(registry, session, "vGone");
		SSEUpdateQueue tabQueue = registry.getQueue("vTab");
		SSEUpdateQueue goneQueue = registry.getQueue("vGone");
		TLSessionContext callerSession = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext caller = createSubSession(callerSession, "vCaller", Locale.ENGLISH);
		caller.setContextId("caller");

		inRequest(callerSession, caller, () -> {
			InteractionContext interaction = TLContextManager.getInteraction();

			registry.valueUnbound(null);

			assertSame(interaction, TLContextManager.getInteraction());
			assertSame(callerSession, TLContextManager.getSession());
			assertSame(caller, TLContextManager.getSubSession());
			assertEquals("caller", caller.getContextId());
			assertEquals(Locale.ENGLISH, Resources.getCurrentLocale());
			assertFalse(ThreadContext.isSecurityBypassed());
		});

		assertReleased(registry, "vTab", tab, tabQueue);
		assertReleased(registry, "vGone", gone, goneQueue);
	}

	/**
	 * A request still working on the trees holds up the end of its session only for the time limit.
	 * The trees stay untouched until the request completes, whose thread then releases the windows.
	 */
	public void testSessionEndDoesNotWaitForBusyRequest() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext windowSubSession = createSubSession(session, "vTab", Locale.GERMAN);
		ReactControl tree = displayPage(registry, session, "vTab");
		SSEUpdateQueue queue = registry.getQueue("vTab");
		List<Thread> disposedBy = new CopyOnWriteArrayList<>();
		List<Observation> seen = new CopyOnWriteArrayList<>();
		tree.addDetachListener(() -> {
			disposedBy.add(Thread.currentThread());
			seen.add(Observation.current());
		});

		CountDownLatch held = new CountDownLatch(1);
		CountDownLatch complete = new CountDownLatch(1);
		AtomicReference<Throwable> problem = new AtomicReference<>();
		Thread request = new Thread(() -> {
			try (Interaction interaction = registry.beginInteraction()) {
				held.countDown();
				assertTrue(complete.await(2 * THREAD_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));
			} catch (Throwable ex) {
				problem.set(ex);
			}
		});
		request.start();
		try {
			assertTrue(held.await(THREAD_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS));

			// Fails if the end of the session does not return while the request is running.
			inOtherThread(() -> registry.valueUnbound(null));

			assertTrue("The request still works on the tree.", tree.isAttached());
			assertEquals(List.of(), disposedBy);
		} finally {
			complete.countDown();
			request.join(THREAD_TIMEOUT_MILLIS);
		}

		assertNull(problem.get());
		assertEquals("The request releases the windows.", List.of(request), disposedBy);
		assertEquals(List.of(new Observation(windowSubSession, Locale.GERMAN)), seen);
		assertReleased(registry, "vTab", tree, queue);
	}

	/**
	 * An interrupted thread cannot wait for the trees, but releases the windows if nobody works on
	 * them.
	 */
	public void testSessionEndInInterruptedThread() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		ReactControl tree = displayPage(registry, session, "vTab");
		SSEUpdateQueue queue = registry.getQueue("vTab");

		inOtherThread(() -> {
			Thread.currentThread().interrupt();
			registry.valueUnbound(null);
			assertTrue("The interrupt flag must stay set.", Thread.interrupted());
		});

		assertReleased(registry, "vTab", tree, queue);
	}

	/**
	 * Neither a failing close callback nor a tree that cannot be disposed keeps the remaining
	 * resources of a closed window from being released, and the caller does not see the failures.
	 */
	public void testCloseReleasesWindowAfterFailure() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext openerSubSession = createSubSession(session, "vOpener", Locale.ENGLISH);
		ReactContext openerCtx = new DefaultReactContext("", "vOpener", registry.getOrCreateQueue("vOpener"), registry);
		String windowId = registry.openWindow(openerCtx, (ctx, model) -> new ReactControl(ctx, model, "test-module"),
			null, new WindowOptions(), () -> {
				throw new AssertionError("Expected in test: callback.");
			});
		createSubSession(session, windowId, Locale.GERMAN);
		ReactControl tree = displayPage(registry, registry.getWindow(windowId));
		tree.addDetachListener(() -> {
			throw new AssertionError("Expected in test: tree.");
		});
		SSEUpdateQueue queue = registry.getQueue(windowId);

		List<LogEntry> errors =
			errorsOf(() -> inRequest(session, openerSubSession, () -> registry.windowClosed(windowId)));

		assertEquals(2, errors.size());
		for (LogEntry error : errors) {
			assertTrue(error.getMessage(), error.getMessage().contains("'" + windowId + "'"));
		}
		assertReleased(registry, windowId, tree, queue);
		assertNull("The subsession must be removed.", session.getSubSession(windowId));
	}

	/**
	 * A window is released even if the context to close it in cannot be set up.
	 */
	public void testCloseWithoutUsableContext() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = new DefaultSessionContext(new ContentHandlersRegistry()) {
			@Override
			public TLSubSessionContext getSubSession(String id) {
				throw new IllegalStateException("Expected in test.");
			}
		};
		ReactControl tree = displayPage(registry, session, "vTab");
		SSEUpdateQueue queue = registry.getQueue("vTab");

		List<LogEntry> errors = errorsOf(() -> inOtherThread(() -> registry.windowClosed("vTab")));

		assertEquals(1, errors.size());
		assertReleased(registry, "vTab", tree, queue);
	}

	/**
	 * A thread without any context closes a window in the subsession the window displays, and in a
	 * system context if there is none.
	 */
	public void testCloseProvidesContext() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		TLSubSessionContext windowSubSession = createSubSession(session, "vTab", Locale.GERMAN);
		List<Observation> inTab = new CopyOnWriteArrayList<>();
		List<Boolean> inGone = new CopyOnWriteArrayList<>();
		displayPage(registry, session, "vTab").addCleanupAction(() -> inTab.add(Observation.current()));
		displayPage(registry, session, "vGone").addCleanupAction(
			() -> inGone.add(TLContextManager.getInteraction() != null && ThreadContext.isSystemContext()));

		inOtherThread(() -> {
			registry.windowClosed("vTab");
			registry.windowClosed("vGone");
			assertNull("No context must be left behind.", TLContextManager.getInteraction());
		});

		assertEquals(List.of(new Observation(windowSubSession, Locale.GERMAN)), inTab);
		assertEquals(List.of(true), inGone);
	}

	/**
	 * The heartbeat, whose thread has no context, tears an abandoned window without subsession down
	 * in a system context.
	 */
	public void testAbandonedWindowWithoutSubSession() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		ReactControl tree = displayPage(registry, session, "vGone");
		SSEUpdateQueue queue = registry.getQueue("vGone");
		FakeAsyncRequest stream = new FakeAsyncRequest();
		queue.setConnection(stream.context());
		queue.clearConnection(stream.context());
		List<Boolean> seen = new CopyOnWriteArrayList<>();
		tree.addCleanupAction(
			() -> seen.add(TLContextManager.getInteraction() != null && ThreadContext.isSystemContext()));

		inOtherThread(() -> queue
			.checkAbandoned(System.currentTimeMillis() + 2 * ReactWindowRegistry.DISCONNECT_GRACE_MILLIS));

		assertEquals(List.of(true), seen);
		assertReleased(registry, "vGone", tree, queue);
	}

	/**
	 * A command that ends its own session tells the browser to reload, although the interaction the
	 * command runs in holds back what it enqueues.
	 */
	public void testReloadDeliveredWithinOwnInteraction() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		assertReloadDelivered(registry, registry);
	}

	/**
	 * A command that ends the session of somebody else tells the browser of that session to reload.
	 */
	public void testReloadDeliveredWithinForeignInteraction() throws Exception {
		assertReloadDelivered(new ReactWindowRegistry(SESSION_ID), new ReactWindowRegistry("caller"));
	}

	private static void assertReloadDelivered(ReactWindowRegistry ended, ReactWindowRegistry caller) {
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		createSubSession(session, "vTab", Locale.GERMAN);
		displayPage(ended, session, "vTab");
		FakeAsyncRequest stream = new FakeAsyncRequest();
		ended.getQueue("vTab").setConnection(stream.context());

		try (Interaction interaction = caller.beginInteraction()) {
			ended.valueUnbound(null);
		}

		assertTrue("The browser must be told to reload: " + stream.body(),
			stream.body().contains(PageNavigationEvent.PAGE_NAVIGATION_EVENT__TYPE));
	}

	/**
	 * A failing activity listener does not keep a request that was still busy at the end of its
	 * session from releasing the windows.
	 */
	public void testFailingActivityListenerAtSessionEnd() throws Exception {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		TLSessionContext session = DefaultSessionContext.newDefaultSessionContext();
		ReactControl tree = displayPage(registry, session, "vTab");
		SSEUpdateQueue queue = registry.getQueue("vTab");
		registry.addActivityListener((accessTime, maxInactiveSeconds) -> {
			throw new AssertionError("Expected in test.");
		});
		HttpSession httpSession = (HttpSession) Proxy.newProxyInstance(getClass().getClassLoader(),
			new Class<?>[] { HttpSession.class },
			(proxy, method, args) -> method.getReturnType() == int.class ? Integer.valueOf(60) : null);

		List<LogEntry> errors = errorsOf(() -> {
			try (Interaction interaction = registry.beginInteraction()) {
				inOtherThread(() -> {
					registry.noteActivity(httpSession);
					registry.valueUnbound(null);
				});
				assertTrue("The request still works on the tree.", tree.isAttached());
			}
		});

		assertEquals(1, errors.size());
		assertReleased(registry, "vTab", tree, queue);
	}

	/**
	 * Asserts that nothing is left of a window that was released.
	 */
	private static void assertReleased(ReactWindowRegistry registry, String windowId, ReactControl tree,
			SSEUpdateQueue queue) {
		assertNull(registry.getWindow(windowId));
		assertFalse("The tree must be detached.", tree.isAttached());
		queue.enqueue(PageNavigationEvent.create());
		assertEquals("A queue that is shut down takes no events.", 0, queue.pendingEventCount());
	}

	/** An action of a test that may fail with any exception. */
	private interface TestAction {
		void run() throws Exception;
	}

	/**
	 * The errors logged while the given action runs.
	 */
	private static List<LogEntry> errorsOf(TestAction action) throws Exception {
		CollectingLogListener log = new CollectingLogListener(EnumSet.of(Level.ERROR, Level.FATAL), true);
		try {
			action.run();
			return log.getLogEntries();
		} finally {
			log.deactivate();
		}
	}

	/**
	 * Runs the given action in a thread of its own, which has no context, waits for it to complete,
	 * and fails with what it failed with.
	 */
	private static void inOtherThread(Runnable action) throws Exception {
		AtomicReference<Throwable> problem = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			try {
				action.run();
			} catch (Throwable ex) {
				problem.set(ex);
			}
		});
		thread.start();
		thread.join(THREAD_TIMEOUT_MILLIS);
		assertFalse("The action must complete.", thread.isAlive());
		if (problem.get() != null) {
			throw new AssertionError("The action failed.", problem.get());
		}
	}

	/**
	 * What a control saw of its thread's context.
	 *
	 * @param subSession
	 *        The installed subsession.
	 * @param locale
	 *        The locale resources were resolved in.
	 */
	private record Observation(SubSessionContext subSession, Locale locale) {

		static Observation current() {
			return new Observation(TLContextManager.getSubSession(), Resources.getCurrentLocale());
		}
	}

	/**
	 * Creates the subsession of a window, as rendering the window's page does.
	 */
	private static TLSubSessionContext createSubSession(TLSessionContext session, String windowId,
			Locale locale) {
		TLContext subSession = new TLContext();
		subSession.setSessionContext(session);
		subSession.setCurrentLocale(locale);
		session.setIfAbsent(windowId, subSession);
		return subSession;
	}

	/**
	 * Runs the given action as a request of the given session does.
	 *
	 * @param subSession
	 *        The subsession of the window the request serves, or {@code null} for a request that
	 *        serves no window.
	 */
	private static void inRequest(TLSessionContext session, TLSubSessionContext subSession, Runnable action) {
		ThreadContextManager manager = ThreadContextManager.getManager();
		InteractionContext interaction = manager.newInteraction(null, null, null);
		manager.setInteraction(interaction);
		try {
			interaction.installSessionContext(session);
			if (subSession != null) {
				interaction.installSubSessionContext(subSession);
			}
			action.run();
		} finally {
			manager.removeInteraction();
		}
	}

	public void testStaleWindowReportedOncePerWindow() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			registry.reportStaleWindow("vStale", "Command 'scroll' for control 'v1'");
			assertEquals(1, countReports(log, Level.INFO, "vStale"));

			registry.reportStaleWindow("vStale", "Command 'scroll' for control 'v1'");
			registry.reportStaleWindow("vStale", "Event stream connection");
			assertEquals("A window is reported at info level only once.", 1,
				countReports(log, Level.INFO, "vStale"));
			assertEquals(0, countReports(log, Level.WARN, "vStale"));

			registry.reportStaleWindow("vOther", "Command 'scroll' for control 'v1'");
			assertEquals("Another window is reported at info level.", 1,
				countReports(log, Level.INFO, "vOther"));
		} finally {
			log.deactivate();
		}
	}

	public void testStaleWindowReportedAgainAfterPageLoad() {
		ReactWindowRegistry registry = new ReactWindowRegistry(SESSION_ID);
		CollectingLogListener log = new CollectingLogListener(EnumSet.allOf(Level.class), true);
		try {
			registry.reportStaleWindow("vTab", "Poll for events");
			assertEquals(1, countReports(log, Level.INFO, "vTab"));

			// The client reloads its page, which is displayed again, until the window goes away.
			registry.issuePageLoad("vTab");
			registry.windowClosed("vTab");

			registry.reportStaleWindow("vTab", "Poll for events");
			assertEquals("A window becoming stale again is reported at info level again.", 2,
				countReports(log, Level.INFO, "vTab"));
		} finally {
			log.deactivate();
		}
	}

	private static int countReports(CollectingLogListener log, Level level, String windowName) {
		int result = 0;
		for (LogEntry entry : log.getLogEntries()) {
			if (entry.getPriority() == level && entry.getMessage().contains("'" + windowName + "'")) {
				result++;
			}
		}
		return result;
	}

	/**
	 * {@link #displayPage(ReactWindowRegistry, WindowEntry) Displays a page} in the given window of the
	 * given session.
	 */
	private static ReactControl displayPage(ReactWindowRegistry registry, TLSessionContext session,
			String windowId) {
		ReactControl tree = displayPage(registry, registry.getOrCreateWindow(windowId));
		registry.getQueue(windowId).setWindowContext(windowId, session, registry);
		return tree;
	}

	/**
	 * Installs an attached tree into the given window, as rendering its page does.
	 */
	private static ReactControl displayPage(ReactWindowRegistry registry, WindowEntry entry) {
		SSEUpdateQueue queue = registry.getOrCreateQueue(entry.getWindowId());
		ReactContext ctx = new DefaultReactContext("", entry.getWindowId(), queue, registry);
		ReactControl tree = new ReactControl(ctx, null, "Demo");
		entry.setRootControl(tree);
		tree.attach();
		assertTrue(tree.isAttached());
		return tree;
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactWindowRegistry.class,
				TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE,
				ResourcesModule.Module.INSTANCE));
	}
}
