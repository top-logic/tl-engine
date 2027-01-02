/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.doc.command;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import junit.framework.Test;
import junit.framework.TestSuite;

import test.com.top_logic.basic.BasicTestCase;
import test.com.top_logic.basic.BasicTestSetup;

/**
 * Test for the extraction of an archive by {@link ImportDocumentationAsZipCommand}.
 */
public class TestImportDocumentationArchive extends BasicTestCase {

	private File _root;

	private File _target;

	@Override
	protected void setUp() throws Exception {
		super.setUp();
		_root = createdCleanTestDir(getClass().getSimpleName());
		_target = new File(_root, "target");
		_target.mkdir();
	}

	/** An archive without entries for its folders is extracted. */
	public void testNoFolderEntries() throws IOException {
		extract("en/Chapter/index.html");
		assertEquals("content", Files.readString(_target.toPath().resolve("en/Chapter/index.html")));
	}

	/** Nothing is written outside of the target folder. */
	public void testEntryOutside() {
		try {
			extract("../outside.html");
			fail("The entry must be rejected.");
		} catch (IOException ex) {
			assertContains("../outside.html", ex.getMessage());
		}
		assertFalse(new File(_root, "outside.html").exists());
	}

	private void extract(String entry) throws IOException {
		ByteArrayOutputStream archive = new ByteArrayOutputStream();
		try (ZipOutputStream zip = new ZipOutputStream(archive)) {
			zip.putNextEntry(new ZipEntry(entry));
			zip.write("content".getBytes(StandardCharsets.UTF_8));
			zip.closeEntry();
		}
		ImportDocumentationAsZipCommand.unzipToFolder(new ByteArrayInputStream(archive.toByteArray()), _target);
	}

	public static Test suite() {
		return BasicTestSetup.createBasicTestSetup(new TestSuite(TestImportDocumentationArchive.class));
	}

}
