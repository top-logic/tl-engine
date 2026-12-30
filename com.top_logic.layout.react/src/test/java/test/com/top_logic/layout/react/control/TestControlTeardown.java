/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.TeardownScope;
import com.top_logic.layout.react.control.layout.ReactPanelControl;
import com.top_logic.layout.react.control.layout.ReactStackControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a control that fails while it is detached or disposed keeps nothing else from being
 * detached or disposed: {@link ReactControl#detach()}, {@link ReactControl#cleanupTree()} and
 * {@link TeardownScope}.
 */
public class TestControlTeardown extends TestCase {

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	/** What was torn down, in order. */
	private final List<String> _log = new ArrayList<>();

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, new ReactWindowRegistry("test"));
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * A failing control keeps neither its siblings nor its parent from being disposed. The first
	 * failure is thrown with the others as suppressed exceptions.
	 */
	public void testSiblingsAreDisposed() {
		RuntimeException first = new IllegalStateException("Expected in test: first.");
		Error second = new AssertionError("Expected in test: second.");
		ReactControl a = control("a", first);
		ReactControl b = control("b", null);
		ReactControl c = control("c", second);
		ReactControl inner = new ReactStackControl(_context, List.of(a, b));
		ReactControl root = new ReactStackControl(_context, List.of(inner, c));
		root.addCleanupAction(() -> _log.add("root"));
		root.attach();

		Throwable failure = failureOf(root::cleanupTree);

		assertSame(first, failure);
		assertEquals(List.of(second), Arrays.asList(failure.getSuppressed()));
		assertEquals(List.of("a", "b", "c", "root"), _log);
		for (ReactControl control : List.of(root, inner, a, b, c)) {
			assertTrue(control.isDisposed());
			assertFalse(control.isAttached());
		}
		assertFalse("No control stays registered.", _queue.hasControls());
	}

	/**
	 * Every step of the disposal of one control is done although each of them fails.
	 */
	public void testOwnStepsAreDone() {
		ReactControl control = new ReactControl(_context, null, "TLPanel") {
			@Override
			protected void onDetach() {
				fails("onDetach");
			}

			@Override
			protected void onCleanup() {
				fails("onCleanup");
			}
		};
		control.addDetachListener(() -> fails("listener1"));
		control.addDetachListener(() -> fails("listener2"));
		control.addCleanupAction(() -> fails("action1"));
		control.addCleanupAction(() -> fails("action2"));
		control.attach();

		Throwable failure = failureOf(control::cleanupTree);

		List<String> steps = List.of("onDetach", "listener1", "listener2", "onCleanup", "action1", "action2");
		assertEquals(steps, _log);
		assertEquals("onDetach", failure.getMessage());
		assertEquals(steps.subList(1, steps.size()),
			Arrays.stream(failure.getSuppressed()).map(Throwable::getMessage).toList());
		assertFalse(_queue.hasControls());
	}

	/**
	 * A control that failed counts as disposed and is not disposed again.
	 */
	public void testFailedControlIsNotDisposedTwice() {
		ReactControl control = control("a", new IllegalStateException("Expected in test."));
		control.attach();
		assertNotNull(failureOf(control::cleanupTree));

		control.cleanupTree();
		control.detach();

		assertEquals(List.of("a"), _log);
	}

	/**
	 * A child that fails to be detached keeps neither its siblings nor its parent attached.
	 */
	public void testSiblingsAreDetached() {
		ReactControl a = new ReactControl(_context, null, "TLPanel");
		ReactControl b = new ReactControl(_context, null, "TLPanel");
		a.addDetachListener(() -> fails("a"));
		b.addDetachListener(() -> _log.add("b"));
		ReactControl root = new ReactStackControl(_context, List.of(a, b));
		root.attach();

		assertEquals("a", failureOf(root::detach).getMessage());

		assertEquals(List.of("a", "b"), _log);
		assertFalse(a.isAttached());
		assertFalse(b.isAttached());
		assertFalse(root.isAttached());
		assertFalse(_queue.hasControls());
	}

	/**
	 * A container replacing its content displays the replacement although the content before fails to
	 * be disposed, and reports the failure to its caller.
	 */
	public void testContentIsReplaced() {
		RuntimeException expected = new IllegalStateException("Expected in test.");
		ReactControl before = control("before", expected);
		ReactControl after = control("after", null);
		ReactPanelControl panel = new ReactPanelControl(_context, "Panel",
			new ReactControl(_context, null, "TLPanel"), null, null, false, false, false);
		panel.setHeaderContent(before);
		panel.attach();

		assertSame(expected, failureOf(() -> panel.setHeaderContent(after)));

		assertTrue(before.isDisposed());
		assertTrue("The replacement must be displayed.", panel.displayedChildren().contains(after));
		panel.cleanupTree();
		assertEquals(List.of("before", "after"), _log);
	}

	/**
	 * A teardown started after a failed one does not see the failure of that one.
	 */
	public void testScopesAreIndependent() {
		assertEquals("a", failureOf(() -> TeardownScope.run(() -> fails("a"))).getMessage());

		TeardownScope.run(() -> _log.add("b"));

		assertEquals(List.of("a", "b"), _log);
	}

	/** A control that logs its disposal and then fails with the given exception, if any. */
	private ReactControl control(String name, Throwable failure) {
		ReactControl result = new ReactControl(_context, null, "TLPanel");
		result.addCleanupAction(() -> {
			_log.add(name);
			if (failure instanceof RuntimeException ex) {
				throw ex;
			}
			if (failure instanceof Error ex) {
				throw ex;
			}
		});
		return result;
	}

	private void fails(String step) {
		_log.add(step);
		throw new IllegalStateException(step);
	}

	/** What the given action fails with. */
	private static Throwable failureOf(Runnable action) {
		try {
			action.run();
		} catch (RuntimeException | Error ex) {
			return ex;
		}
		fail("The failure must be reported to the caller.");
		return null;
	}

}
