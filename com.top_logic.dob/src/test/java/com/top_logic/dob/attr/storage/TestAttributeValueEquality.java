/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dob.attr.storage;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;
import test.com.top_logic.dob.DOBTestSetup;

import com.top_logic.basic.io.binary.AbstractBinaryData;
import com.top_logic.basic.CollectionUtil;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.sched.SchedulerService;
import com.top_logic.basic.thread.ThreadContextManager;
import com.top_logic.dob.attr.AbstractBinaryAttribute;

/**
 * Test of {@link AttributeValueEquality} and {@link AttributeValueSet}.
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
@SuppressWarnings("javadoc")
public class TestAttributeValueEquality extends TestCase {

	private static final byte[] CONTENT = { 1, 2, 3 };

	public void testFiles() {
		BinaryData file = file(CONTENT, "text/plain", "a.txt");
		assertSameValue(file, file(CONTENT, "text/plain", "a.txt"));
		assertOtherValue(file, file(CONTENT, "text/plain", "b.txt"));
		assertOtherValue(file, file(CONTENT, "text/csv", "a.txt"));
		assertOtherValue(file, file(new byte[] { 1, 2, 4 }, "text/plain", "a.txt"));
		assertOtherValue(file, file(new byte[] { 1, 2 }, "text/plain", "a.txt"));
		assertOtherValue(file, null);
		assertOtherValue(file, "a.txt");
	}

	public void testStoredForm() {
		assertSameValue(file(CONTENT, "text/plain", null), file(CONTENT, "text/plain", BinaryData.NO_NAME));
		assertSameValue(file(CONTENT, "text/plain", ""), file(CONTENT, "text/plain", BinaryData.NO_NAME));
		assertSameValue(file(CONTENT, null, "a"), file(CONTENT, BinaryData.CONTENT_TYPE_OCTET_STREAM, "a"));

		String name = "n".repeat(AbstractBinaryAttribute.NAME_COLUMN_SIZE);
		assertSameValue(file(CONTENT, "text/plain", name + "x"), file(CONTENT, "text/plain", name));
		assertOtherValue(file(CONTENT, "text/plain", name.substring(1)), file(CONTENT, "text/plain", name));
	}

	/** The content is only read, if name, content type and size are the same. */
	public void testContentIsReadLast() {
		BinaryData file = file(CONTENT, "text/plain", "a.txt");
		assertOtherValue(file, new Unreadable(3, "text/plain", "b.txt"));
		assertOtherValue(file, new Unreadable(3, "text/csv", "a.txt"));
		assertOtherValue(file, new Unreadable(4, "text/plain", "a.txt"));
		assertOtherValue(file, new Unreadable(0, "text/plain", "a.txt"));

		AttributeValueEquality.INSTANCE.hashCode(new Unreadable(3, "text/plain", "a.txt"));
	}

	public void testUnknownSize() {
		BinaryData file = file(CONTENT, "text/plain", "a.txt");
		assertSameValue(file, new Source(CONTENT));
		assertOtherValue(file, new Source(new byte[] { 1, 2, 3, 4 }));
	}

	public void testOtherValues() {
		assertTrue(AttributeValueEquality.INSTANCE.equals(null, null));
		assertSameValue("a", new String("a"));
		assertOtherValue("a", "b");
		assertOtherValue("", null);
	}

	public void testCollections() {
		BinaryData a = file(CONTENT, "text/plain", "a.txt");
		BinaryData copy = file(CONTENT, "text/plain", "a.txt");
		BinaryData renamed = file(CONTENT, "text/plain", "b.txt");

		assertSameValue(List.of(a, renamed), Arrays.asList(copy, renamed));
		assertOtherValue(List.of(a, renamed), List.of(renamed, a));
		assertOtherValue(List.of(a), List.of(renamed));
		assertOtherValue(List.of(a), List.of(a, a));
		assertSameValue(Collections.singleton(a), Collections.singleton(copy));
		assertOtherValue(Collections.singleton(a), Collections.singleton(renamed));
		assertOtherValue(Collections.singleton(a), List.of(a));
	}

	/** Collections without files are compared as they compare themselves. */
	public void testCollectionsWithoutFiles() {
		List<Object> identity = new ArrayList<>(List.of("a")) {
			@Override
			public boolean equals(Object other) {
				return other == this;
			}

			@Override
			public int hashCode() {
				return System.identityHashCode(this);
			}
		};
		assertSameValue(identity, identity);
		assertFalse(AttributeValueEquality.INSTANCE.equals(identity, List.of("a")));
		assertSameValue(Set.of("a", "b"), new LinkedHashSet<>(List.of("b", "a")));
		assertOtherValue(List.of("a", "b"), List.of("b", "a"));
		assertOtherValue(List.of("a"), Set.of("a"));
		assertOtherValue(List.of(), null);
	}

	/** The copy tells files apart, also the ones in nested collections. */
	public void testCopyOf() {
		BinaryData a = file(CONTENT, "text/plain", "a.txt");
		BinaryData b = file(CONTENT, "text/plain", "b.txt");

		assertEquals(LinkedHashSet.class, AttributeValueSet.copyOf(List.of("b", "a", "b")).getClass());
		assertEquals(List.of("b", "a"), new ArrayList<>(AttributeValueSet.copyOf(List.of("b", "a", "b"))));
		assertEquals(Set.of(), AttributeValueSet.copyOf(List.of()));

		List<Object> files = new ArrayList<>(AttributeValueSet.copyOf(List.of(b, "x", a, b)));
		assertEquals(3, files.size());
		assertSame(b, files.get(0));
		assertSame(a, files.get(2));
		assertEquals(2, AttributeValueSet.copyOf(List.of(List.of(a), List.of(b), List.of(a))).size());
	}

	/** A set tells files apart that are added after other values. */
	public void testMixedSet() {
		BinaryData a = file(CONTENT, "text/plain", "a.txt");
		BinaryData b = file(CONTENT, "text/plain", "b.txt");
		Set<Object> set = new AttributeValueSet<>();
		assertTrue(set.add("x"));
		assertTrue(set.add(null));
		assertFalse(set.add(null));
		assertTrue(set.add(a));
		assertTrue(set.add(b));
		assertFalse(set.add(file(CONTENT, "text/plain", "a.txt")));
		assertFalse(set.add("x"));
		assertTrue(set.contains("x"));
		assertFalse(set.contains(file(CONTENT, "text/plain", "c.txt")));
		assertEquals(Arrays.asList("x", null, a, b), new ArrayList<>(set));
		assertTrue(set.remove(a));
		assertEquals(3, set.size());
	}

	/** Union and intersection of collections without files are the ones of {@link CollectionUtil}. */
	public void testSetOperations() {
		BinaryData a = file(CONTENT, "text/plain", "a.txt");
		BinaryData b = file(CONTENT, "text/plain", "b.txt");

		assertEquals(2, AttributeValueSet.union(List.of(a), List.of(b, a)).size());
		assertEquals(2, AttributeValueSet.union(List.of("x"), List.of(b)).size());
		assertEquals(HashSet.class, AttributeValueSet.union(List.of("x"), List.of("y")).getClass());

		assertEquals(0, AttributeValueSet.intersection(List.of(a), List.of(b)).size());
		assertEquals(1, AttributeValueSet.intersection(List.of(a, b, a), List.of("x", a)).size());
		assertEquals(Set.of("x"), AttributeValueSet.intersection(List.of("x", a), List.of("x", "y")));
	}

	public void testSet() {
		BinaryData a = file(CONTENT, "text/plain", "a.txt");
		BinaryData copy = file(CONTENT, "text/plain", "a.txt");
		BinaryData renamed = file(CONTENT, "text/plain", "b.txt");

		Set<Object> set = new AttributeValueSet<>(List.of(renamed, a));
		assertEquals(2, set.size());
		assertFalse(set.add(copy));
		assertTrue(set.contains(copy));
		assertEquals("b.txt", ((BinaryData) set.iterator().next()).getName());
		assertSameValue(set, new AttributeValueSet<>(List.of(copy, renamed)));

		assertTrue(set.remove(copy));
		assertEquals(1, set.size());
		assertTrue(set.contains(renamed));
		assertFalse(set.contains(a));
	}

	private static void assertSameValue(Object left, Object right) {
		assertTrue(AttributeValueEquality.INSTANCE.equals(left, right));
		assertTrue(AttributeValueEquality.INSTANCE.equals(right, left));
		assertEquals(AttributeValueEquality.INSTANCE.hashCode(left), AttributeValueEquality.INSTANCE.hashCode(right));
	}

	private static void assertOtherValue(Object left, Object right) {
		assertFalse(AttributeValueEquality.INSTANCE.equals(left, right));
		assertFalse(AttributeValueEquality.INSTANCE.equals(right, left));
	}

	private static BinaryData file(byte[] content, String contentType, String name) {
		return BinaryDataFactory.createBinaryData(content, contentType, name);
	}

	/** File whose content must not be read. */
	private static final class Unreadable extends AbstractBinaryData {

		private final long _size;

		private final String _contentType;

		private final String _name;

		Unreadable(long size, String contentType, String name) {
			_size = size;
			_contentType = contentType;
			_name = name;
		}

		@Override
		public long getSize() {
			return _size;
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
			throw new AssertionError("Content must not be read.");
		}

	}

	/** {@link BinaryDataSource} that is no {@link BinaryData} and does not know its size. */
	private static final class Source implements BinaryDataSource {

		private final byte[] _content;

		Source(byte[] content) {
			_content = content;
		}

		@Override
		public long getSize() {
			return -1;
		}

		@Override
		public String getContentType() {
			return "text/plain";
		}

		@Override
		public String getName() {
			return "a.txt";
		}

		@Override
		public void deliverTo(OutputStream out) throws IOException {
			new ByteArrayInputStream(_content).transferTo(out);
		}

	}

	/**
	 * The test suite.
	 */
	public static Test suite() {
		// Reading the content of a plain BinaryDataSource needs a thread.
		return DOBTestSetup.createDOBTestSetup(ServiceTestSetup.createSetup(TestAttributeValueEquality.class,
			SchedulerService.Module.INSTANCE, ThreadContextManager.Module.INSTANCE));
	}

}
