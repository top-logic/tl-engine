/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker.github;

import java.util.ArrayList;
import java.util.List;

import junit.framework.Test;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.tracker.TrackerTestCase;

import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueComment;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.tracker.TrackerProvider;
import com.top_logic.tracker.TrackerProviderType;
import com.top_logic.tracker.TrackerService;
import com.top_logic.tracker.github.GitHubProvider;
import com.top_logic.tracker.github.GitHubProviderType;

/**
 * Test of the issues of a repository on GitHub ({@link GitHubProvider}), against the
 * {@link GitHubTestServer}.
 */
@SuppressWarnings("javadoc")
public class TestGitHubIssues extends TrackerTestCase {

	private static final String ORG = "my-org";

	private static final String USER = "octo-user";

	private static final String READER = "octo-reader";

	private static final String TOKEN = "ghp_user_issues";

	private static final String TOKEN_NO_SCOPE = "ghp_public_only";

	private static final String TOKEN_FINE = "github_pat_issues";

	private static final String TOKEN_FINE_NO_ISSUES = "github_pat_no_issues";

	private static final String REPO = "tracked";

	private static final String PLACE = ORG + "/" + REPO;

	private static final String READY = "ready";

	private static final String BUG = "bug";

	private static final String PROPOSED = "status:proposed";

	private static final List<IssueLabel> LABELS = List.of(new IssueLabel(READY, "0e8a16", "Can be started."),
		new IssueLabel(BUG, "d73a4a", ""), new IssueLabel(PROPOSED, "fbca04", ""));

	private GitHubTestServer _server;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_server = new GitHubTestServer();
		_server.addClassicToken(TOKEN, USER, GitHubTestServer.SCOPE_REPO);
		_server.addClassicToken(TOKEN_NO_SCOPE, USER, "public_repo");
		_server.addFineGrainedToken(TOKEN_FINE, USER, GitHubTestServer.ISSUES);
		_server.addFineGrainedToken(TOKEN_FINE_NO_ISSUES, USER);
		_server.addRepository(ORG, REPO, USER, READER);
	}

	@Override
	protected void tearDown() throws Exception {
		_server.close();
		super.tearDown();
	}

	private TrackerProvider provider(String token) {
		return provider(GitHubProviderType.NAME, _server.url(), null, token);
	}

	private IssueTracker tracker() {
		return provider(TOKEN).tracker(PLACE);
	}

	public void testEnsureLabels() {
		IssueTracker tracker = tracker();
		assertEquals(PLACE, tracker.name());
		assertEquals(_server.url() + PLACE, tracker.id());
		assertEquals(List.of(), tracker.labels());

		List<String> names = List.of(READY, BUG, PROPOSED);
		assertEquals(names, tracker.ensureLabels(LABELS));
		assertEquals(names, tracker.labels());
		assertEquals("Created once.", List.of(), tracker.ensureLabels(LABELS));
		assertEquals(names, _server.labels(ORG, REPO));
	}

	public void testLifecycle() {
		IssueTracker tracker = tracker();
		tracker.ensureLabels(LABELS);

		Issue filed = tracker.create("Show the stock", "A table of the stock.", List.of(PROPOSED));
		assertEquals(1, filed.number());
		assertEquals("Show the stock", filed.title());
		assertEquals("A table of the stock.", filed.body());
		assertEquals(List.of(PROPOSED), filed.labels());
		assertEquals(IssueState.OPEN, filed.state());
		assertEquals(USER, filed.author());
		assertEquals(_server.url() + PLACE + "/issues/1", filed.webUrl());

		_server.addComment(ORG, REPO, 1, READER, "Also the minimum stock, please.");
		assertEquals(USER, tracker.comment(1, "Planned with the minimum.").author());
		List<IssueComment> comments = tracker.comments(1);
		assertEquals(List.of("Also the minimum stock, please.", "Planned with the minimum."),
			comments.stream().map(IssueComment::body).toList());
		assertEquals(READER, comments.get(0).author());

		Issue ready = tracker.update(1, new IssueChange(null, null, List.of(READY), null));
		assertEquals(List.of(READY), ready.labels());
		assertEquals("The description is kept.", "A table of the stock.", ready.body());
		Issue renamed = tracker.update(1, new IssueChange("Show the stock and its minimum", "Both.", null, null));
		assertEquals("Show the stock and its minimum", renamed.title());
		assertEquals("Both.", renamed.body());
		assertEquals("The labels are kept.", List.of(READY), renamed.labels());
		Issue closed = tracker.update(1, new IssueChange(null, null, List.of(), IssueState.CLOSED));
		assertEquals(IssueState.CLOSED, closed.state());
		assertEquals(List.of(), closed.labels());

		_server.clearRequests();
		ResKey unknown =
			I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN.fill("wish", String.join(", ", tracker.labels()));
		assertRefused(unknown, () -> tracker.create("A wish", "", List.of("wish")));
		assertRefused(unknown, () -> tracker.update(1, new IssueChange(null, null, List.of("wish"), null)));
		assertFalse("Nothing changed.", _server.requests().stream().anyMatch(r -> !"GET".equals(r.method())));
	}

	/** GitHub lists pull requests among the issues. */
	public void testListAndPaging() {
		IssueTracker tracker = tracker();
		tracker.ensureLabels(LABELS);
		List<Integer> ready = new ArrayList<>();
		for (int index = 0; index < 7; index++) {
			ready.add(tracker.create("Ready " + index, "Body " + index, List.of(READY, BUG)).number());
			tracker.create("Proposed " + index, "", List.of(PROPOSED));
		}
		int pull = _server.addIssue(ORG, REPO, READER, "A pull request", true, READY, BUG);
		tracker.update(ready.get(0), new IssueChange(null, null, null, IssueState.CLOSED));

		List<Issue> first = tracker.list(IssueState.OPEN, List.of(READY, BUG), 1, 4);
		assertEquals("The pull request is no issue; newest first.",
			List.of(ready.get(6), ready.get(5), ready.get(4)), numbers(first));
		assertEquals("", first.get(0).body());
		assertEquals(List.of(ready.get(3), ready.get(2), ready.get(1)),
			numbers(tracker.list(IssueState.OPEN, List.of(READY, BUG), 2, 4)));
		assertEquals(List.of(), tracker.list(IssueState.OPEN, List.of(READY), 3, 4));
		assertEquals(List.of(ready.get(0)), numbers(tracker.list(IssueState.CLOSED, List.of(), 1, 50)));
		assertEquals("All but the pull request.", 14, tracker.list(null, List.of(), 1, 50).size());

		assertRefused(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(PLACE, pull), () -> tracker.get(pull));
		assertRefused(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(PLACE, 99),
			() -> tracker.comment(99, "Nobody reads this."));

		for (int index = 0; index < 130; index++) {
			_server.addComment(ORG, REPO, ready.get(1), READER, "Comment " + index);
		}
		List<IssueComment> comments = tracker.comments(ready.get(1));
		assertEquals("Read across pages.", 130, comments.size());
		assertEquals("Comment 129", comments.get(129).body());
	}

	public void testUpdateSendsOnlyChanges() {
		IssueTracker tracker = tracker();
		tracker.ensureLabels(LABELS);
		tracker.create("Keep the labels", "", List.of(READY));
		_server.clearRequests();
		tracker.update(1, new IssueChange(null, null, null, IssueState.CLOSED));
		assertEquals("{\"state\":\"closed\"}", _server.requests().stream()
			.filter(r -> "PATCH".equals(r.method())).findFirst().orElseThrow().body());
		assertEquals(READY, _server.issue(ORG, REPO, 1).path("labels").get(0).path("name").asText());
		assertTrue("Every request names the version of the API.",
			_server.requests().stream().allMatch(r -> "2022-11-28".equals(r.apiVersion())));
	}

	public void testSearch() {
		IssueTracker tracker = tracker();
		tracker.ensureLabels(LABELS);
		_server.addRepository(ORG, "other", USER);
		int title = tracker.create("The Export fails", "Nothing happens.", List.of(READY)).number();
		int body = tracker.create("Broken button", "Press it. The export stops.", List.of()).number();
		tracker.create("Login", "No password.", List.of());
		_server.addIssue(ORG, REPO, READER, "Export", true);
		provider(TOKEN).tracker(ORG + "/other").create("Export", "", List.of());
		tracker.update(title, new IssueChange(null, null, null, IssueState.CLOSED));

		List<Issue> found = tracker.search("export", null, 1, 50);
		assertEquals(List.of(body, title), numbers(found));
		assertEquals("With descriptions.", "Press it. The export stops.", found.get(0).body());
		assertEquals(List.of(READY), found.get(1).labels());
		assertEquals(IssueState.CLOSED, found.get(1).state());
		assertEquals(List.of(body), numbers(tracker.search(" export ", IssueState.OPEN, 1, 50)));
		assertEquals(List.of(title), numbers(tracker.search("export", IssueState.CLOSED, 1, 50)));
		assertEquals(List.of(title), numbers(tracker.search("export", null, 2, 1)));
		assertEquals(List.of(), tracker.search("nowhere", null, 1, 50));
		assertEquals("GitHub answers the first 1000 hits only.", List.of(), tracker.search("export", null, 21, 50));
	}

	/** Characters with a meaning in a query of GitHub do not change it. */
	public void testSearchSpecialCharacters() {
		IssueTracker tracker = tracker();
		tracker.create("Something else", "", List.of());
		for (String text : List.of("a&b", "is:pr repo:my-org/other", "NOT x", "x OR y", "-minus", "say \"hi there\" now",
			"C:\\temp", "\u00fcber", "#7 @user", "(a)")) {
			int number = tracker.create("Text " + text, "", List.of()).number();
			assertEquals(text, List.of(number), numbers(tracker.search("Text " + text, IssueState.OPEN, 1, 50)));
		}
		_server.clearRequests();
		assertEquals("Nothing to search for.", List.of(), tracker.search("\" \\ ?", null, 1, 50));
		assertEquals(List.of(), _server.requests());
	}

	/** GitHub refuses a longer text; the start of it is searched for. */
	public void testSearchLongText() {
		IssueTracker tracker = tracker();
		String text = "word ".repeat(100);
		int number = tracker.create("Long", text, List.of()).number();
		assertEquals(List.of(number), numbers(tracker.search(text, null, 1, 50)));
	}

	public void testNoAttachments() {
		IssueTracker tracker = tracker();
		int number = tracker.create("With files", "", List.of()).number();
		assertFalse(tracker.acceptsAttachments());
		_server.clearRequests();
		AttachmentException error =
			assertAttachmentRefused(Reason.NOT_SUPPORTED, tracker, number, file("log.txt", "x"));
		assertEquals(I18NConstants.ERROR_ATTACHMENTS_NOT_SUPPORTED__PLACE.fill(PLACE), error.getErrorKey());
		assertEquals("Nothing sent.", List.of(), _server.requests());
	}

	public void testPlaces() {
		_server.addRepository(ORG, "without-issues", USER);
		_server.setIssuesEnabled(ORG, "without-issues", false);
		_server.addRepository(ORG, "foreign", READER);
		_server.addRepository(USER, "own");
		TrackerProvider provider = provider(TOKEN);
		assertEquals(List.of(PLACE, USER + "/own"), provider.places());
		assertNull(provider.checkPlace(PLACE));

		for (String place : List.of(ORG + "/without-issues", ORG + "/foreign", ORG + "/missing")) {
			ResKey expected = I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_server.url(), place);
			assertEquals(expected, provider.checkPlace(place));
			IssueTracker tracker = provider.tracker(place);
			assertRefused(expected, tracker::labels);
			assertRefused(expected, () -> tracker.list(IssueState.OPEN, List.of(), 1, 10));
			assertRefused(expected, () -> tracker.search("x", null, 1, 10));
			assertRefused(expected, () -> tracker.create("x", "", List.of()));
		}
		assertRefused(I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_server.url(), "tracked"),
			() -> provider.tracker("tracked"));
	}

	public void testRefusals() {
		TrackerProvider wrong = provider("ghp_unknown_token");
		ResKey rejected = I18NConstants.ERROR_AUTHENTICATION_FAILED__TRACKER.fill(_server.url());
		assertRefused(rejected, wrong::places);
		assertEquals(rejected, wrong.checkPlace(PLACE));

		assertEquals(1, provider(TOKEN_FINE).tracker(PLACE).create("Allowed", "", List.of()).number());
		assertRefused(
			I18NConstants.ERROR_PERMISSION_DENIED__TRACKER_PLACE_PROBLEM.fill(_server.url(), PLACE,
				"Resource not accessible by personal access token"),
			() -> provider(TOKEN_FINE_NO_ISSUES).tracker(PLACE).create("Refused", "", List.of()));
		assertRefused(
			I18NConstants.ERROR_NO_PLACE__TRACKER_PLACE.fill(_server.url(), PLACE),
			() -> provider(TOKEN_NO_SCOPE).tracker(PLACE).create("Refused", "", List.of()));

		_server.setRateLimited(true);
		assertRefused(I18NConstants.ERROR_TRACKER_FAILED__TRACKER_PROBLEM.fill(_server.url(),
			"HTTP 403: API rate limit exceeded"), () -> tracker().get(1));
	}

	/** github.com is known by several addresses. */
	public void testUrls() {
		TrackerProviderType type = TrackerService.getInstance().getProviderType(GitHubProviderType.NAME);
		assertEquals("https://github.com/", type.defaultUrl());
		for (String url : List.of("https://github.com", "https://www.github.com/", "https://api.github.com",
			"http://GitHub.com")) {
			assertEquals(url, "https://github.com/", provider(GitHubProviderType.NAME, url, null, TOKEN).url());
		}
		assertEquals("https://ghe.example.com/",
			provider(GitHubProviderType.NAME, "https://ghe.example.com", null, TOKEN).url());
	}

	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestGitHubIssues.class, TrackerService.Module.INSTANCE));
	}

}
