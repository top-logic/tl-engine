/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.io.binary;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.TestCase;

import com.top_logic.basic.io.blob.BlobBinaryData;

/**
 * Test of {@link BinaryData#equals(Object)} and {@link BinaryData#hashCode()} as implemented by
 * {@link AbstractBinaryData}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestBinaryDataEquality extends TestCase {

	private static final byte[] CONTENT = { 1, 2, 3 };

	private static final String HASH = "0".repeat(64);

	public void testFiles() {
		BinaryData file = file(CONTENT, "text/plain", "a.txt");
		assertEqualFiles(file, file(CONTENT, "text/plain", "a.txt"));
		assertOtherFile(file, file(CONTENT, "text/plain", "b.txt"));
		assertOtherFile(file, file(CONTENT, "text/csv", "a.txt"));
		assertOtherFile(file, file(new byte[] { 1, 2, 4 }, "text/plain", "a.txt"));
		assertOtherFile(file, file(new byte[] { 1, 2 }, "text/plain", "a.txt"));
		assertFalse(file.equals(null));
		assertFalse(file.equals("a.txt"));
	}

	/** Implementations that are no {@link AbstractBinaryData} follow the same contract. */
	public void testInMemoryBinaryData() throws IOException {
		InMemoryBinaryData file = new InMemoryBinaryData("text/plain", "a.txt");
		try {
			file.write(CONTENT);
		} finally {
			file.close();
		}
		assertEqualFiles(file, file(CONTENT, "text/plain", "a.txt"));
		assertOtherFile(file, file(CONTENT, "text/plain", "b.txt"));
	}

	/** A missing name and a missing content type are the same in each of their forms. */
	public void testMissingNameAndContentType() {
		assertEqualFiles(file(CONTENT, "text/plain", null), file(CONTENT, "text/plain", BinaryData.NO_NAME));
		assertEqualFiles(file(CONTENT, "text/plain", ""), file(CONTENT, "text/plain", BinaryData.NO_NAME));
		assertEqualFiles(new Raw(CONTENT, "", "a"), new Raw(CONTENT, BinaryData.CONTENT_TYPE_OCTET_STREAM, "a"));
		assertEqualFiles(new Raw(CONTENT, null, "a"), new Raw(CONTENT, BinaryData.CONTENT_TYPE_OCTET_STREAM, "a"));
	}

	/** The content is only read, if name, content type and size are the same. */
	public void testContentIsReadLast() {
		BinaryData file = file(CONTENT, "text/plain", "a.txt");
		assertOtherFile(file, new Raw(null, "text/plain", "b.txt"));
		assertOtherFile(file, new Raw(null, "text/csv", "a.txt"));
		assertOtherFile(file, new Raw(new byte[4], "text/plain", "a.txt"));
	}

	/** Two blobs are compared by size and hash, but name and content type count, too. */
	public void testBlobs() {
		BlobBinaryData blob = blob(HASH, "text/plain", "a.txt");
		assertTrue(blob.equals(blob(HASH, "text/plain", "a.txt")));
		assertTrue(blob.equals(blob(HASH.toUpperCase(), "text/plain", "a.txt")));
		assertFalse(blob.equals(blob(HASH, "text/plain", "b.txt")));
		assertFalse(blob.equals(blob(HASH, "text/csv", "a.txt")));
		assertFalse(blob.equals(blob("1".repeat(64), "text/plain", "a.txt")));
		assertTrue(blob(HASH, "text/plain", null).equals(blob(HASH, "text/plain", BinaryData.NO_NAME)));

		assertTrue(AbstractBinaryData.equalsContent(blob, blob(HASH, "text/csv", "b.txt")));
		assertFalse(AbstractBinaryData.equalsContent(blob, blob("1".repeat(64), "text/plain", "a.txt")));
	}

	/** A set keeps files with equal content and another name or content type. */
	public void testSet() {
		BinaryData a = file(CONTENT, "text/plain", "a.txt");
		BinaryData copy = file(CONTENT, "text/plain", "a.txt");
		BinaryData renamed = file(CONTENT, "text/plain", "b.txt");
		BinaryData otherType = file(CONTENT, "text/csv", "a.txt");

		Set<BinaryData> set = new LinkedHashSet<>(List.of(renamed, a, otherType));
		assertEquals(3, set.size());
		assertFalse(set.add(copy));
		assertTrue(set.contains(copy));
		assertEquals(List.of(renamed, a, otherType), new ArrayList<>(set));

		assertTrue(set.remove(copy));
		assertEquals(List.of(renamed, otherType), new ArrayList<>(set));
	}

	private static void assertEqualFiles(BinaryData left, BinaryData right) {
		assertTrue(left.equals(right));
		assertTrue(right.equals(left));
		assertEquals(left.hashCode(), right.hashCode());
	}

	private static void assertOtherFile(BinaryData left, BinaryData right) {
		assertFalse(left.equals(right));
		assertFalse(right.equals(left));
	}

	private static BinaryData file(byte[] content, String contentType, String name) {
		return BinaryDataFactory.createBinaryData(content, contentType, name);
	}

	private static BlobBinaryData blob(String hash, String contentType, String name) {
		return new BlobBinaryData(null, "key", hash, 3, contentType, name);
	}

	/**
	 * File with the name and content type exactly as given, whose content must not be read, if it is
	 * not given.
	 */
	private static final class Raw extends AbstractBinaryData {

		private final byte[] _content;

		private final String _contentType;

		private final String _name;

		Raw(byte[] content, String contentType, String name) {
			_content = content;
			_contentType = contentType;
			_name = name;
		}

		@Override
		public long getSize() {
			return _content == null ? CONTENT.length : _content.length;
		}

		@Override
		public String getContentType() {
			return _contentType;
		}

		@Override
		public String getName() {
			return _name;
		}

		@Override
		public InputStream getStream() {
			if (_content == null) {
				throw new AssertionError("Content must not be read.");
			}
			return new ByteArrayInputStream(_content);
		}

	}

}
