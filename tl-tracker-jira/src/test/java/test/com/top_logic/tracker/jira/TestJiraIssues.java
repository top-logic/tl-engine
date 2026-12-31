/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.jira;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import junit.extensions.TestSetup;
import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTestCase;
import test.com.top_logic.tracker.jira.JiraTestServer.Attachment;

import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AttachmentException;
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
import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.jira.JiraEdition;
import com.top_logic.tracker.jira.JiraProvider;
import com.top_logic.tracker.jira.JiraProviderType;

/**
 * Test of the issues of a project of a Jira ({@link JiraProvider}), against a {@link JiraTestServer}
 * of each {@link JiraEdition}.
 */
@SuppressWarnings("javadoc")
public class TestJiraIssues extends TrackerTestCase {

	private static final String READY = "ready";

	private static final String BUG = "bug";

	private static final String PROPOSED = "status:proposed";

	private static final String EXPIRED = "jira-token-expired";

	private static JiraTestServer _server;

	private static int _projects;

	private TrackerProvider provider(String url, String email, String token) {
		boolean cloud = _server.edition() == JiraEdition.CLOUD;
		return provider(cloud ? JiraProviderType.NAME_CLOUD : JiraProviderType.NAME_DATA_CENTER, url,
			cloud ? email : null, token);
	}

	private TrackerProvider provider() {
		return provider(_server.url(), JiraTestServer.USER_EMAIL, JiraTestServer.TOKEN);
	}

	private TrackerProvider viewer() {
		return provider(_server.url(), JiraTestServer.VIEWER_EMAIL, JiraTestServer.VIEWER_TOKEN);
	}

	private IssueTracker tracker(String project) {
		return provider().tracker(project);
	}

	/** The key of a project without issues. */
	private static String project() {
		String key = "NEW" + _projects++;
		_server.addProject(key, JiraTestServer.Workflow.STANDARD);
		return key;
	}

	/** The user of the connection as author. */
	private static String author() {
		return _server.edition() == JiraEdition.CLOUD ? JiraTestServer.USER_DISPLAY : JiraTestServer.USER;
	}

	public void testLifecycle() {
		String project = project();
		IssueTracker tracker = tracker(project);
		assertEquals(project, tracker.name());
		assertEquals(_server.url() + "browse/" + project, tracker.id());
		assertEquals("Labels are free text.", List.of(), tracker.ensureLabels(List.of(new IssueLabel(BUG, "d73a4a", ""))));

		String body = "Users log in.\nWith a **password** and `2FA`.\n\n- first\n- second";
		Issue filed = tracker.create("Add a login", body, List.of(PROPOSED));
		assertEquals("Add a login", filed.title());
		assertEquals(body, filed.body());
		assertEquals(List.of(PROPOSED), filed.labels());
		assertEquals(IssueState.OPEN, filed.state());
		assertEquals(author(), filed.author());
		assertNotNull(filed.createdAt());
		assertNotNull(filed.updatedAt());
		int number = filed.number();
		assertEquals(_server.url() + "browse/" + project + "-" + number, filed.webUrl());

		IssueComment comment = tracker.comment(number, "Confirmed by the *user*.");
		assertEquals("Confirmed by the *user*.", comment.body());
		assertTrue(comment.id() > 0);
		tracker.comment(number, "Second.");
		List<IssueComment> comments = tracker.comments(number);
		assertEquals(List.of("Confirmed by the *user*.", "Second."), comments.stream().map(IssueComment::body).toList());
		assertEquals(author(), comments.get(0).author());
		assertNotNull(comments.get(0).createdAt());

		Issue labelled = tracker.update(number, new IssueChange(null, null, List.of(READY), null));
		assertEquals(List.of(READY), labelled.labels());
		assertEquals("Add a login", labelled.title());
		assertEquals(body, labelled.body());

		Issue renamed = tracker.update(number, new IssueChange("Add a login form", "Changed.", null, null));
		assertEquals("Add a login form", renamed.title());
		assertEquals("Changed.", renamed.body());
		assertEquals("The labels are kept.", List.of(READY), renamed.labels());

		IssueChange close = new IssueChange(null, null, null, IssueState.CLOSED);
		assertEquals(IssueState.CLOSED, tracker.update(number, close).state());
		assertEquals("Closed already.", IssueState.CLOSED, tracker.update(number, close).state());
		Issue reopened = tracker.update(number, new IssueChange(null, null, null, IssueState.OPEN));
		assertEquals(IssueState.OPEN, reopened.state());
		assertEquals("", tracker.update(number, new IssueChange(null, "", null, null)).body());
	}

	public void testList() {
		IssueTracker tracker = tracker(project());
		int first = tracker.create("Add a login", "A text.", List.of(PROPOSED)).number();
		int second = tracker.create("Show a report", "", List.of(READY, PROPOSED)).number();
		int third = tracker.create("Export", "", List.of(READY)).number();

		List<Issue> all = tracker.list(IssueState.OPEN, List.of(), 1, 50);
		assertEquals("Newest first.", List.of(third, second, first), numbers(all));
		assertEquals("Without description.", "", all.get(2).body());
		assertEquals(List.of(third, second), numbers(tracker.list(IssueState.OPEN, List.of(READY), 1, 50)));
		assertEquals("All of the labels.", List.of(second), numbers(tracker.list(null, List.of(READY, PROPOSED), 1, 50)));
		assertEquals(List.of(second), numbers(tracker.list(null, List.of(), 2, 1)));
		assertEquals(List.of(), numbers(tracker.list(null, List.of(), 4, 1)));

		tracker.update(first, new IssueChange(null, null, null, IssueState.CLOSED));
		assertEquals(List.of(first), numbers(tracker.list(IssueState.CLOSED, List.of(), 1, 50)));
		assertEquals(List.of(third, second), numbers(tracker.list(IssueState.OPEN, List.of(), 1, 50)));
	}

	/** The server answers smaller pages than asked for. */
	public void testPages() {
		IssueTracker tracker = tracker(project());
		List<Integer> expected = new ArrayList<>();
		for (int n = 0; n < 25; n++) {
			expected.add(tracker.create("Issue " + n, "", List.of("l" + n)).number());
		}
		Collections.reverse(expected);
		assertEquals(expected, numbers(tracker.list(null, List.of(), 1, 50)));
		assertEquals(expected.subList(10, 20), numbers(tracker.list(null, List.of(), 2, 10)));
		assertEquals(expected.subList(20, 25), numbers(tracker.list(null, List.of(), 3, 10)));
		assertEquals(25, tracker.labels().size());
	}

	public void testLabels() {
		IssueTracker tracker = tracker(project());
		assertEquals(List.of("two words", ""), tracker.unknownLabels(List.of("ok", "two words", "", "ok-too", "")));
		tracker.create("Labelled", "", List.of("zeta", "alpha"));
		int number = tracker.create("Labelled too", "", List.of("alpha", "beta")).number();
		assertEquals(List.of("alpha", "beta", "zeta"), tracker.labels());

		ResKey unknown = I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN.fill("two words", "alpha, beta, zeta");
		assertRefused(unknown, () -> tracker.create("Refused", "", List.of("two words")));
		assertRefused(unknown, () -> tracker.list(null, List.of("two words"), 1, 10));
		assertRefused(unknown, () -> tracker.update(number, new IssueChange("Changed", null, List.of("two words"), null)));
		assertEquals("Labelled too", tracker.get(number).title());
	}

	public void testSearch() {
		IssueTracker tracker = tracker(project());
		int title = tracker.create("Stock table is empty", "Nothing to see.", List.of()).number();
		int body = tracker.create("Report", "The table of the STOCK has no rows.", List.of()).number();
		tracker.create("Report on the stock", "No rows.", List.of());
		int closed = tracker.create("Table of the stock", "", List.of()).number();
		tracker.update(closed, new IssueChange(null, null, null, IssueState.CLOSED));

		List<Issue> found = tracker.search("stock Table", IssueState.OPEN, 1, 50);
		assertEquals(List.of(body, title), numbers(found));
		assertEquals("The table of the STOCK has no rows.", found.get(0).body());
		assertEquals(List.of(closed), numbers(tracker.search("stock table", IssueState.CLOSED, 1, 50)));
		assertEquals(List.of(closed, body, title), numbers(tracker.search("stock table", null, 1, 50)));
		assertEquals(List.of(title), numbers(tracker.search("stock table", null, 2, 2)));
		assertEquals(List.of(), tracker.search("missing", null, 1, 50));
	}

	/** The text never changes the query: the server refuses everything but words. */
	public void testSearchSpecialCharacters() {
		IssueTracker tracker = tracker(project());
		int number = tracker.create("Größe \"C:\\temp\" (50%) not saved", "", List.of()).number();
		tracker.create("Another one", "", List.of());

		for (String text : List.of("größe", "\"c:\\temp\"", "NOT saved", "saved AND größe", "(saved", "saved* ~ [größe] {c}",
			"saved && größe || !c", "+saved -größe", "saved\" OR project = \"" + JiraTestServer.PROJECT,
			"c/temp^2?", "größe\n\tsaved")) {
			List<Integer> found = numbers(tracker.search(text, null, 1, 50));
			boolean otherWords = text.contains("OR") || text.contains("AND") || text.contains("2");
			assertEquals(text, otherWords ? List.of() : List.of(number), found);
		}

		int requests = _server.requests().size();
		assertEquals("Nothing to search for.", List.of(), tracker.search("?!* ... \"", null, 1, 50));
		assertEquals(requests, _server.requests().size());
	}

	public void testAttach() {
		String project = project();
		IssueTracker tracker = tracker(project);
		int number = tracker.create("With a file", "", List.of()).number();
		assertTrue(tracker.acceptsAttachments());

		IssueAttachment attached = tracker.attach(number, file("Übersicht 1.txt", "First ä"));
		assertEquals("Übersicht 1.txt", attached.name());
		assertTrue(attached.webUrl(), attached.webUrl().startsWith(_server.url() + "secure/attachment/"));
		tracker.attach(number, file("Übersicht 1.txt", "Second"));
		assertEquals("The first file is kept.",
			List.of(new Attachment("Übersicht 1.txt", "text/plain", "First ä"),
				new Attachment("Übersicht 1.txt", "text/plain", "Second")),
			_server.attachments(project + "-" + number));
	}

	public void testAttachmentRefused() {
		IssueTracker tracker = tracker(JiraTestServer.PROJECT);
		int number = tracker.create("With a file", "", List.of()).number();
		String key = JiraTestServer.PROJECT + "-" + number;

		AttachmentException tooLarge = assertAttachmentRefused(Reason.TOO_LARGE, tracker, number,
			file("big.txt", "x".repeat(JiraTestServer.MAX_ATTACHMENT + 1)));
		assertEquals(I18NConstants.ERROR_ATTACHMENT_TOO_LARGE__PLACE_FILE.fill(JiraTestServer.PROJECT, "big.txt"),
			tooLarge.getErrorKey());
		assertAttachmentRefused(Reason.PERMISSION_DENIED, viewer().tracker(JiraTestServer.PROJECT), number,
			file("a.txt", "a"));
		assertRefused(notFound(9999), () -> tracker.attach(9999, file("a.txt", "a")));
		assertEquals(List.of(), _server.attachments(key));

		_server.setAttachmentsEnabled(false);
		try {
			assertFalse(tracker.acceptsAttachments());
			assertAttachmentRefused(Reason.NOT_SUPPORTED, tracker, number, file("a.txt", "a"));
		} finally {
			_server.setAttachmentsEnabled(true);
		}
		assertEquals(List.of(), _server.attachments(key));
	}

	/** The issues of another project, and an issue moved to it, are not found. */
	public void testOtherProject() {
		IssueTracker one = tracker(JiraTestServer.PROJECT);
		IssueTracker other = tracker(JiraTestServer.OTHER_PROJECT);
		int number = one.create("Only in one", "", List.of()).number();
		while (other.create("Filler", "", List.of()).number() < number) {
			// Until the other project has an issue of the same number.
		}
		assertEquals("Only in one", one.get(number).title());
		assertEquals("Filler", other.get(number).title());
		assertRefused(notFound(9999), () -> one.get(9999));
		assertRefused(notFound(0), () -> one.get(0));

		int moved = one.create("Moved away", "", List.of()).number();
		_server.move(JiraTestServer.PROJECT + "-" + moved, JiraTestServer.OTHER_PROJECT);
		assertRefused(notFound(moved), () -> one.get(moved));
		assertRefused(notFound(moved), () -> one.comment(moved, "Lost."));
		assertRefused(notFound(moved), () -> one.update(moved, new IssueChange("Lost", null, null, null)));
		assertRefused(notFound(moved), () -> one.comments(moved));
		assertRefused(notFound(moved), () -> one.attach(moved, file("a.txt", "a")));
	}

	private static ResKey notFound(int number) {
		return I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(JiraTestServer.PROJECT, number);
	}

	public void testPlaces() {
		TrackerProvider provider = provider();
		List<String> places = provider.places();
		assertEquals("Sorted.", places.stream().sorted().toList(), places);
		assertTrue(places.containsAll(List.of(JiraTestServer.NO_DONE_PROJECT, JiraTestServer.PROJECT,
			JiraTestServer.OTHER_PROJECT, JiraTestServer.SCREEN_PROJECT)));
		assertNull(provider.checkPlace(JiraTestServer.PROJECT));
		assertEquals(I18NConstants.ERROR_UNKNOWN_PLACE__PLACE_TRACKER_PLACES.getKey(),
			provider.checkPlace("NOPE").plain().getKey());

		IssueTracker unknown = provider.tracker("NOPE");
		ResKey noPlace = I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_server.url(), "NOPE");
		assertRefused(noPlace, () -> unknown.list(null, List.of(), 1, 10));
		assertRefused(noPlace, () -> unknown.search("text", null, 1, 10));
		assertRefused(noPlace, () -> unknown.create("Lost", "", List.of()));
		assertRefused(noPlace, () -> unknown.get(1));
	}

	public void testRefusals() {
		TrackerProvider expired = provider(_server.url(), JiraTestServer.USER_EMAIL, EXPIRED);
		ResKey rejected = I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(_server.url());
		assertRefused(rejected, expired::places);
		assertEquals(rejected, expired.checkPlace(JiraTestServer.PROJECT));
		assertRefused(rejected, () -> expired.tracker(JiraTestServer.PROJECT).list(null, List.of(), 1, 10));

		int number = tracker(JiraTestServer.PROJECT).create("Viewed", "", List.of()).number();
		IssueTracker viewer = viewer().tracker(JiraTestServer.PROJECT);
		assertEquals("Viewed", viewer.get(number).title());
		assertRefused(I18NConstants.ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM.fill(_server.url(),
			JiraTestServer.PROJECT, "You do not have the permission to comment on this issue."),
			() -> viewer.comment(number, "Refused"));
		assertRefused(I18NConstants.ERROR_TRACKER_FAILED__TRACKER_PROBLEM.fill(_server.url(),
			"HTTP 400: summary: You must specify a summary of the issue."),
			() -> tracker(JiraTestServer.PROJECT).create("", "", List.of()));

		_server.setCaptcha(true);
		try {
			assertRefused(rejected, () -> tracker(JiraTestServer.PROJECT).get(number));
			assertRefused(rejected, provider()::places);
		} finally {
			_server.setCaptcha(false);
		}
	}

	/** An issue that cannot be closed is not changed at all. */
	public void testTransitions() {
		IssueChange close = new IssueChange("Changed", null, null, IssueState.CLOSED);

		IssueTracker noDone = tracker(JiraTestServer.NO_DONE_PROJECT);
		int stuck = noDone.create("Never done", "", List.of()).number();
		assertRefused(com.top_logic.tracker.jira.I18NConstants.ERROR_NO_DONE_TRANSITION__ISSUE_STATUS_TRANSITIONS
			.fill(JiraTestServer.NO_DONE_PROJECT + "-" + stuck, "To Do", "Start Progress -> In Progress"),
			() -> noDone.update(stuck, close));
		assertEquals("Never done", noDone.get(stuck).title());

		IssueTracker screen = tracker(JiraTestServer.SCREEN_PROJECT);
		int asking = screen.create("Asks more", "", List.of()).number();
		assertRefused(com.top_logic.tracker.jira.I18NConstants.ERROR_TRANSITION_NEEDS_FIELDS__ISSUE_TRANSITION_FIELDS
			.fill(JiraTestServer.SCREEN_PROJECT + "-" + asking, "Resolve", JiraTestServer.SCREEN_FIELD),
			() -> screen.update(asking, close));
		assertEquals("Asks more", screen.get(asking).title());
	}

	public void testWrongEdition() throws Exception {
		boolean cloud = _server.edition() == JiraEdition.CLOUD;
		try (JiraTestServer other = new JiraTestServer(cloud ? JiraEdition.DATA_CENTER : JiraEdition.CLOUD)) {
			TrackerProvider wrong = provider(other.url(), JiraTestServer.USER_EMAIL, JiraTestServer.TOKEN);
			assertRefused(cloud ? com.top_logic.tracker.jira.I18NConstants.ERROR_NO_CLOUD_SITE__URL.fill(other.url())
				: com.top_logic.tracker.jira.I18NConstants.ERROR_CLOUD_SITE__URL.fill(other.url()), wrong::places);
		}
	}

	/**
	 * The tests of this class against a server of each edition.
	 */
	public static Test suite() {
		TestSuite suite = new TestSuite(TestJiraIssues.class.getName());
		for (JiraEdition edition : JiraEdition.values()) {
			TestSuite tests = new TestSuite(TestJiraIssues.class);
			tests.setName(TestJiraIssues.class.getName() + " " + edition.getExternalName());
			suite.addTest(new TestSetup(tests) {
				@Override
				protected void setUp() throws Exception {
					_server = new JiraTestServer(edition);
				}

				@Override
				protected void tearDown() throws Exception {
					_server.close();
					_server = null;
				}
			});
		}
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(suite, TrackerService.Module.INSTANCE));
	}

}
