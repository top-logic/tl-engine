/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.gitea;

import java.net.HttpURLConnection;
import java.net.ServerSocket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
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
import com.top_logic.tracker.gitea.GiteaProvider;
import com.top_logic.tracker.gitea.GiteaProviderType;

/**
 * Test of the issues of a repository on Gitea ({@link GiteaProvider}), against a Gitea in a Docker
 * container.
 */
@SuppressWarnings("javadoc")
public class TestGiteaIssues extends TrackerTestCase {

	private static final String READY = "ready";

	private static final String PROPOSED = "status:proposed";

	private static final List<IssueLabel> LABELS =
		List.of(new IssueLabel(READY, "0e8a16", "Can be started."), new IssueLabel(PROPOSED, "fbca04", ""));

	private static GiteaContainer _gitea;

	private String _token;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_token = _gitea.accessToken(GiteaContainer.ADMIN, GiteaContainer.SCOPES);
	}

	private TrackerProvider provider(String token) {
		return provider(GiteaProviderType.NAME, _gitea.url(), null, token);
	}

	private IssueTracker tracker(String repository) {
		return provider(_token).tracker(repository);
	}

	public void testLifecycle() throws Exception {
		String repository = _gitea.createRepository("lifecycle");
		IssueTracker tracker = tracker(repository);
		assertEquals(repository, tracker.name());
		assertEquals(_gitea.url() + repository, tracker.id());
		assertEquals(List.of(READY, PROPOSED), tracker.ensureLabels(LABELS));
		assertEquals("Created once.", List.of(), tracker.ensureLabels(LABELS));
		assertTrue(tracker.labels().containsAll(List.of(READY, PROPOSED)));

		Issue filed = tracker.create("Add a login", "Users log in.", List.of(PROPOSED));
		int first = filed.number();
		assertEquals("Add a login", filed.title());
		assertEquals("Users log in.", filed.body());
		assertEquals(List.of(PROPOSED), filed.labels());
		assertEquals(IssueState.OPEN, filed.state());
		assertEquals(GiteaContainer.ADMIN, filed.author());
		assertTrue(filed.webUrl(), filed.webUrl().endsWith(repository + "/issues/" + first));

		int second = tracker.create("Show a report", "", List.of(READY, PROPOSED)).number();
		int third = tracker.create("Export", "", List.of(READY)).number();
		assertEquals("Newest first.", List.of(third, second, first), numbers(tracker.list(null, List.of(), 1, 10)));
		assertEquals("Without descriptions.", "", tracker.list(null, List.of(), 1, 10).get(2).body());
		assertEquals("Issues with all the labels.", List.of(second),
			numbers(tracker.list(IssueState.OPEN, List.of(READY, PROPOSED), 1, 10)));
		assertEquals(List.of(second), numbers(tracker.list(IssueState.OPEN, List.of(), 2, 1)));

		assertEquals("Confirmed.", tracker.comment(first, "Confirmed.").body());
		List<IssueComment> comments = tracker.comments(first);
		assertEquals(1, comments.size());
		assertEquals("Confirmed.", comments.get(0).body());
		assertEquals(GiteaContainer.ADMIN, comments.get(0).author());

		Issue relabelled = tracker.update(first, new IssueChange(null, null, List.of(READY), null));
		assertEquals(List.of(READY), relabelled.labels());
		assertEquals("Unchanged.", "Users log in.", relabelled.body());
		Issue closed = tracker.update(first, new IssueChange(null, null, List.of(), IssueState.CLOSED));
		assertEquals(IssueState.CLOSED, closed.state());
		assertEquals(List.of(), closed.labels());
		assertEquals(List.of(third, second), numbers(tracker.list(IssueState.OPEN, List.of(), 1, 10)));
		assertEquals(List.of(first), numbers(tracker.list(IssueState.CLOSED, List.of(), 1, 10)));
		Issue reopened = tracker.update(first, new IssueChange("Add a login page", null, null, IssueState.OPEN));
		assertEquals(IssueState.OPEN, reopened.state());
		assertEquals("Add a login page", reopened.title());

		assertRefused(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(repository, third + 10),
			() -> tracker.get(third + 10));
		for (Runnable call : List.<Runnable> of(() -> tracker.list(null, List.of("other"), 1, 10),
			() -> tracker.create("x", "", List.of("other")))) {
			assertRefusedWith(I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN.getKey(), call);
		}
	}

	/** A pull request has a number like an issue, but is none. */
	public void testPullRequest() throws Exception {
		String repository = _gitea.createRepository("pulls");
		_gitea.api("POST", "repos/" + repository + "/contents/a.txt",
			"{\"content\": \"YQ==\", \"new_branch\": \"change\"}");
		_gitea.api("POST", "repos/" + repository + "/pulls",
			"{\"title\": \"Export\", \"head\": \"change\", \"base\": \"main\"}");
		IssueTracker tracker = tracker(repository);
		int issue = tracker.create("Export", "", List.of()).number();
		assertEquals(2, issue);
		assertEquals(List.of(issue), numbers(tracker.list(null, List.of(), 1, 10)));
		assertEquals(List.of(issue), numbers(tracker.search("Export", null, 1, 10)));
		ResKey none = I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(repository, 1);
		assertRefused(none, () -> tracker.get(1));
		assertRefused(none, () -> tracker.comment(1, "x"));
		assertRefused(none, () -> tracker.attach(1, file("a.txt", "a")));
	}

	public void testSearch() throws Exception {
		IssueTracker tracker = tracker(_gitea.createRepository("search"));
		int title = tracker.create("The Export fails", "Nothing happens.", List.of()).number();
		int body = tracker.create("Broken button", "Press it. The export stops.", List.of()).number();
		tracker.create("Login", "No password.", List.of());
		tracker(_gitea.createRepository("search-other")).create("Export", "", List.of());
		tracker.update(title, new IssueChange(null, null, null, IssueState.CLOSED));

		List<Issue> found = tracker.search("export", null, 1, 50);
		assertEquals(List.of(body, title), numbers(found));
		assertEquals("With descriptions.", "Press it. The export stops.", found.get(0).body());
		assertEquals(List.of(body), numbers(tracker.search(" export ", IssueState.OPEN, 1, 50)));
		assertEquals(List.of(title), numbers(tracker.search("export", IssueState.CLOSED, 1, 50)));
		assertEquals(List.of(title), numbers(tracker.search("export", null, 2, 1)));
		assertEquals(List.of(), tracker.search("export", null, 3, 1));
		assertEquals(List.of(), tracker.search("nowhere", null, 1, 50));
	}

	/** Special characters are part of the text, not of the request. */
	public void testSearchSpecialCharacters() throws Exception {
		IssueTracker tracker = tracker(_gitea.createRepository("special"));
		tracker.create("Something else", "", List.of());
		for (String text : List.of("a&b", "a&state=closed", "x=y#z", "say \"hi\"", "it's", "C:\\temp", "1+1",
			"\u00fcber", "a/b?c")) {
			int number = tracker.create("Text " + text, "", List.of()).number();
			assertEquals(text, List.of(number), numbers(tracker.search("Text " + text, IssueState.OPEN, 1, 50)));
		}
		assertEquals(List.of(), tracker.search("nowhere&q=Text", null, 1, 50));
	}

	public void testAttach() throws Exception {
		IssueTracker tracker = tracker(_gitea.createRepository("attach"));
		assertTrue(tracker.acceptsAttachments());
		int number = tracker.create("With files", "", List.of()).number();
		String name = "Log \u00fc & more.txt";
		IssueAttachment first = tracker.attach(number, file(name, "first"));
		IssueAttachment second = tracker.attach(number, file(name, "second"));
		assertEquals(name, first.name());
		assertEquals(name, second.name());
		assertEquals("first", content(first));
		assertEquals("second", content(second));
	}

	/** The name of a file is one name, whatever characters it has. */
	public void testAttachUnusualName() throws Exception {
		IssueTracker tracker = tracker(_gitea.createRepository("attach-name"));
		int number = tracker.create("Names", "", List.of()).number();

		assertEquals("a \"b\".txt", attached(tracker, number, "../../a \"b\".txt"));
		assertEquals("c.txt", attached(tracker, number, "C:\\temp\\c.txt"));
		assertEquals("d  X: e.txt", attached(tracker, number, "d\r\nX: e.txt"));
	}

	private static String attached(IssueTracker tracker, int number, String name) throws Exception {
		IssueAttachment attachment = tracker.attach(number, file(name, name));
		assertEquals(name, content(attachment));
		return attachment.name();
	}

	private static String content(IssueAttachment attachment) throws Exception {
		// The address the server knows itself by has the port of the container.
		String path = URI.create(attachment.webUrl()).getPath();
		HttpURLConnection connection =
			(HttpURLConnection) URI.create(_gitea.url() + path.substring(1)).toURL().openConnection();
		return new String(connection.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
	}

	/** A refused file is not attached, and the tracker tells why. */
	public void testAttachmentRefused() throws Exception {
		String repository = _gitea.createRepository("refused");
		IssueTracker tracker = tracker(repository);
		int number = tracker.create("With files", "", List.of()).number();
		assertAttachmentRefused(Reason.TOO_LARGE, tracker, number,
			file("large.txt", "x".repeat(GiteaContainer.MAX_ATTACHMENT * 1024 * 1024 + 1)));
		assertAttachmentRefused(Reason.FILE_REFUSED, tracker, number, file("program.exe", "x"));
		String reader = _gitea.accessToken(GiteaContainer.ADMIN, "read:issue,read:repository,read:user");
		assertAttachmentRefused(Reason.PERMISSION_DENIED, provider(reader).tracker(repository), number,
			file("log.txt", "x"));
		assertRefused(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(repository, 99),
			() -> tracker.attach(99, file("log.txt", "x")));
	}

	public void testPlaces() throws Exception {
		String repository = _gitea.createRepository("places");
		String withoutIssues = _gitea.createRepository("places-no-issues");
		_gitea.api("PATCH", "repos/" + withoutIssues, "{\"has_issues\": false}");
		TrackerProvider provider = provider(_token);
		List<String> places = provider.places();
		assertTrue(places.contains(repository));
		assertFalse(places.contains(withoutIssues));
		assertNull(provider.checkPlace(repository));

		for (String place : List.of(withoutIssues, GiteaContainer.ADMIN + "/no-such-repository")) {
			ResKey expected = I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_gitea.url(), place);
			assertEquals(expected, provider.checkPlace(place));
			IssueTracker tracker = provider.tracker(place);
			assertRefused(expected, () -> tracker.list(null, List.of(), 1, 10));
			assertRefused(expected, () -> tracker.search("x", null, 1, 10));
			assertRefused(expected, () -> tracker.create("x", "", List.of()));
		}
		assertRefused(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_gitea.url(), "app"),
			() -> provider.tracker("app"));

		String stranger = "stranger-" + UUID.randomUUID().toString().substring(0, 8);
		_gitea.createUser(stranger);
		TrackerProvider foreign = provider(_gitea.accessToken(stranger, GiteaContainer.SCOPES));
		assertEquals(List.of(), foreign.places());
		assertNull("Public, though not among the own ones.", foreign.checkPlace(repository));
	}

	public void testRefusals() throws Exception {
		String repository = _gitea.createRepository("refusals");
		TrackerProvider wrong = provider("0123456789012345678901234567890123456789");
		ResKey rejected = I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(_gitea.url());
		assertRefused(rejected, wrong::places);
		assertEquals(rejected, wrong.checkPlace(repository));
		assertRefused(rejected, () -> wrong.tracker(repository).create("x", "", List.of()));

		IssueTracker noScope =
			provider(_gitea.accessToken(GiteaContainer.ADMIN, "read:repository,read:user")).tracker(repository);
		for (Runnable call : List.<Runnable> of(() -> noScope.list(null, List.of(), 1, 10),
			() -> noScope.create("x", "", List.of()), () -> noScope.get(1))) {
			assertRefusedWith(I18NConstants.ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM.getKey(), call);
		}

		String closed;
		try (ServerSocket socket = new ServerSocket(0)) {
			closed = "http://127.0.0.1:" + socket.getLocalPort() + "/";
		}
		assertRefused(I18NConstants.ERROR_TRACKER_UNREACHABLE__TRACKER_PROBLEM.fill(closed,
			com.top_logic.basic.I18NConstants.REASON_NO_CONNECTION),
			provider(GiteaProviderType.NAME, closed, null, _token)::places);
	}

	public static Test suite() {
		return TrackerContainerSetup.suite(TestGiteaIssues.class, () -> _gitea = GiteaContainer.run(Map.of()));
	}

}
