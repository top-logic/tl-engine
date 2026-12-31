/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.overlay;

import java.util.Map;

import junit.framework.TestCase;

import com.top_logic.basic.json.JSON;
import com.top_logic.layout.react.DefaultReactContext;
import com.top_logic.layout.react.ReactContext;
import com.top_logic.layout.react.control.overlay.DismissArguments;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl;
import com.top_logic.layout.react.control.overlay.ReactSnackbarControl.Variant;
import com.top_logic.layout.react.servlet.SSEUpdateQueue;
import com.top_logic.layout.react.state.SnackbarState;
import com.top_logic.layout.react.window.ReactWindowRegistry;

/**
 * Tests that a {@link ReactSnackbarControl} shows every message it is given: one at a time, in
 * arrival order.
 *
 * <p>
 * A burst of notifications (e.g. one per file of a failed upload) arrives within milliseconds. The
 * snackbar displays a single message, so the messages behind the visible one must wait for their
 * turn rather than replace it.
 * </p>
 */
public class TestReactSnackbarControl extends TestCase {

	private int _dismissed;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_dismissed = 0;
	}

	/**
	 * A message arriving while another one is shown waits, and takes the screen when that one is
	 * dismissed.
	 */
	public void testASecondMessageWaitsForItsTurn() {
		ReactSnackbarControl snackbar = snackbar();

		snackbar.showHtml("first", Variant.ERROR);
		snackbar.showHtml("second", Variant.ERROR);

		assertEquals("first", content(snackbar));
		assertTrue(visible(snackbar));
		int firstGeneration = generation(snackbar);

		dismiss(snackbar, firstGeneration);

		assertEquals("second", content(snackbar));
		assertTrue("The snackbar stays on screen while the queue feeds it.", visible(snackbar));
		assertTrue("Each message is shown under a generation of its own.",
			generation(snackbar) > firstGeneration);
		assertEquals("The snackbar has not gone off screen yet.", 0, _dismissed);
	}

	/** The queue is worked off in arrival order, one message per dismiss. */
	public void testMessagesAreShownInArrivalOrder() {
		ReactSnackbarControl snackbar = snackbar();

		snackbar.showHtml("first", Variant.ERROR);
		snackbar.showHtml("second", Variant.ERROR);
		snackbar.showHtml("third", Variant.ERROR);

		assertEquals("first", content(snackbar));
		dismiss(snackbar, generation(snackbar));
		assertEquals("second", content(snackbar));
		dismiss(snackbar, generation(snackbar));
		assertEquals("third", content(snackbar));

		dismiss(snackbar, generation(snackbar));
		assertFalse(visible(snackbar));
		assertEquals(1, _dismissed);
	}

	/** A dismiss reporting an outdated generation belongs to a message already gone: it is ignored. */
	public void testAStaleDismissChangesNothing() {
		ReactSnackbarControl snackbar = snackbar();

		snackbar.showHtml("first", Variant.ERROR);
		snackbar.showHtml("second", Variant.ERROR);
		int shown = generation(snackbar);

		dismiss(snackbar, shown - 1);

		assertEquals("first", content(snackbar));
		assertTrue(visible(snackbar));
		assertEquals(shown, generation(snackbar));
		assertEquals(0, _dismissed);
	}

	/** With nothing left to show, a dismiss takes the snackbar off screen and reports that. */
	public void testTheLastDismissEndsTheSeries() {
		ReactSnackbarControl snackbar = snackbar();

		snackbar.showHtml("only", Variant.ERROR);
		dismiss(snackbar, generation(snackbar));

		assertFalse(visible(snackbar));
		assertEquals(1, _dismissed);
	}

	/** A message given while nothing is shown goes on screen right away. */
	public void testAMessageGivenToAnEmptySnackbarIsShownAtOnce() {
		ReactSnackbarControl snackbar = snackbar();

		snackbar.showHtml("first", Variant.ERROR);
		dismiss(snackbar, generation(snackbar));
		snackbar.showHtml("later", Variant.INFO);

		assertEquals("later", content(snackbar));
		assertTrue(visible(snackbar));
	}

	/**
	 * The display time of a message follows the length of the text the user reads, whatever markup it
	 * is written with; each message of a series has its own.
	 */
	public void testTheDisplayTimeFollowsTheLengthOfTheText() {
		ReactSnackbarControl snackbar = snackbar();
		String reasons = "reason ".repeat(100);

		snackbar.showHtml("<div class=\"some-class\">Failed</div><ul><li>" + reasons + "</li></ul>", Variant.ERROR);
		snackbar.showHtml("Saved", Variant.SUCCESS);

		assertEquals(displayTime("Failed" + reasons), duration(snackbar));
		dismiss(snackbar, generation(snackbar));
		assertEquals(displayTime("Saved"), duration(snackbar));
		dismiss(snackbar, generation(snackbar));

		snackbar.show("A plain text.");
		assertEquals(displayTime("A plain text."), duration(snackbar));
	}

	/** A snackbar whose messages stay until they are dismissed has no display time, however long the text is. */
	public void testAStickySnackbarHasNoDisplayTime() {
		ReactSnackbarControl snackbar = new ReactSnackbarControl(context(), "", Variant.INFO, 0, () -> _dismissed++);

		snackbar.showHtml("only", Variant.ERROR);

		assertEquals(0, duration(snackbar));
	}

	/**
	 * A message on screen when the page is left - the tree of the window is detached, see
	 * {@link ReactWindowRegistry#windowUnloaded(String, String)} - is not shown again by the page
	 * displaying the tree next; a message given while the tree is detached is.
	 */
	public void testAMessageOfAPageThatIsGoneIsNotShownAgain() {
		ReactSnackbarControl snackbar = snackbar();
		snackbar.attach();
		snackbar.showHtml("refused", Variant.WARNING);
		snackbar.showHtml("queued", Variant.ERROR);

		snackbar.detach();

		assertFalse("The message of the page that is gone is off screen.", visible(snackbar));
		assertEquals(1, _dismissed);

		snackbar.showHtml("given meanwhile", Variant.INFO);
		snackbar.attach();

		assertTrue(visible(snackbar));
		assertEquals("The queued message is gone with the page.", "given meanwhile", content(snackbar));
		dismiss(snackbar, generation(snackbar));
		assertFalse(visible(snackbar));
	}

	/**
	 * A message taken back while on screen goes away: the next waiting message takes its place,
	 * or the snackbar goes off screen.
	 */
	public void testAMessageOnScreenIsTakenBack() {
		ReactSnackbarControl snackbar = snackbar();

		Runnable retract = snackbar.showRetractableHtml("first", Variant.ERROR);
		snackbar.showHtml("second", Variant.ERROR);
		retract.run();
		assertEquals("second", content(snackbar));
		assertTrue(visible(snackbar));

		Runnable retractLast = snackbar.showRetractableHtml("third", Variant.ERROR);
		dismiss(snackbar, generation(snackbar));
		assertEquals("third", content(snackbar));
		retractLast.run();
		assertFalse(visible(snackbar));
		assertEquals(1, _dismissed);
	}

	/**
	 * A waiting message taken back is never shown, and taking back a message already gone changes
	 * nothing.
	 */
	public void testAWaitingMessageIsDroppedWhenTakenBack() {
		ReactSnackbarControl snackbar = snackbar();

		snackbar.showHtml("first", Variant.ERROR);
		Runnable retract = snackbar.showRetractableHtml("second", Variant.ERROR);
		retract.run();
		dismiss(snackbar, generation(snackbar));
		assertFalse("The taken back message is not shown.", visible(snackbar));

		snackbar.showHtml("third", Variant.ERROR);
		retract.run();
		assertEquals("third", content(snackbar));
	}

	/** What waits for the messages runs once, after the last one is gone. */
	public void testWhenMessagesClosed() {
		ReactSnackbarControl snackbar = snackbar();
		snackbar.attach();
		int[] closed = new int[1];

		snackbar.asErrorSink().whenMessagesClosed(() -> closed[0]++);
		assertEquals("Nothing is shown.", 1, closed[0]);

		snackbar.showHtml("first", Variant.INFO);
		snackbar.showHtml("second", Variant.INFO);
		snackbar.asErrorSink().whenMessagesClosed(() -> closed[0]++);
		dismiss(snackbar, generation(snackbar));
		assertEquals("The second message is still to be read.", 1, closed[0]);

		dismiss(snackbar, generation(snackbar));
		assertEquals(2, closed[0]);

		snackbar.showHtml("third", Variant.INFO);
		dismiss(snackbar, generation(snackbar));
		assertEquals("Run once.", 2, closed[0]);
	}

	/** Whoever waits for the messages is told so, although another one waiting fails. */
	public void testEachWaitingActionIsRun() {
		ReactSnackbarControl snackbar = snackbar();
		snackbar.attach();
		int[] closed = new int[1];
		snackbar.showHtml("first", Variant.INFO);
		snackbar.whenHidden(() -> {
			throw new IllegalStateException("Failure provoked by the test.");
		});
		snackbar.whenHidden(() -> closed[0]++);

		try {
			snackbar.detach();
			fail("The failure is reported.");
		} catch (IllegalStateException ex) {
			assertEquals("Failure provoked by the test.", ex.getMessage());
		}

		assertEquals(1, closed[0]);
	}

	/** A message nobody sees, because the page is gone, is not waited for. */
	public void testMessagesOfClosedPage() {
		ReactSnackbarControl snackbar = snackbar();
		snackbar.attach();
		int[] closed = new int[1];
		snackbar.showHtml("first", Variant.INFO);
		snackbar.asErrorSink().whenMessagesClosed(() -> closed[0]++);

		snackbar.detach();
		assertEquals(1, closed[0]);

		snackbar.showHtml("second", Variant.INFO);
		snackbar.asErrorSink().whenMessagesClosed(() -> closed[0]++);
		assertEquals(2, closed[0]);
	}

	private static int displayTime(String text) {
		return ReactSnackbarControl.DEFAULT_DURATION
			+ text.length() * ReactSnackbarControl.READING_TIME_PER_CHARACTER;
	}

	private static int duration(ReactSnackbarControl snackbar) {
		return ((Number) state(snackbar).get(SnackbarState.DURATION__PROP)).intValue();
	}

	private void dismiss(ReactSnackbarControl snackbar, int generation) {
		snackbar.executeCommand(ReactSnackbarControl.DISMISS_COMMAND,
			Map.of(DismissArguments.GENERATION, Integer.valueOf(generation)));
	}

	private static String content(ReactSnackbarControl snackbar) {
		return (String) state(snackbar).get(SnackbarState.CONTENT__PROP);
	}

	private static boolean visible(ReactSnackbarControl snackbar) {
		return Boolean.TRUE.equals(state(snackbar).get(SnackbarState.VISIBLE__PROP));
	}

	private static int generation(ReactSnackbarControl snackbar) {
		Object generation = state(snackbar).get(SnackbarState.GENERATION__PROP);
		assertTrue("The client is told a generation: " + generation, generation instanceof Number);
		return ((Number) generation).intValue();
	}

	@SuppressWarnings("unchecked")
	private static Map<String, Object> state(ReactSnackbarControl snackbar) {
		try {
			return (Map<String, Object>) JSON.fromString(snackbar.stateAsJSON());
		} catch (JSON.ParseException ex) {
			throw new AssertionError("The state sent to the client is not JSON.", ex);
		}
	}

	private ReactSnackbarControl snackbar() {
		return new ReactSnackbarControl(context(), "", Variant.SUCCESS, () -> _dismissed++);
	}

	private static ReactContext context() {
		return new DefaultReactContext("", "test", new SSEUpdateQueue(), new ReactWindowRegistry("test"));
	}

}
