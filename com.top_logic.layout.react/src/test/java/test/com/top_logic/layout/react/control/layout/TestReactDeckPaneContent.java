/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.layout;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.ReactControl;
import com.top_logic.layout.react.control.common.ReactTextControl;
import com.top_logic.layout.react.control.layout.ReactDeckPaneControl;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests a {@link ReactDeckPaneControl} without cards, showing one exchangeable content.
 */
@SuppressWarnings("javadoc")
public class TestReactDeckPaneContent extends TestCase {

	/** Name of the state holding the shown content. */
	private static final String ACTIVE_CHILD = "activeChild";

	/**
	 * A deck pane that hands out its own state, which is otherwise visible to the control only.
	 */
	private static final class DeckProbe extends ReactDeckPaneControl {

		DeckProbe(ReactContext context) {
			super(context);
		}

		Object state(String key) {
			return getState(key);
		}
	}

	private ReactContext _context;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_context = new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

	/**
	 * A deck pane without cards shows nothing until it is given a content.
	 */
	public void testEmpty() {
		DeckProbe deck = new DeckProbe(_context);
		deck.attach();

		assertNull(deck.getContent());
		assertNull(deck.state(ACTIVE_CHILD));
		assertTrue("A deck pane without cards offers no card selection.",
			!deck.scriptingCommands().contains(ReactDeckPaneControl.SELECT_CHILD_COMMAND));
	}

	/**
	 * An exchanged content is detached but not disposed, the shown one is displayed with the deck
	 * pane.
	 */
	public void testExchange() {
		DeckProbe deck = new DeckProbe(_context);
		ReactControl first = text("first");
		deck.showContent(first);
		assertFalse("Not displayed before the deck pane is.", first.isAttached());

		deck.attach();
		assertTrue(first.isAttached());
		assertSame(first, deck.state(ACTIVE_CHILD));

		ReactControl second = text("second");
		deck.showContent(second);

		assertSame(second, deck.getContent());
		assertTrue(second.isAttached());
		assertFalse(first.isAttached());
		assertFalse("The caller decides what becomes of the content shown before.", first.isDisposed());

		deck.showContent(null);
		assertNull(deck.getContent());
		assertFalse(second.isAttached());

		deck.showContent(second);
		assertTrue("A content kept is shown again.", second.isAttached());
	}

	/**
	 * The shown content is disposed with the deck pane.
	 */
	public void testDisposedWithDeck() {
		DeckProbe deck = new DeckProbe(_context);
		ReactControl content = text("content");
		deck.showContent(content);

		deck.cleanupTree();

		assertTrue(content.isDisposed());
	}

	/**
	 * A deck pane with cards shows the selected card only.
	 */
	public void testCardsRejectContent() {
		ReactDeckPaneControl deck = new ReactDeckPaneControl(_context, List.of(() -> text("card")));
		try {
			deck.showContent(text("content"));
			fail("A deck pane with cards shows the selected card.");
		} catch (IllegalStateException ex) {
			// Expected.
		}
	}

	private ReactControl text(String text) {
		return new ReactTextControl(_context, text);
	}

	/**
	 * Test suite.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestReactDeckPaneContent.class,
				TypeIndex.Module.INSTANCE, ThreadContextManager.Module.INSTANCE, ResourcesModule.Module.INSTANCE));
	}

}
