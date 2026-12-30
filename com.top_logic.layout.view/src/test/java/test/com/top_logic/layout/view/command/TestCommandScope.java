/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.view.command;

import java.util.List;

import junit.framework.TestCase;

import com.top_logic.layout.react.control.button.CommandModel;
import com.top_logic.layout.view.command.CommandScope;

/**
 * Tests the order of the commands in a {@link CommandScope}, which is the order the toolbar shows
 * them in within a group.
 */
public class TestCommandScope extends TestCase {

	/**
	 * Tests that a command added first precedes the scope's own commands, while a command added
	 * normally follows them.
	 */
	public void testAddFirst() {
		CommandModel own = new FakeCommandModelBase("own");
		CommandModel later = new FakeCommandModelBase("later");
		CommandModel primary = new FakeCommandModelBase("primary");
		CommandScope scope = new CommandScope(List.of(own));
		int[] changes = { 0 };
		scope.addListener(() -> changes[0]++);

		scope.addCommand(later);
		scope.addCommandFirst(primary);

		assertEquals(List.of(primary, own, later), scope.getAllCommands());
		assertEquals("Every addition is reported.", 2, changes[0]);
	}

	/** The nearest scope declaring a name wins, an outer one is asked where the inner has none. */
	public void testResolveFromInnerToOuter() {
		CommandModel outerOnly = new FakeCommandModelBase("outer");
		CommandModel outerBoth = new FakeCommandModelBase("both");
		CommandModel innerBoth = new FakeCommandModelBase("both");
		CommandScope outer = new CommandScope(List.of(outerOnly, outerBoth));
		CommandScope middle = new CommandScope(outer, List.of());
		CommandScope inner = new CommandScope(middle, List.of(innerBoth));

		assertSame(innerBoth, inner.resolveCommand("both"));
		assertSame(outerBoth, outer.resolveCommand("both"));
		assertSame(outerOnly, inner.resolveCommand("outer"));
		assertNull(inner.resolveCommand("unknown"));
		assertEquals(List.of("both", "outer"), List.copyOf(inner.commandNames()));
		assertEquals("Commands of the outer scope are not shown in the inner one.", List.of(innerBoth),
			inner.getAllCommands());
	}

	/** Only declared commands are found by name, not those a displayed element contributes. */
	public void testOnlyDeclaredCommandsAreResolved() {
		CommandModel own = new FakeCommandModelBase("own");
		CommandModel declared = new FakeCommandModelBase("declared");
		CommandModel contributed = new FakeCommandModelBase("contributed");
		CommandModel first = new FakeCommandModelBase("first");
		CommandScope scope = new CommandScope(List.of(own));
		scope.addCommand(contributed);
		scope.addCommandFirst(first);
		scope.declareCommand(declared);

		assertEquals(List.of(first, own, contributed, declared), scope.getAllCommands());
		assertEquals(List.of("own", "declared"), List.copyOf(scope.commandNames()));
		assertNull(scope.resolveCommand("contributed"));

		scope.removeCommand(declared);
		assertNull(scope.resolveCommand("declared"));

		scope.setCommands(List.of(contributed));
		assertNull(scope.resolveCommand("own"));
	}

}
