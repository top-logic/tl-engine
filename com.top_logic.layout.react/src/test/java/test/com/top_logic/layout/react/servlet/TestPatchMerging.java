/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.servlet;

import junit.framework.TestCase;

import com.top_logic.basic.xml.TagWriter;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.protocol.JSSnipplet;
import com.top_logic.layout.react.protocol.PatchEvent;
import com.top_logic.layout.react.protocol.StateEvent;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.Interaction;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that an interaction reaches the client as one message, in which each control has at most
 * one patch per run of patches, so that the client renders what the interaction changed once.
 *
 * @see SSEUpdateQueue#enqueue(com.top_logic.layout.react.protocol.SSEEvent)
 * @see SSEUpdateQueue#flush()
 */
public class TestPatchMerging extends TestCase {

	private ReactWindowRegistry _registry;

	private SSEUpdateQueue _queue;

	private StateControl _first;

	private StateControl _second;

	private FakeAsyncRequest _stream;

	/** Where the messages of the test start in the body of {@link #_stream}. */
	private int _start;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_registry = new ReactWindowRegistry("test");
		_queue = new SSEUpdateQueue();
		ReactContext context = new DefaultReactContext("", "test", _queue, _registry);
		_first = new StateControl(context);
		_first.write(new TagWriter());
		_second = new StateControl(context);
		_second.write(new TagWriter());

		_stream = new FakeAsyncRequest();
		_queue.setConnection(_stream.context());
		_start = _stream.body().length();
	}

	@Override
	protected void tearDown() throws Exception {
		_queue.shutdown();
		super.tearDown();
	}

	/** What was written to the stream since the connection was set up. */
	private String written() {
		return _stream.body().substring(_start);
	}

	/** The changes of a control within an interaction reach the client as one patch. */
	public void testPatchesOfAControlAreMerged() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("dirty", Boolean.TRUE);
			_first.put("value", "a");
			_first.put("dirty", Boolean.FALSE);
		}

		assertEquals(message(1, patch(_first, "{\"dirty\":false,\"value\":\"a\"}")), written());
	}

	/** The events of an interaction are written as one message, numbered with the last one. */
	public void testAnInteractionIsOneMessage() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "a");
			_queue.enqueue(JSSnipplet.create().setCode("x"));
			_second.put("value", "b");
			_first.put("value", "c");
		}

		assertEquals(message(3,
			"[" + patch(_first, "{\"value\":\"c\"}") + ","
				+ "[\"JSSnipplet\",{\"code\":\"x\"}],"
				+ patch(_second, "{\"value\":\"b\"}") + "]"),
			written());
	}

	/** A patch written to the client is not changed afterwards: the next one follows it. */
	public void testAWrittenPatchIsNotMergedInto() {
		_first.put("value", "a");
		_first.put("value", "b");

		assertEquals(message(1, patch(_first, "{\"value\":\"a\"}"))
			+ message(2, patch(_first, "{\"value\":\"b\"}")), written());
	}

	/** The full state of a control ends the merging: the patches after it are applied after it. */
	public void testAStateEventEndsTheMerging() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "a");
			_queue.enqueue(StateEvent.create().setControlId(_first.getID()).setState("{}"));
			_first.put("value", "b");
		}

		String written = written();
		int state = written.indexOf("[\"StateEvent\"");
		int before = written.indexOf(patch(_first, "{\"value\":\"a\"}"));
		int after = written.indexOf(patch(_first, "{\"value\":\"b\"}"));
		assertTrue(written, before >= 0);
		assertTrue(written, state > before);
		assertTrue(written, after > state);
	}

	/** A value describing a change is neither merged into a patch, nor has a patch merged into it. */
	public void testTransientValuesAreNotMerged() {
		try (Interaction interaction = _registry.beginInteraction()) {
			_first.put("value", "a");
			_first.change("delta", "1");
			_first.change("delta", "2");
			_first.put("value", "b");
		}

		assertEquals(message(4, "["
			+ patch(_first, "{\"value\":\"a\"}") + ","
			+ patch(_first, "{\"delta\":\"1\"}") + ","
			+ patch(_first, "{\"delta\":\"2\"}") + ","
			+ patch(_first, "{\"value\":\"b\"}") + "]"),
			written());
	}

	/** Patches to an id that belongs to no control may describe changes and are not merged. */
	public void testPatchesToAListenerAreNotMerged() {
		_queue.registerListener("listener");
		try (Interaction interaction = _registry.beginInteraction()) {
			_queue.enqueue(PatchEvent.create().setControlId("listener").setPatch("{\"frames\":[1]}"));
			_queue.enqueue(PatchEvent.create().setControlId("listener").setPatch("{\"frames\":[2]}"));
		}

		assertEquals(message(2, "["
			+ "[\"PatchEvent\",{\"controlId\":\"listener\",\"patch\":\"{\\\"frames\\\":[1]}\"}],"
			+ "[\"PatchEvent\",{\"controlId\":\"listener\",\"patch\":\"{\\\"frames\\\":[2]}\"}]]"),
			written());
	}

	private static String message(int id, String data) {
		return "id: " + id + "\ndata: " + data + "\n\n";
	}

	private static String patch(ReactControl control, String patch) {
		return "[\"PatchEvent\",{\"controlId\":\"" + control.getID() + "\",\"patch\":\""
			+ patch.replace("\"", "\\\"") + "\"}]";
	}

	/**
	 * A {@link ReactControl} whose state a test sets.
	 */
	private static final class StateControl extends ReactControl {

		StateControl(ReactContext context) {
			super(context, null, "TLPanel");
		}

		void put(String key, Object value) {
			putState(key, value);
		}

		void change(String key, Object value) {
			sendTransientState(key, value);
		}
	}

}
