/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.layout.react.control.upload;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.basic.util.ResKey;
import com.top_logic.basic.util.ResourcesModule;
import com.top_logic.layout.react.control.upload.UploadSupport;

/**
 * Tests the upload size limit an application configures, the size the user is told about, and the
 * check of an uploaded file against the accepted types.
 */
public class TestUploadSupport extends TestCase {

	/** Without an application-specific setting, uploads are limited to 50 MB. */
	public void testTheDefaultLimitIs50MB() {
		assertEquals(50L * 1024 * 1024, UploadSupport.maxUploadSize());
	}

	/** The limit is reported in the unit the user thinks in, not as a byte count. */
	public void testTheLimitIsNamedInAReadableUnit() {
		assertEquals("50 MB", UploadSupport.sizeLabel(50L * 1024 * 1024));
	}

	/** A limit below a kilobyte is named in bytes. */
	public void testASmallLimitIsNamedInBytes() {
		assertEquals("512 B", UploadSupport.sizeLabel(512));
	}

	/** A field without a limit of its own accepts files up to the application-wide limit. */
	public void testNoFieldLimitTakesTheGlobalLimit() {
		assertEquals(1000, UploadSupport.effectiveMaxUploadSize(0, 1000));
		assertEquals(1000, UploadSupport.effectiveMaxUploadSize(-1, 1000));
		assertEquals(UploadSupport.maxUploadSize(), UploadSupport.effectiveMaxUploadSize(0));
	}

	/** Without an application-wide limit, the limit of the field applies. */
	public void testNoGlobalLimitTakesTheFieldLimit() {
		assertEquals(500, UploadSupport.effectiveMaxUploadSize(500, 0));
		assertEquals(500, UploadSupport.effectiveMaxUploadSize(500, -1));
	}

	/** Where both limits are set, the smaller one applies. */
	public void testBothLimitsTakeTheSmallerOne() {
		assertEquals(500, UploadSupport.effectiveMaxUploadSize(500, 1000));
		assertEquals(1000, UploadSupport.effectiveMaxUploadSize(2000, 1000));
		assertEquals(1024, UploadSupport.effectiveMaxUploadSize(1024));
	}

	/** Without any limit, files of every size are accepted. */
	public void testNoLimitAtAll() {
		assertEquals(0, UploadSupport.effectiveMaxUploadSize(0, 0));
	}

	/** Without a restriction, every file is accepted. */
	public void testNoRestrictionAcceptsEveryFile() {
		for (String accept : new String[] { null, "", "  ", ",", "*", "*.*", "*/*", ".pdf, *" }) {
			assertNull("Accepted by '" + accept + "'.", UploadSupport.checkAccepted(accept, file("foo.xyz")));
		}
	}

	/** The entries of the list may be surrounded by white space. */
	public void testAcceptedTypesList() {
		String accept = " image/* , .pdf,,*.xml ";
		assertNull(UploadSupport.checkAccepted(accept, file("foo.png")));
		assertNull(UploadSupport.checkAccepted(accept, file("foo.PDF")));
		assertNull(UploadSupport.checkAccepted(accept, file("foo.xml")));
		assertNotNull(UploadSupport.checkAccepted(accept, file("foo.zip")));
		assertEquals("image/*,.pdf,.xml", UploadSupport.acceptAttribute(accept));
	}

	/** The refusal names the file and the accepted types in their order. */
	public void testRefusalNamesFileAndTypes() {
		ResKey refusal = UploadSupport.checkAccepted(".xyz, .abc", file("foo.zip"));
		assertEquals(com.top_logic.layout.form.values.edit.editor.I18NConstants.ILLEGAL_FILE_TYPE__FILENAME__ALLOWED_TYPES
			.fill("foo.zip", "XYZ, ABC"), refusal);
	}

	private static BinaryData file(String name) {
		return BinaryDataFactory.createBinaryData(new byte[0], BinaryData.CONTENT_TYPE_OCTET_STREAM, name);
	}

	/**
	 * The test suite, started with the resource bundles the number format of a size label needs, and
	 * the MIME types of file names.
	 */
	public static Test suite() {
		return ModuleTestSetup.setupModule(
			ServiceTestSetup.createSetup(TestUploadSupport.class, ResourcesModule.Module.INSTANCE,
				MimeTypesModule.Module.INSTANCE));
	}

}
