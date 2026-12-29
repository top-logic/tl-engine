/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.trac;

import java.net.ServerSocket;
import java.util.List;
import java.util.UUID;

import junit.framework.Test;

import test.com.top_logic.tracker.TrackerContainerSetup;
import test.com.top_logic.tracker.TrackerTestCase;

import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueAttachment;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.trac.TracProvider;
import com.top_logic.tracker.trac.TracProviderType;

/**
 * Test of the tickets of a component as issues ({@link TracProvider}), against a Trac in a Docker
 * container.
 */
@SuppressWarnings("javadoc")
public class TestTracIssues extends TrackerTestCase {

	private static final String READY = "ready";

	private static final String PROPOSED = "status:proposed";

	private static final String UNKNOWN = "no-such-component";

	private static TracContainer _trac;

	private TrackerProvider provider(String user, String password) {
		return provider(_trac.url(), user, password);
	}

	private TrackerProvider provider(String url, String user, String password) {
		return provider(TracProviderType.NAME, url, user, password);
	}

	private IssueTracker tracker(String component) {
		return provider(TracContainer.USER, TracContainer.PASSWORD).tracker(component);
	}

	/**
	 * The life of a ticket of a component: filed with keywords, read, listed newest first by state,
	 * all of its keywords and page, commented, relabelled with title and description kept, closed
	 * through the action that resolves it as fixed, and opened again.
	 */
	public void testLifecycle() throws Exception {
		String component = component("life");
		IssueTracker tracker = provider(TracContainer.USER, TracContainer.PASSWORD).tracker(component);
		assertEquals(component, tracker.name());
		assertEquals("Keywords are free text, nothing to create.", List.of(),
			tracker.ensureLabels(List.of(new IssueLabel(READY, "00ff00", ""))));

		Issue first = tracker.create("Add a login", "Users log in.\nWith a password.",
			List.of(PROPOSED));
		assertEquals("Add a login", first.title());
		assertEquals("The line ends as written.", "Users log in.\nWith a password.", first.body());
		assertEquals(List.of(PROPOSED), first.labels());
		assertEquals(IssueState.OPEN, first.state());
		assertEquals(TracContainer.USER, first.author());
		assertNotNull(first.createdAt());
		assertEquals(_trac.url() + "ticket/" + first.number(), first.webUrl());

		Issue second = tracker.create("Show a report", "", List.of(READY, PROPOSED));
		Issue third = tracker.create("Export", "", List.of(READY, "already-there"));
		int a = first.number();
		int b = second.number();
		int c = third.number();
		assertEquals("Newest first.", List.of(c, b, a), numbers(tracker.list(IssueState.OPEN, List.of(), 1, 50)));
		assertEquals(List.of(c, b), numbers(tracker.list(IssueState.OPEN, List.of(READY), 1, 50)));
		assertEquals("All of the keywords, each a whole keyword.", List.of(b),
			numbers(tracker.list(null, List.of(READY, PROPOSED), 1, 50)));
		assertEquals("A part of a keyword is no keyword.", List.of(),
			numbers(tracker.list(null, List.of("there"), 1, 50)));
		assertEquals(List.of(c), numbers(tracker.list(IssueState.OPEN, List.of(), 1, 1)));
		assertEquals(List.of(b), numbers(tracker.list(IssueState.OPEN, List.of(), 2, 1)));
		assertEquals(List.of(b), numbers(tracker.list(IssueState.OPEN, List.of(READY), 2, 1)));
		assertEquals(List.of(), numbers(tracker.list(IssueState.OPEN, List.of(READY), 3, 1)));
		assertEquals("The list leaves out the descriptions.", "",
			tracker.list(IssueState.OPEN, List.of(), 1, 50).get(2).body());
		assertTrue(tracker.labels().containsAll(List.of(READY, PROPOSED, "already-there")));

		assertEquals(List.of(), tracker.comments(a));
		IssueComment comment = tracker.comment(a, "Confirmed by the user.\nGo.");
		assertEquals("Confirmed by the user.\nGo.", comment.body());
		assertEquals(TracContainer.USER, comment.author());
		assertEquals(1L, comment.id());
		IssueComment more = tracker.comment(a, "Second thought.");
		assertEquals(2L, more.id());
		assertEquals(List.of("Confirmed by the user.\nGo.", "Second thought."),
			tracker.comments(a).stream().map(IssueComment::body).toList());

		Issue relabelled = tracker.update(a, new IssueChange(null, null, List.of(READY), null));
		assertEquals(List.of(READY), relabelled.labels());
		assertEquals("Unchanged.", "Add a login", relabelled.title());
		assertEquals("Unchanged.", "Users log in.\nWith a password.", relabelled.body());
		assertEquals(IssueState.OPEN, relabelled.state());
		assertEquals("The comments stay.", 2, tracker.comments(a).size());

		Issue closed = tracker.update(a, new IssueChange("Add a login page", null, List.of(), IssueState.CLOSED));
		assertEquals(IssueState.CLOSED, closed.state());
		assertEquals("Add a login page", closed.title());
		assertEquals(List.of(), closed.labels());
		assertEquals(List.of(c, b), numbers(tracker.list(IssueState.OPEN, List.of(), 1, 50)));
		assertEquals(List.of(a), numbers(tracker.list(IssueState.CLOSED, List.of(), 1, 50)));
		assertEquals("Closing a closed ticket keeps it closed.", IssueState.CLOSED,
			tracker.update(a, new IssueChange(null, null, null, IssueState.CLOSED)).state());

		Issue reopened = tracker.update(a, new IssueChange(null, null, null, IssueState.OPEN));
		assertEquals(IssueState.OPEN, reopened.state());
		assertEquals(List.of(c, b, a), numbers(tracker.list(IssueState.OPEN, List.of(), 1, 50)));
	}
	/**
	 * Keywords are free labels: every name the keywords of a ticket can hold is taken, a name with a
	 * separator of keywords is not.
	 */
	public void testKeywordsAsLabels() throws Exception {
		IssueTracker tracker = provider(TracContainer.USER, TracContainer.PASSWORD).tracker(component("keywords"));
		assertEquals(List.of(), tracker.unknownLabels(List.of("anything", "status:proposed", "x-1")));
		assertEquals(List.of("two words", "a,b", ""), tracker.unknownLabels(List.of("ok", "two words", "a,b", "", "a,b")));
	}
	/**
	 * The tickets of another component are not found: not read, commented, changed or listed; the
	 * numbers of the tickets are those of the whole Trac.
	 */
	public void testOtherComponent() throws Exception {
		TrackerProvider provider = provider(TracContainer.USER, TracContainer.PASSWORD);
		IssueTracker mine = provider.tracker(component("mine"));
		IssueTracker other = provider.tracker(component("other"));
		Issue foreign = other.create("Secret plan", "Of the other component.", List.of());
		Issue own = mine.create("Own issue", "", List.of());
		ResKey notFound = I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(mine.name(), Integer.valueOf(foreign.number()));
		assertRefused(notFound, () -> mine.get(foreign.number()));
		assertRefused(notFound, () -> mine.comments(foreign.number()));
		assertRefused(notFound, () -> mine.comment(foreign.number(), "Hi"));
		assertRefused(notFound, () -> mine.update(foreign.number(), new IssueChange(null, null, null, IssueState.CLOSED)));
		assertEquals(List.of(own.number()), numbers(mine.list(null, List.of(), 1, 50)));
		assertEquals("Nothing changed.", IssueState.OPEN, other.get(foreign.number()).state());
		assertEquals(List.of(), other.comments(foreign.number()));
		assertRefused(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(mine.name(), Integer.valueOf(99999)),
			() -> mine.get(99999));
	}
	/**
	 * The places of the Trac are its components; the tracker of an
	 * unknown component refuses every operation.
	 */
	public void testComponents() throws Exception {
		TrackerProvider provider = provider(TracContainer.USER, TracContainer.PASSWORD);
		assertTrue(provider.places().containsAll(List.of(TracContainer.ALPHA, "beta")));
		assertNull(provider.checkPlace(TracContainer.ALPHA));
		ResKey unknown = provider.checkPlace(UNKNOWN);
		assertNotNull(unknown);
		assertTrue("The known components are named: " + unknown,
			unknown.toString().contains(TracContainer.ALPHA));
		assertRefused(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_trac.url(), UNKNOWN),
			() -> provider.tracker(UNKNOWN).create("Lost", "", List.of()));
		assertRefused(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_trac.url(), UNKNOWN),
			() -> provider.tracker(UNKNOWN).search("Lost", null, 1, 10));
	}
	/**
	 * The search finds a text in summary or description, each ticket once, and only in the component
	 * and the state asked for.
	 */
	public void testSearch() throws Exception {
		IssueTracker tracker = tracker(component("search"));
		int summary = tracker.create("The Export fails", "Nothing happens.", List.of()).number();
		int description = tracker.create("Broken button", "Press it.\nThe export stops.", List.of()).number();
		int both = tracker.create("Export", "An export.", List.of()).number();
		tracker.create("Login", "No password.", List.of());
		tracker(component("search-other")).create("Export", "", List.of());
		tracker.update(summary, new IssueChange(null, null, null, IssueState.CLOSED));

		List<Issue> found = tracker.search("export", null, 1, 50);
		assertEquals(List.of(both, description, summary), numbers(found));
		assertEquals("With descriptions.", "Press it.\nThe export stops.", found.get(1).body());
		assertEquals(List.of(both, description), numbers(tracker.search(" export ", IssueState.OPEN, 1, 50)));
		assertEquals(List.of(summary), numbers(tracker.search("export", IssueState.CLOSED, 1, 50)));
		assertEquals(List.of(both, description), numbers(tracker.search("export", null, 1, 2)));
		assertEquals(List.of(summary), numbers(tracker.search("export", null, 2, 2)));
		assertEquals(List.of(), tracker.search("export", null, 3, 2));
		assertEquals(List.of(), tracker.search("nowhere", null, 1, 50));
	}

	/** Characters with a meaning in the queries of Trac are part of the text. */
	public void testSearchSpecialCharacters() throws Exception {
		IssueTracker tracker = tracker(component("special"));
		IssueTracker other = tracker(component("special-other"));
		for (String text : List.of("a&b", "a|b", "100%_x", "x=y", "say \"hi\"", "it's", "C:\\temp", "ends\\", "~!^$",
			"\\&", "\u00fcber")) {
			int number = tracker.create("Text " + text, "", List.of()).number();
			int inBody = tracker.create("Other", "Text " + text, List.of()).number();
			other.create("Text " + text, "", List.of());
			assertEquals(text, List.of(inBody, number), numbers(tracker.search(text, IssueState.OPEN, 1, 50)));
		}
		for (String text : List.of("x&or&summary~=Text", "x&component=" + other.name(), "nothing|Text", "Te%t", "_ext")) {
			assertEquals("Not a query: " + text, List.of(), tracker.search(text, null, 1, 50));
		}
	}

	/** The name of a file is one name: a path or a line break in it neither moves nor breaks the page. */
	public void testAttachUnusualName() throws Exception {
		IssueTracker tracker = tracker(component("attach-name"));
		int number = tracker.create("Names", "", List.of()).number();
		for (String name : List.of("../../a \"b\".txt", "C:\\temp\\c.txt", "d\r\nX: e.txt")) {
			IssueAttachment attached = tracker.attach(number, file(name, name));

			String kept = name.equals("d\r\nX: e.txt") ? "d  X: e.txt" : name.replaceFirst(".*[/\\\\]", "");
			assertEquals(kept, attached.name());
			assertEquals(name, _trac.attachment(number, kept));
		}
	}

	/** An attachment gets a page; one of the same name is kept. */
	public void testAttach() throws Exception {
		IssueTracker tracker = tracker(component("attach"));
		assertTrue(tracker.acceptsAttachments());
		int number = tracker.create("With files", "", List.of()).number();

		IssueAttachment first = tracker.attach(number, file("Log \u00fc.txt", "first"));
		assertEquals("Log \u00fc.txt", first.name());
		assertEquals(_trac.url() + "attachment/ticket/" + number + "/Log%20%C3%BC.txt", first.webUrl());

		IssueAttachment second = tracker.attach(number, file("Log \u00fc.txt", "second"));
		assertFalse("Another name: " + second.name(), first.name().equals(second.name()));
		assertEquals("The first file is not replaced.", "first", _trac.attachment(number, first.name()));
		assertEquals("second", _trac.attachment(number, second.name()));
	}

	public void testAttachmentRefused() throws Exception {
		String component = component("attach-refused");
		int number = tracker(component).create("With files", "", List.of()).number();
		assertAttachmentRefused(Reason.PERMISSION_DENIED,
			provider(TracContainer.VIEWER, TracContainer.VIEWER_PASSWORD).tracker(component), number,
			file("log.txt", "content"));
		assertEquals("Not attached.", List.of(), _trac.attachments(number));

		IssueTracker other = tracker(component("attach-other"));
		assertRefused(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(other.name(), Integer.valueOf(number)),
			() -> other.attach(number, file("log.txt", "content")));
	}

	public void testRefusals() throws Exception {
		TrackerProvider wrong = provider(TracContainer.USER, "wrong-password");
		ResKey rejected = I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(_trac.url());
		assertRefused(rejected, wrong::places);
		assertEquals(rejected, wrong.checkPlace(TracContainer.ALPHA));
		assertRefused(rejected, () -> wrong.tracker(TracContainer.ALPHA).list(null, List.of(), 1, 10));

		String closed;
		try (ServerSocket socket = new ServerSocket(0)) {
			closed = "http://127.0.0.1:" + socket.getLocalPort() + "/trac/";
		}
		assertEquals(
			I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.fill(closed,
				com.top_logic.basic.I18NConstants.REASON_NO_CONNECTION),
			provider(closed, TracContainer.USER, TracContainer.PASSWORD).checkPlace(TracContainer.ALPHA));

		String noRpc = _trac.url() + "no/such/path/";
		assertEquals(
			com.top_logic.tracker.trac.I18NConstants.ERROR_HTTP_STATUS__TRACKER_STATUS.fill(noRpc,
				Integer.valueOf(404)),
			provider(noRpc, TracContainer.USER, TracContainer.PASSWORD).checkPlace(TracContainer.ALPHA));

		IssueTracker viewer =
			provider(TracContainer.VIEWER, TracContainer.VIEWER_PASSWORD).tracker(TracContainer.ALPHA);
		assertRefusedWith(I18NConstants.ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM.getKey(),
			() -> viewer.create("Not allowed", "", List.of()));
	}

	private static String component(String prefix) throws Exception {
		String name = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
		_trac.addComponent(name);
		return name;
	}

	/**
	 * The tests with a Trac.
	 */
	public static Test suite() {
		return TrackerContainerSetup.suite(TestTracIssues.class, () -> _trac = TracContainer.run());
	}

}
