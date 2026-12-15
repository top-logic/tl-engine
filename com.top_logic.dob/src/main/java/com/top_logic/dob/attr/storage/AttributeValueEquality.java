/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.dob.attr.storage;

import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import com.top_logic.basic.StringServices;
import com.top_logic.basic.col.equal.EqualityRedirect;
import com.top_logic.basic.col.equal.EqualitySpecification;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataSource;

/**
 * {@link EqualitySpecification} deciding whether two values of an attribute are the same, e.g. to
 * find out whether setting a value changes an object.
 *
 * <p>
 * A {@link BinaryData} is {@link BinaryData#equals(Object) equal} to every other one with the same
 * content. As value of an attribute, a file with another name or content type is another value.
 * Therefore, files are the same only if their name, content type, and content are the same. The name
 * and content type are compared in the form in which they are stored: a value read from the database
 * is the same as the value that was stored, even if it was stored without name or content type, or
 * if its name was longer than the column. The content is only read, if everything else is the same.
 * </p>
 *
 * <p>
 * A {@link List} containing files is compared element by element, a {@link Set} containing files
 * without regard to the order. All other values, also collections without files, are compared by
 * {@link Object#equals(Object)}.
 * </p>
 *
 * @see AttributeValueSet
 *
 * @author <a href="mailto:bhu@top-logic.com">Bernhard Haumacher</a>
 */
public final class AttributeValueEquality extends EqualitySpecification<Object> {

	/** Singleton {@link AttributeValueEquality} instance. */
	public static final AttributeValueEquality INSTANCE = new AttributeValueEquality();

	private AttributeValueEquality() {
		// Singleton constructor.
	}

	@Override
	protected boolean equalsInternal(Object left, Object right) {
		if (left instanceof BinaryDataSource leftFile && right instanceof BinaryDataSource rightFile) {
			return sameFile(leftFile, rightFile);
		}
		if (left instanceof List<?> leftList && right instanceof List<?> rightList) {
			if (containsFile(leftList) && containsFile(rightList)) {
				return sameElements(leftList, rightList);
			}
		} else if (left instanceof Set<?> leftSet && right instanceof Set<?> rightSet) {
			if (containsFile(leftSet) && containsFile(rightSet)) {
				return new AttributeValueSet<>(leftSet).equals(new AttributeValueSet<>(rightSet));
			}
		}
		return left.equals(right);
	}

	/**
	 * A key standing for the given value in a hash based collection or map that tells values apart
	 * by {@link AttributeValueEquality}.
	 *
	 * @return The value itself, if it neither is nor contains a file: such a value is compared by
	 *         {@link Object#equals(Object)} anyway.
	 */
	public static Object key(Object value) {
		return isFile(value) ? new EqualityRedirect<>(value, INSTANCE) : value;
	}

	/**
	 * Whether the given values contain a file, either themselves or in one of the collections they
	 * contain.
	 */
	static boolean containsFile(Collection<?> values) {
		for (Object value : values) {
			if (isFile(value)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isFile(Object value) {
		return value instanceof BinaryDataSource || value instanceof Collection<?> values && containsFile(values);
	}

	private static boolean sameFile(BinaryDataSource left, BinaryDataSource right) {
		if (!Objects.equals(name(left), name(right))) {
			return false;
		}
		if (!contentType(left).equals(contentType(right))) {
			return false;
		}
		long leftSize = left.getSize();
		long rightSize = right.getSize();
		if (leftSize >= 0 && rightSize >= 0 && leftSize != rightSize) {
			return false;
		}
		return left.toData().equals(right.toData());
	}

	private boolean sameElements(List<?> left, List<?> right) {
		if (left.size() != right.size()) {
			return false;
		}
		Iterator<?> others = right.iterator();
		for (Object element : left) {
			if (!others.hasNext() || !equals(element, others.next())) {
				return false;
			}
		}
		return !others.hasNext();
	}

	private static String name(BinaryDataSource file) {
		return BinaryColumnsStorage.storedName(file);
	}

	private static String contentType(BinaryDataSource file) {
		String contentType = BinaryColumnsStorage.storedContentType(file);
		return StringServices.isEmpty(contentType) ? BinaryDataSource.CONTENT_TYPE_OCTET_STREAM : contentType;
	}

	/**
	 * The hash code of a file does not depend on its content, so that computing it does not read the
	 * file.
	 */
	@Override
	protected int hashCodeInternal(Object value) {
		if (value instanceof BinaryDataSource file) {
			return Objects.hash(name(file), contentType(file));
		}
		if (value instanceof List<?> || value instanceof Set<?>) {
			int result = 0;
			for (Object element : (Collection<?>) value) {
				result += hashCode(element);
			}
			return result;
		}
		return value.hashCode();
	}

}
