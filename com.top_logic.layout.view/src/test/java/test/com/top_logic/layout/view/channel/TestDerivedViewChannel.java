/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.channel;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import junit.framework.TestCase;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;

/**
 * Tests for {@link DerivedViewChannel}.
 */
public class TestDerivedViewChannel extends TestCase {

	/**
	 * A computed file with equal content and another name is another value, the same file is not.
	 */
	public void testRenamedFile() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		input.set("one.txt");
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> file(((String) args[0]).trim()));
		List<String> reported = new ArrayList<>();
		derived.addListener((sender, oldValue, newValue) -> reported.add(((BinaryData) newValue).getName()));

		input.set("one.txt ");
		assertEquals(List.of(), reported);

		input.set("renamed.txt");
		assertEquals("renamed.txt", ((BinaryData) derived.get()).getName());
		assertEquals(List.of("renamed.txt"), reported);
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData(new byte[] { 1 }, "text/plain", name);
	}

	/**
	 * Tests that the derived channel computes its initial value eagerly.
	 */
	public void testInitialValueComputed() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		input.set("hello");

		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		assertEquals("hello", derived.get());
	}

	/**
	 * Tests that the derived channel recomputes when an input changes.
	 */
	public void testRecomputesOnInputChange() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		input.set("initial");

		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		assertEquals("initial", derived.get());

		input.set("updated");
		assertEquals("updated", derived.get());
	}

	/**
	 * Tests that set() throws UnsupportedOperationException on a read-only derived channel.
	 */
	public void testSetThrows() {
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(), args -> null);

		try {
			derived.set("value");
			fail("Expected UnsupportedOperationException");
		} catch (UnsupportedOperationException expected) {
			assertTrue(expected.getMessage().contains("derived"));
			assertTrue(expected.getMessage().contains("read-only"));
		}
	}

	/**
	 * A derived channel without a reverse function says that it cannot be written.
	 */
	public void testReadOnlyChannelIsNotWritable() {
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(new DefaultViewChannel("input")), args -> args[0]);

		assertFalse(derived.isWritable());
	}

	/**
	 * A derived channel with a reverse function says that it can be written, and a write reaches
	 * its input.
	 */
	public void testBidirectionalChannelIsWritable() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0], value -> value);

		assertTrue(derived.isWritable());
		derived.set("written");
		assertEquals("written", input.get());
	}

	/**
	 * A channel holding a value of its own can be written.
	 */
	public void testDefaultChannelIsWritable() {
		assertTrue(new DefaultViewChannel("input").isWritable());
	}

	/**
	 * Tests that listeners are notified when the derived value changes.
	 */
	public void testListenerNotifiedOnChange() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		input.set(null);

		// Computes: input != null
		Function<Object[], Object> isNotNull = args -> args[0] != null;

		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), isNotNull);

		assertEquals(Boolean.FALSE, derived.get());

		Object[] captured = new Object[3];
		ChannelListener listener = (sender, oldVal, newVal) -> {
			captured[0] = sender;
			captured[1] = oldVal;
			captured[2] = newVal;
		};
		derived.addListener(listener);

		input.set("something");

		assertSame(derived, captured[0]);
		assertEquals(Boolean.FALSE, captured[1]);
		assertEquals(Boolean.TRUE, captured[2]);
	}

	/**
	 * Tests that listeners are NOT notified when the recomputed value equals the current value.
	 */
	public void testNoNotificationOnEqualValue() {
		DefaultViewChannel input1 = new DefaultViewChannel("input1");
		DefaultViewChannel input2 = new DefaultViewChannel("input2");
		input1.set("a");
		input2.set("b");

		// Always returns constant "fixed" regardless of inputs.
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input1, input2), args -> "fixed");

		assertEquals("fixed", derived.get());

		int[] callCount = {0};
		derived.addListener((sender, oldVal, newVal) -> callCount[0]++);

		// Change input -- recomputed value is still "fixed".
		input1.set("changed");
		assertEquals(0, callCount[0]);
	}

	/**
	 * Tests multi-input derived channels.
	 */
	public void testMultiInput() {
		DefaultViewChannel input1 = new DefaultViewChannel("a");
		DefaultViewChannel input2 = new DefaultViewChannel("b");
		input1.set(null);
		input2.set(null);

		// Returns true if both inputs are non-null.
		Function<Object[], Object> bothNonNull = args -> args[0] != null && args[1] != null;

		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input1, input2), bothNonNull);

		assertEquals(Boolean.FALSE, derived.get());

		input1.set("x");
		assertEquals(Boolean.FALSE, derived.get());

		input2.set("y");
		assertEquals(Boolean.TRUE, derived.get());
	}

	/**
	 * Tests that removeListener prevents further notifications.
	 */
	@SuppressWarnings("deprecation")
	public void testRemoveListener() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		input.set(null);

		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		int[] callCount = {0};
		ChannelListener listener = (sender, oldVal, newVal) -> callCount[0]++;
		derived.addListener(listener);

		input.set("a");
		assertEquals(1, callCount[0]);

		derived.removeListener(listener);
		input.set("b");
		assertEquals("Listener should not be called after removal", 1, callCount[0]);
	}

	/**
	 * Tests that a listener whose registration is disposed by an earlier listener of the same
	 * notification is not called by that notification.
	 */
	public void testRegistrationDisposedDuringNotificationIsSkipped() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		List<Object> calls = new ArrayList<>();
		Registration[] second = new Registration[1];
		derived.addListener((sender, oldVal, newVal) -> second[0].dispose());
		second[0] = derived.addListener((sender, oldVal, newVal) -> calls.add(newVal));

		input.set("a");

		assertEquals("a", derived.get());
		assertEquals("The disposed listener is not called.", List.of(), calls);
	}

	/**
	 * Tests that a listener removed by an earlier listener of the same notification is not called
	 * by that notification.
	 */
	@SuppressWarnings("deprecation")
	public void testListenerRemovedDuringNotificationIsSkipped() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		List<Object> calls = new ArrayList<>();
		ChannelListener second = (sender, oldVal, newVal) -> calls.add(newVal);
		derived.addListener((sender, oldVal, newVal) -> sender.removeListener(second));
		derived.addListener(second);

		input.set("a");

		assertEquals("The removed listener is not called.", List.of(), calls);
	}

	/**
	 * Tests that a listener registered during a notification is first called by the next
	 * notification.
	 */
	public void testListenerAddedDuringNotificationIsCalledNextTime() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		List<Object> calls = new ArrayList<>();
		ChannelListener added = (sender, oldVal, newVal) -> calls.add(newVal);
		Registration[] adder = new Registration[1];
		adder[0] = derived.addListener((sender, oldVal, newVal) -> {
			adder[0].dispose();
			sender.addListener(added);
		});

		input.set("a");
		assertEquals("The listener added during the notification is not called by it.", List.of(), calls);

		input.set("b");
		assertEquals(List.of("b"), calls);
	}

	/**
	 * Tests that a released channel follows its inputs no more.
	 */
	public void testReleaseUnsubscribesFromInputs() {
		DefaultViewChannel input = new DefaultViewChannel("input");
		DerivedViewChannel derived = new DerivedViewChannel("derived");
		derived.bind(List.of(input), args -> args[0]);

		derived.release();
		input.set("a");

		assertNull("A released channel is not recomputed.", derived.get());
	}
}
