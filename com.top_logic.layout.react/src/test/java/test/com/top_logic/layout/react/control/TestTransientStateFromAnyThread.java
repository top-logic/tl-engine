/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import junit.framework.TestCase;

import test.com.top_logic.layout.react.servlet.FakeAsyncRequest;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests {@link ReactControl#sendTransientStateAsync(String, Object)}: a value sent from a thread
 * that processes no request of the window reaches the client of a displayed control, each value in
 * a patch of its own, and nothing is sent for a control the client does not display.
 */
public class TestTransientStateFromAnyThread extends TestCase {

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _queue;

	private ReactContext _context;

	private FakeAsyncRequest _stream;

	/** Where the messages of the test start in the body of {@link #_stream}. */
	private int _start;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new ReactWindowRegistry("test");
		_queue = new SSEUpdateQueue();
		_context = new DefaultReactContext("", "test", _queue, _registry);
		_stream = new FakeAsyncRequest();
		_queue.setConnection(_stream.context());
		_start = _stream.body().length();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/**
	 * Values sent by another thread while the window processes a request are written at once, each
	 * as a patch of its own, and are not merged with the state the request changes.
	 */
	public void testDeliveredFromAnotherThreadAsSeparatePatches() throws Exception {
		ProducerControl control = rendered();

		try (Interaction interaction = _registry.beginInteraction()) {
			control.put("value", "a");
			assertEquals(Boolean.TRUE, onOtherThread(() -> control.sendAsync("frames", "1")));
			assertEquals(Boolean.TRUE, onOtherThread(() -> control.sendAsync("frames", "2")));
			control.put("value", "b");
		}

		String written = written();
		int first = written.indexOf(patch(control, "{\"frames\":\"1\"}"));
		int second = written.indexOf(patch(control, "{\"frames\":\"2\"}"));
		assertTrue(written, first >= 0);
		assertTrue(written, second > first);
		assertTrue("The state of the request is not merged into a value of another thread: " + written,
			written.contains(patch(control, "{\"value\":\"b\"}")));
	}

	/** A control that was never rendered has no component in the client: nothing is sent. */
	public void testNotRenderedSendsNothing() throws Exception {
		ProducerControl control = new ProducerControl(_context);
		control.attach();

		assertEquals(Boolean.FALSE, onOtherThread(() -> control.sendAsync("frames", "1")));
		assertEquals("", written());
	}

	/** A control the client no longer displays gets nothing. */
	public void testDetachedSendsNothing() throws Exception {
		ProducerControl control = rendered();
		control.detach();

		assertEquals(Boolean.FALSE, onOtherThread(() -> control.sendAsync("frames", "1")));
		assertEquals("", written());
	}

	/** A disposed control gets nothing, also from a producer that still holds it. */
	public void testDisposedSendsNothing() throws Exception {
		ProducerControl control = rendered();
		control.cleanupTree();

		assertEquals(Boolean.FALSE, onOtherThread(() -> control.sendAsync("frames", "1")));
		assertEquals("", written());
	}

	private ProducerControl rendered() throws Exception {
		ProducerControl control = new ProducerControl(_context);
		control.write(new TagWriter());
		_start = _stream.body().length();
		return control;
	}

	/** Runs the given producer on a thread of its own and waits for its result. */
	private static Boolean onOtherThread(java.util.function.BooleanSupplier producer) throws InterruptedException {
		AtomicReference<Boolean> result = new AtomicReference<>();
		AtomicBoolean failed = new AtomicBoolean();
		Thread thread = new Thread(() -> {
			try {
				result.set(Boolean.valueOf(producer.getAsBoolean()));
			} catch (RuntimeException ex) {
				failed.set(true);
				throw ex;
			}
		}, "producer");
		thread.start();
		thread.join();
		assertFalse("The producer failed.", failed.get());
		return result.get();
	}

	/** What was written to the stream since the control was rendered. */
	private String written() {
		return _stream.body().substring(_start);
	}

	private static String patch(ReactControl control, String patch) {
		return "[\"PatchEvent\",{\"controlId\":\"" + control.getID() + "\",\"patch\":\""
			+ patch.replace("\"", "\\\"") + "\"}]";
	}

	/**
	 * A {@link ReactControl} whose state a test sets and that sends values from any thread.
	 */
	private static final class ProducerControl extends ReactControl {

		ProducerControl(ReactContext context) {
			super(context, null, "TLPanel");
		}

		void put(String key, Object value) {
			putState(key, value);
		}

		boolean sendAsync(String key, Object value) {
			return sendTransientStateAsync(key, value);
		}
	}

}
