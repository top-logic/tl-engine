/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.channel;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

import com.top_logic.basic.listener.Registration;
import com.top_logic.layout.react.dirty.ChannelVetoException;
import com.top_logic.layout.view.form.StateHandler;
import com.top_logic.layout.view.channel.DefaultViewChannel;
import com.top_logic.layout.view.channel.DerivedViewChannel;
import com.top_logic.layout.view.channel.ViewChannel;
import com.top_logic.layout.view.channel.ViewChannel.ChannelListener;

/**
 * Tests {@link ViewChannel#addGuardListener(ChannelListener)}: guard listeners are told before all
 * others, and apart from that behave like any listener of a channel.
 */
public class TestGuardListeners extends TestCase {

	private final List<String> _calls = new ArrayList<>();

	private final DefaultViewChannel _source = new DefaultViewChannel("source");

	private ChannelListener record(String name) {
		return (sender, oldValue, newValue) -> _calls.add(name + "=" + newValue);
	}

	private DerivedViewChannel derived(String name, ViewChannel input) {
		DerivedViewChannel result = new DerivedViewChannel(name);
		result.bind(List.of(input), args -> args[0] == null ? null : name + "(" + args[0] + ")");
		return result;
	}

	/** A guard listener is told first, although it was registered last. */
	public void testToldFirst() {
		_source.addListener(record("listener"));
		_source.addGuardListener(record("guard"));

		_source.set("a");
		assertEquals(List.of("guard=a", "listener=a"), _calls);
	}

	/** A listener whose registration a guard listener ends is not told. */
	public void testGuardEndsListener() {
		Registration[] listener = { _source.addListener(record("listener")) };
		_source.addListener(record("other"));
		_source.addGuardListener((sender, oldValue, newValue) -> listener[0].dispose());

		_source.set("a");
		assertEquals(List.of("other=a"), _calls);
	}

	/** A listener registered by a guard listener is told about the next change only. */
	public void testListenerAddedByGuard() {
		_source.addListener(record("listener"));
		Registration[] guard = new Registration[1];
		guard[0] = _source.addGuardListener((sender, oldValue, newValue) -> {
			guard[0].dispose();
			sender.addListener(record("added"));
		});

		_source.set("a");
		assertEquals(List.of("listener=a"), _calls);

		_source.set("b");
		assertEquals(List.of("listener=a", "listener=b", "added=b"), _calls);
	}

	/** A guard listener whose registration ended is not told, also within a running notification. */
	public void testDisposedGuard() {
		Registration[] second = new Registration[1];
		_source.addGuardListener((sender, oldValue, newValue) -> second[0].dispose());
		second[0] = _source.addGuardListener(record("second"));

		_source.set("a");
		_source.set("b");
		assertEquals(List.of(), _calls);
	}

	/** A write from within a notification tells the guard listeners first as well. */
	public void testNestedWrite() {
		_source.addListener((sender, oldValue, newValue) -> {
			if ("a".equals(newValue)) {
				_source.set("b");
			}
		});
		_source.addListener(record("listener"));
		_source.addGuardListener(record("guard"));

		_source.set("a");
		assertEquals(List.of("guard=a", "guard=b", "listener=b", "listener=a"), _calls);
	}

	/** A vetoed change tells no guard listener. */
	public void testVeto() {
		StateHandler handler = new StateHandler() {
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
				// Nothing to save.
			}

			@Override
			public void executeDiscard() {
				// Nothing to discard.
			}

			@Override
			public String getDescription() {
				return "test";
			}
		};
		_source.addVetoListener((sender, oldValue, newValue) -> List.of(handler));
		_source.addGuardListener(record("guard"));
		try {
			_source.set("a");
			fail("The change is vetoed.");
		} catch (ChannelVetoException ex) {
			// Expected.
		}
		assertEquals(List.of(), _calls);
		assertNull(_source.get());
	}

	/**
	 * A guard listener of a derived channel is told about a new value of the source before another
	 * channel derived from it is, and reads the value its channel is going to have.
	 */
	public void testDerivedChannelFollowsSource() {
		DerivedViewChannel sibling = derived("sibling", _source);
		DerivedViewChannel inner = derived("inner", _source);
		DerivedViewChannel outer = derived("outer", inner);
		sibling.addListener(record("sibling"));
		Registration guard = outer.addGuardListener(
			(sender, oldValue, newValue) -> _calls.add(outer.get() + " -> " + outer.getUpcomingValue()));

		_source.set("a");
		assertEquals("null -> outer(inner(a))", _calls.get(0));
		assertEquals("sibling=sibling(a)", _calls.get(1));

		guard.dispose();
		_calls.clear();
		_source.set("b");
		assertEquals(List.of("sibling=sibling(b)"), _calls);
	}

	/** Channels derived from each other in a cycle are followed without end. */
	public void testCycle() {
		DerivedViewChannel first = new DerivedViewChannel("first");
		DerivedViewChannel second = new DerivedViewChannel("second");
		first.bind(List.of(_source, second), args -> args[0]);
		second.bind(List.of(first), args -> args[0]);
		first.addGuardListener((sender, oldValue, newValue) -> _calls.add("" + first.getUpcomingValue()));

		_source.set("a");
		assertEquals("a", _calls.get(0));
		assertEquals("a", second.get());
	}

}
