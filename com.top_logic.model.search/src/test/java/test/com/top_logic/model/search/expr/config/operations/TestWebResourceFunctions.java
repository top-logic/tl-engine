/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.model.search.expr.config.operations.I18NConstants;
import com.top_logic.model.search.expr.config.operations.WebResourceFunctions;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for the TL-Script function <code>webResource()</code>.
 *
 * @see WebResourceFunctions
 * @see TestRequiresOperation The operation the function requires.
 */
@SuppressWarnings("javadoc")
public class TestWebResourceFunctions extends AbstractSearchExpressionTest {

	/**
	 * A resource of the test web application.
	 */
	private static final String SAMPLE = "/webResource/sample.svg";

	private static final String SAMPLE_CONTENTS =
		"<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"1\" height=\"1\"/>\n";

	public void testReadResource() throws Exception {
		Object result = eval("webResource('" + SAMPLE + "')");

		assertTrue("Not a binary value: " + result, result instanceof BinaryDataSource);
		BinaryDataSource data = (BinaryDataSource) result;
		assertEquals("sample.svg", data.getName());
		assertEquals("image/svg+xml", data.getContentType());
		assertEquals(SAMPLE_CONTENTS, eval("webResource('" + SAMPLE + "').binaryText()"));
		assertEquals("image/svg+xml", eval("webResource('" + SAMPLE + "').binaryContentType()"));
	}

	public void testUnknownContentType() throws Exception {
		BinaryDataSource data = (BinaryDataSource) eval("webResource('/webResource/sample.tlunknown')");

		assertEquals("sample.tlunknown", data.getName());
		assertEquals(BinaryDataSource.CONTENT_TYPE_OCTET_STREAM, data.getContentType());
	}

	public void testMissingResource() throws Exception {
		assertNull(eval("webResource('/webResource/no-such-resource.svg')"));
		assertNull(eval("webResource(null)"));
	}

	public void testRejectedPaths() throws Exception {
		assertRejected("webResource/sample.svg");
		assertRejected("/webResource/../webResource/sample.svg");
		assertRejected("/..");
		assertRejected("file:///etc/passwd");
		assertRejected("/webResource\\sample.svg");
	}

	private void assertRejected(String path) throws Exception {
		try {
			Object result = eval("path -> webResource($path)", path);
			fail("Path must be rejected: " + path + ", got: " + result);
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_INVALID_WEB_RESOURCE_PATH__PATH, ex.getErrorKey().plain());
		}
	}

	public static Test suite() {
		return suite(TestWebResourceFunctions.class,
			MimeTypesModule.Module.INSTANCE);
	}

}
