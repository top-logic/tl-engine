/*
 * SPDX-FileCopyrightText: 2009 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.basic.io.binary;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

import com.top_logic.basic.config.annotation.Binding;
import com.top_logic.basic.config.json.JsonBinding;
import com.top_logic.basic.io.BinaryContent;
import com.top_logic.basic.io.StreamUtilities;

/**
 * Binary data whose content can be read multiple times through {@link #getStream()}.
 *
 * <p>
 * This is the preferred interface to implement when providing binary values: Based on
 * {@link #getStream()}, the interface provides {@link #deliverTo(OutputStream)} and
 * {@link #toData()} as efficient defaults, so a {@link BinaryData} can be consumed in both pull and
 * push style without conversion. Implementations should extend {@link AbstractBinaryData} to
 * conform to the {@link #equals(Object)} and {@link #hashCode()} contract.
 * </p>
 *
 * <p>
 * Implementations of {@link BinaryData} are immutable unless stated otherwise.
 * </p>
 *
 * @author     <a href="mailto:kbu@top-logic.com">kbu</a>
 */
@Binding(BinaryDataBinding.class)
@JsonBinding(BinaryDataJsonBinding.class)
public interface BinaryData extends BinaryDataSource, BinaryContent {

	/**
	 * The hash code of {@link BinaryData} is based on contents and name as follows:
	 * 
	 * <p>
	 * The hash code of the content is the hash code of the first 256 bytes of the
	 * {@link #getStream() stream contents}. It is multiplied by 31 and added to the
	 * {@link String#hashCode()} of the {@link AbstractBinaryData#normalizedName(String) name}. The
	 * content type does not count, since a content type guessed from the name may only be known
	 * later. The {@link #getSize() size} does not count either, since a file of unknown size (-1)
	 * is equal to a file with the same content and a known size.
	 * </p>
	 * 
	 * <p>
	 * The hash code of the first 256 bytes of the stream contents is built as
	 * follows:
	 * </p>
	 * 
	 * <p>
	 * The stream is read in 64 blocks of 4 bytes building <code>int</code>
	 * values using little-endian byte order. Those <code>int</code> values are
	 * combined using xor.
	 * </p>
	 * 
	 * @see AbstractBinaryData#hashCodeBinaryData(BinaryData)
	 */
	@Override
	public int hashCode();

	/**
	 * Equality of {@link BinaryData} is based upon name, content type and contents.
	 * 
	 * <p>
	 * A file with the same content but another name or content type is another file. A missing name
	 * (<code>null</code>, empty or {@link #NO_NAME}) and a missing content type (<code>null</code>,
	 * empty or {@link #CONTENT_TYPE_OCTET_STREAM}) are each the same.
	 * </p>
	 * 
	 * @param obj
	 *        The other object to compare with.
	 * @return Whether the other object is also instance of {@link BinaryData} and has the same name,
	 *         the same content type and the same contents as this instance.
	 *         
	 * @see AbstractBinaryData#equalsBinaryData(BinaryData, Object)
	 * @see AbstractBinaryData#equalsContent(BinaryData, BinaryData)
	 */
	@Override
	public boolean equals(Object obj);

	@Override
	default void deliverTo(OutputStream out) throws IOException {
		try (InputStream in = getStream()) {
			StreamUtilities.copyStreamContents(in, out);
		}
	}

	@Override
	default BinaryData toData() {
		return this;
	}

	/**
	 * Casts the given value to a {@link BinaryData}.
	 * 
	 * <p>
	 * Instead of a direct Java cast, this method is preferred because it considers upgrading
	 * {@link BinaryDataSource} to {@link BinaryData}.
	 * </p>
	 */
	public static BinaryData cast(Object value) {
		if (value == null) {
			return null;
		}
		return ((BinaryDataSource) value).toData();
	}
}
