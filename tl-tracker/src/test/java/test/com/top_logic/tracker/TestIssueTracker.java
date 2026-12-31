/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.tracker;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.util.ResKey;
import com.top_logic.tracker.AttachmentException;
import com.top_logic.tracker.AttachmentException.Reason;
import com.top_logic.tracker.I18NConstants;
import com.top_logic.tracker.Issue;
import com.top_logic.tracker.IssueChange;
import com.top_logic.tracker.IssueLabel;
import com.top_logic.tracker.IssueState;
import com.top_logic.tracker.IssueTracker;
import com.top_logic.util.error.TopLogicException;

/**
 * Test of the contract of {@link IssueTracker} with the {@link InMemoryTracker}, which tests of
 * callers use in place of a server.
 */
@SuppressWarnings("javadoc")
public class TestIssueTracker extends TestCase {

	private static final String PLACE = "app";

	private final InMemoryTracker _tracker = new InMemoryTracker("https://tracker.test/", PLACE);

	public void testSearch() {
		int title = _tracker.create("Table loses its selection", "After sorting.", List.of()).number();
		int body = _tracker.create("Sorting", "The SELECTION is gone.", List.of()).number();
		_tracker.create("Slow export", "Takes minutes.", List.of());
		_tracker.update(title, new IssueChange(null, null, null, IssueState.CLOSED));

		assertEquals(List.of(body, title), numbers(_tracker.search("selection", null, 1, 10)));
		assertEquals(List.of(body), numbers(_tracker.search("selection", IssueState.OPEN, 1, 10)));
		assertEquals(List.of(title), numbers(_tracker.search("selection", IssueState.CLOSED, 1, 10)));
		assertEquals(List.of(), _tracker.search("printer", null, 1, 10));
		assertEquals("The SELECTION is gone.", _tracker.search("gone", null, 1, 10).get(0).body());

		assertEquals(List.of(body), numbers(_tracker.search("selection", null, 1, 1)));
		assertEquals(List.of(title), numbers(_tracker.search("selection", null, 2, 1)));
		assertEquals(List.of(), _tracker.search("selection", null, 3, 1));
	}

	public void testAttach() {
		int number = _tracker.create("Broken display", "", List.of()).number();
		assertTrue(_tracker.acceptsAttachments());
		assertEquals("screen.png", _tracker.attach(number, file("screen.png", "one")).name());
		String second = _tracker.attach(number, file("screen.png", "two")).name();
		assertEquals("The first file is kept.", Set.of("screen.png", second), _tracker.attachments(number).keySet());
	}

	/**
	 * A caller can tell a tracker without attachments from a refused file.
	 */
	public void testAttachmentRefused() {
		int number = _tracker.create("Broken display", "", List.of()).number();

		_tracker.setMaxAttachmentSize(3);
		assertRefused(Reason.TOO_LARGE, number, I18NConstants.ERROR_ATTACHMENT_TOO_LARGE__PLACE_FILE
			.fill(PLACE, "screen.png"));
		assertTrue("Another file may be accepted.", _tracker.acceptsAttachments());

		_tracker.setMayAttach(false);
		assertRefused(Reason.PERMISSION_DENIED, number, I18NConstants.ERROR_ATTACHMENT_PERMISSION_DENIED__PLACE_FILE
			.fill(PLACE, "screen.png"));

		_tracker.setAcceptsAttachments(false);
		assertFalse(_tracker.acceptsAttachments());
		assertRefused(Reason.NOT_SUPPORTED, number,
			I18NConstants.ERROR_ATTACHMENTS_NOT_SUPPORTED__PLACE.fill(PLACE));

		assertTrue(_tracker.attachments(number).isEmpty());
		assertEquals("The issue stays.", "Broken display", _tracker.get(number).title());
	}

	public void testAttachToMissingIssue() {
		try {
			_tracker.attach(1, file("screen.png", "content"));
			fail("There is no issue.");
		} catch (AttachmentException ex) {
			fail("The file is not the problem.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_ISSUE_NOT_FOUND__PLACE_NUMBER.fill(PLACE, 1), ex.getErrorKey());
		}
	}

	public void testLabels() {
		IssueLabel bug = new IssueLabel("bug", "ee0701", "Something is broken.");
		assertEquals(List.of("bug"), _tracker.ensureLabels(List.of(bug)));
		assertEquals(List.of(), _tracker.ensureLabels(List.of(bug)));
		assertEquals(List.of("other"), _tracker.unknownLabels(List.of("other", "bug", "other")));
		try {
			_tracker.create("Title", "", List.of("other"));
			fail("Unknown label.");
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_UNKNOWN_LABELS__LABELS_KNOWN.fill("other", "bug"), ex.getErrorKey());
		}
		assertEquals("Nothing was filed.", List.of(), _tracker.list(null, List.of(), 1, 10));
	}

	private void assertRefused(Reason reason, int number, ResKey message) {
		try {
			_tracker.attach(number, file("screen.png", "content"));
			fail("Not refused: " + reason);
		} catch (AttachmentException ex) {
			assertEquals(reason, ex.getReason());
			assertEquals(message, ex.getErrorKey());
		}
	}

	private static List<Integer> numbers(List<Issue> issues) {
		return issues.stream().map(Issue::number).toList();
	}

	private static BinaryData file(String name, String content) {
		return BinaryDataFactory.createBinaryData(content.getBytes(StandardCharsets.UTF_8), "image/png", name);
	}

}
