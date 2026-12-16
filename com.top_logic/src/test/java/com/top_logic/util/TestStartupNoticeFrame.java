/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.util;

import java.util.ArrayList;
import java.util.List;

import junit.framework.TestCase;

/**
 * Test of {@link AbstractStartStopListener#frameStartupNotice(String)}.
 */
public class TestStartupNoticeFrame extends TestCase {

	private static final String NOTICE = "Notice to frame: some value";

	/**
	 * The block consists of an empty line, the frame and another empty line.
	 */
	public void testEmptyLinesAroundFrame() {
		List<String> lines = lines(AbstractStartStopListener.frameStartupNotice(NOTICE));

		assertEquals("Unexpected number of lines: " + lines, 7, lines.size());
		assertEquals("Block does not start with an empty line.", "", lines.get(0));
		assertEquals("Block does not end with an empty line.", "", lines.get(lines.size() - 1));
	}

	/**
	 * The notice is contained completely in exactly one line of the block.
	 */
	public void testNoticeInSingleLine() {
		List<String> lines = lines(AbstractStartStopListener.frameStartupNotice(NOTICE));

		int noticeLines = 0;
		for (String line : lines) {
			if (line.contains(NOTICE)) {
				noticeLines++;
			}
		}
		assertEquals("Notice expected in exactly one line: " + lines, 1, noticeLines);
		assertTrue("Notice expected in the middle of the frame: " + lines, lines.get(3).contains(NOTICE));
	}

	/**
	 * All lines of the frame have the same length, the first and the last one consist of the frame
	 * character only, and each line starts and ends with it.
	 */
	public void testFrameLinesOfEqualLength() {
		checkFrame(NOTICE);
		checkFrame("x");
		checkFrame("");
	}

	private void checkFrame(String notice) {
		List<String> lines = lines(AbstractStartStopListener.frameStartupNotice(notice));
		List<String> frame = lines.subList(1, lines.size() - 1);

		int width = frame.get(0).length();
		assertTrue("Frame not wider than the notice.", width > notice.length());
		for (String line : frame) {
			assertEquals("Frame line of different length: '" + line + "'", width, line.length());
			assertEquals("Frame line does not start with the frame character: '" + line + "'",
				AbstractStartStopListener.FRAME_CHAR, line.charAt(0));
			assertEquals("Frame line does not end with the frame character: '" + line + "'",
				AbstractStartStopListener.FRAME_CHAR, line.charAt(width - 1));
		}

		String border = String.valueOf(AbstractStartStopListener.FRAME_CHAR).repeat(width);
		assertEquals("Unexpected top border.", border, frame.get(0));
		assertEquals("Unexpected bottom border.", border, frame.get(frame.size() - 1));
	}

	/**
	 * Splits the given block into its lines, keeping empty lines at both ends.
	 */
	private static List<String> lines(String block) {
		List<String> result = new ArrayList<>();
		int start = 0;
		while (true) {
			int end = block.indexOf(AbstractStartStopListener.LINE_SEPARATOR, start);
			if (end < 0) {
				result.add(block.substring(start));
				return result;
			}
			result.add(block.substring(start, end));
			start = end + 1;
		}
	}

}
