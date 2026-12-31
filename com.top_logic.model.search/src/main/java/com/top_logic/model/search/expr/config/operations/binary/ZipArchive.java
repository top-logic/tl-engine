/*
 * SPDX-FileCopyrightText: 2023 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.model.search.expr.config.operations.binary;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.Collection;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.apache.commons.io.output.CloseShieldOutputStream;

import com.top_logic.basic.Logger;
import com.top_logic.basic.io.binary.BinaryDataSource;

/**
 * ZIP archive that is built from its entries whenever its data is requested.
 */
final class ZipArchive implements BinaryDataSource {

	private static final String CONTENT_TYPE_ZIP = "application/zip";

	private final String _name;

	private final Collection<?> _entries;

	private final String _comment;

	private final boolean _compress;

	private final int _level;

	private final Charset _charset;

	/**
	 * Creates a {@link ZipArchive}.
	 *
	 * @param entries
	 *        The entries, each a {@link ZipEntrySource}, a {@link BinaryDataSource} or a collection of them.
	 * @param comment
	 *        The comment of the archive, may be <code>null</code>.
	 */
	ZipArchive(String name, Collection<?> entries, String comment, boolean compress, int level, Charset charset) {
		_name = name;
		_entries = entries;
		_comment = comment;
		_compress = compress;
		_level = level;
		_charset = charset;
	}

	@Override
	public String getName() {
		return _name;
	}

	@Override
	public long getSize() {
		return -1;
	}

	@Override
	public String getContentType() {
		return CONTENT_TYPE_ZIP;
	}

	@Override
	public void deliverTo(OutputStream out) throws IOException {
		try (ZipOutputStream zip = new ZipOutputStream(out, _charset)) {
			if (_comment != null) {
				zip.setComment(_comment);
			}
			zip.setMethod(_compress ? ZipOutputStream.DEFLATED : ZipOutputStream.STORED);
			zip.setLevel(_level);
			deliverEntries(zip, _entries);
		}
	}

	private static void deliverEntries(ZipOutputStream zip, Collection<?> entries) throws IOException {
		for (Object entry : entries) {
			deliverEntry(zip, entry);
		}
	}

	private static void deliverEntry(ZipOutputStream zip, Object entry) throws IOException {
		if (entry == null) {
			return;
		}
		if (entry instanceof BinaryDataSource contents) {
			deliver(zip, new ZipEntry(contents.getName()), contents);
		} else if (entry instanceof ZipEntrySource source) {
			source.deliverTo(zip);
		} else if (entry instanceof Collection<?> entries) {
			deliverEntries(zip, entries);
		} else {
			Logger.error("Cannot add a value of type " + entry.getClass().getName() + " to a ZIP archive.",
				ZipArchive.class);
		}
	}

	/**
	 * Writes a single entry with the given contents.
	 */
	static void deliver(ZipOutputStream zip, ZipEntry entry, BinaryDataSource contents) throws IOException {
		zip.putNextEntry(entry);
		try {
			contents.deliverTo(CloseShieldOutputStream.wrap(zip));
		} finally {
			zip.closeEntry();
		}
	}

}
