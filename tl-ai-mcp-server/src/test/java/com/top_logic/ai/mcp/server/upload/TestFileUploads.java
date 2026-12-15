/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.ai.mcp.server.upload;

import java.util.List;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.ai.mcp.server.MCPServerService;
import com.top_logic.basic.config.ConfigurationException;
import com.top_logic.basic.config.PropertyDescriptor;
import com.top_logic.basic.config.TypedConfiguration;
import com.top_logic.basic.config.constraint.check.ConstraintChecker;
import com.top_logic.basic.config.constraint.check.ConstraintFailure;
import com.top_logic.basic.reflect.TypeIndex;

/**
 * Test of the parts of the file upload that need no database: the name of a file and the configured
 * times.
 */
public class TestFileUploads extends TestCase {

	/** Only the last part of a path names the file, whatever the operating system of the client. */
	public void testPathIsRemoved() {
		assertEquals("invoice.pdf", UploadFileName.of("invoice.pdf"));
		assertEquals("invoice.pdf", UploadFileName.of("/home/me/invoice.pdf"));
		assertEquals("invoice.pdf", UploadFileName.of("C:\\Users\\me\\invoice.pdf"));
		assertEquals("passwd", UploadFileName.of("../../etc/passwd"));
		assertEquals("My invoice (1).pdf", UploadFileName.of("  My invoice (1).pdf "));
	}

	/** Characters nobody sees do not get into a name. */
	public void testInvisibleCharactersAreRemoved() {
		assertEquals("ab.pdf", UploadFileName.of("a\r\n\u0000b.pdf"));
		assertEquals("exe.fdp", UploadFileName.of("\u202Eexe.fdp"));
		assertEquals("ab.txt", UploadFileName.of("a\uD800b.txt"));
		assertEquals("\uD83D\uDCC4.txt", UploadFileName.of("\uD83D\uDCC4.txt"));
	}

	/** What names no file is refused. */
	public void testNoName() {
		for (String name : new String[] { null, "", "  ", "/", "dir/", ".", "..", "a/..", "\r\n",
			"x".repeat(UploadFileName.MAX_LENGTH + 1) }) {
			assertNull(name, UploadFileName.of(name));
		}
		assertNotNull(UploadFileName.of("x".repeat(UploadFileName.MAX_LENGTH)));
	}

	/** A name cannot leave its argument in the command of the answer. */
	public void testShellQuoting() {
		assertEquals("'a b.pdf'", FileUploadTool.shellQuoted("a b.pdf"));
		assertEquals("'a'\\''; rm -rf $(x).pdf'", FileUploadTool.shellQuoted("a'; rm -rf $(x).pdf"));
	}

	/** The secret does not get into a log with the object that carries it. */
	public void testSecretIsNotPrinted() {
		FileUploads.Issued issued = new FileUploads.Issued(null, "tlup_secret");
		assertFalse(issued.toString().contains("secret"));
		assertEquals("/mcp-upload/tlup_secret", issued.path());
	}

	/** By default, an address is valid for 15 minutes and a file for an hour. */
	public void testDefaultTimes() throws ConfigurationException {
		MCPServerService.Config<?> config = config();
		assertEquals(15 * 60 * 1000, config.getUploadAddressValidity());
		assertEquals(60 * 60 * 1000, config.getUploadFileValidity());
		assertEquals(List.of(), failures(config));
	}

	/** A file must be valid for at least as long as its address, and an address for some time. */
	public void testInconsistentTimes() throws ConfigurationException {
		MCPServerService.Config<?> equal = config();
		set(equal, MCPServerService.Config.UPLOAD_FILE_VALIDITY, equal.getUploadAddressValidity());
		assertEquals(List.of(), failures(equal));

		MCPServerService.Config<?> shorter = config();
		set(shorter, MCPServerService.Config.UPLOAD_FILE_VALIDITY, shorter.getUploadAddressValidity() - 1);
		assertRefused(shorter);

		MCPServerService.Config<?> none = config();
		set(none, MCPServerService.Config.UPLOAD_ADDRESS_VALIDITY, 0);
		assertRefused(none);
	}

	private static MCPServerService.Config<?> config() {
		return TypedConfiguration.newConfigItem(MCPServerService.Config.class);
	}

	private static void set(MCPServerService.Config<?> config, String name, long value) {
		PropertyDescriptor property = config.descriptor().getProperty(name);
		config.update(property, Long.valueOf(value));
	}

	private static void assertRefused(MCPServerService.Config<?> config) throws ConfigurationException {
		assertFalse("Configuration error expected.", failures(config).isEmpty());
		for (ConstraintFailure failure : failures(config)) {
			assertFalse(failure.isWarning());
		}
	}

	private static List<ConstraintFailure> failures(MCPServerService.Config<?> config) throws ConfigurationException {
		ConstraintChecker checker = new ConstraintChecker();
		checker.check(config);
		return checker.getFailures();
	}

	/**
	 * Creates the test suite.
	 */
	public static Test suite() {
		return ServiceTestSetup.createSetup(TestFileUploads.class, TypeIndex.Module.INSTANCE);
	}

}
