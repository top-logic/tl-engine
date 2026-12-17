/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.model.search.expr.config.operations;

import java.io.File;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import junit.framework.Test;

import test.com.top_logic.model.search.expr.AbstractSearchExpressionTest;

import com.top_logic.basic.DefaultFileManager;
import com.top_logic.basic.Environment;
import com.top_logic.basic.FileManager;
import com.top_logic.basic.MultiFileManager;
import com.top_logic.basic.WebappFileManager;
import com.top_logic.basic.io.binary.BinaryDataSource;
import com.top_logic.basic.mime.MimeTypesModule;
import com.top_logic.model.search.expr.config.operations.I18NConstants;
import com.top_logic.model.search.expr.config.operations.WebResourceFunctions;
import com.top_logic.model.search.expr.query.QueryExecutor;
import com.top_logic.util.error.TopLogicException;

/**
 * Test for the TL-Script functions <code>webResource()</code> and <code>webResourceEditable()</code>.
 *
 * @see WebResourceFunctions
 * @see TestRequiresOperation The operation the function requires.
 */
@SuppressWarnings("javadoc")
public class TestWebResourceFunctions extends AbstractSearchExpressionTest {

	/**
	 * A resource of the test web application, in a folder the test configuration releases for
	 * reading only.
	 */
	private static final String SAMPLE = "/webResource/sample.svg";

	/**
	 * A resource of the test web application, in a folder the engine releases for reading and
	 * writing.
	 */
	private static final String EDITABLE = "/WEB-INF/data/webResource/sample.xml";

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

	/**
	 * A folder is no resource.
	 */
	public void testFolder() throws Exception {
		assertNull(eval("webResource('/WEB-INF/data/webResource')"));
		assertNull(eval("webResource('/WEB-INF/data/webResource/')"));

		withFileManager(new DefaultFileManager(webapp()), () -> {
			assertNotNull(eval("webResource('" + EDITABLE + "')"));
			assertNull(eval("webResource('/WEB-INF/data/webResource')"));
		});
	}

	/**
	 * A folder in the jar of a module is no resource either.
	 */
	public void testFolderInJar() throws Exception {
		Path jar = createTestFile("webResource", ".jar").toPath();
		Files.delete(jar);
		try (FileSystem jarContents = FileSystems.newFileSystem(jar, Map.of("create", "true"))) {
			Path root = jarContents.getPath("/");
			Files.createDirectories(root.resolve("images/icons"));
			Files.writeString(root.resolve("images/icons/sample.svg"), SAMPLE_CONTENTS);

			withFileManager(MultiFileManager.createMultiFileManager(List.of(root)), () -> {
				assertEquals(SAMPLE_CONTENTS, eval("webResource('/images/icons/sample.svg').binaryText()"));
				assertNull(eval("webResource('/images/icons')"));
			});
		}
	}

	/**
	 * Another spelling of the path of a released resource reads the same resource.
	 */
	public void testSpellingOfPath() throws Exception {
		for (String path : new String[] {
			"webResource/sample.svg",
			"/webResource/../webResource/./sample.svg",
			"/webResource\\sample.svg" }) {
			BinaryDataSource data = (BinaryDataSource) eval("path -> webResource($path)", path);
			assertNotNull(path, data);
			assertEquals("sample.svg", data.getName());
			assertEquals(SAMPLE_CONTENTS, eval("path -> webResource($path).binaryText()", path));
		}
	}

	/**
	 * Resources outside of the released folders are refused, also if they exist.
	 */
	public void testRejectedPaths() throws Exception {
		String unreleased = "/WEB-INF/conf/modelSearchConf.test.config.xml";
		assertTrue("The test needs an existing resource.", FileManager.getInstance().exists(unreleased));

		assertRejected(unreleased);
		assertRejected("/WEB-INF/data/../conf/modelSearchConf.test.config.xml");
		assertRejected("/WEB-INF/data/%2e%2e/conf/modelSearchConf.test.config.xml");
		assertRejected("/WEB-INF/data\\..\\conf\\modelSearchConf.test.config.xml");
		assertRejected("/WEB-INF/web.xml");
		assertRejected("/webResourceOther/sample.svg");
		assertRejected("/webResource");
		assertRejected("/..");
		assertRejected("");
		assertRejected("file:///etc/passwd");
	}

	/**
	 * Checks that the path is refused with and without a check of the access rights.
	 */
	private void assertRejected(String path) throws Exception {
		QueryExecutor secured = QueryExecutor.compile(kb(), model(), search("path -> webResource($path)"));
		assertRejected(path, secured);

		QueryExecutor unsecured = QueryExecutor.compile(kb(), model(), search("path -> webResource($path)"));
		unsecured.disableSecurity();
		assertRejected(path, unsecured);
	}

	private void assertRejected(String path, QueryExecutor call) {
		try {
			Object result = call.execute(path);
			fail("Path must be rejected: " + path + ", got: " + result);
		} catch (TopLogicException ex) {
			assertEquals(I18NConstants.ERROR_WEB_RESOURCE_NOT_READABLE__PATH, ex.getErrorKey().plain());
		}
	}

	/**
	 * In a development checkout, an existing file in a folder released for writing is editable.
	 */
	public void testEditable() throws Exception {
		inDevelopmentMode(() -> {
			assertEditable(true, EDITABLE);
			assertEditable(true, "/WEB-INF/conf/../data/webResource/sample.xml");

			assertEditable(false, "/WEB-INF/data/webResource/no-such-resource.xml");
			assertEditable(false, "/WEB-INF/data/webResource");
			assertEditable(false, SAMPLE);
			assertEditable(false, "/WEB-INF/conf/modelSearchConf.test.config.xml");
			assertEditable(false, "/WEB-INF/data/../conf/modelSearchConf.test.config.xml");
			assertEditable(false, "/WEB-INF/data/%2e%2e/conf/modelSearchConf.test.config.xml");
			assertEditable(false, "");
			assertEditable(false, null);
		});
	}

	/**
	 * In a deployed application, nothing is editable, although the file manager finds the file in
	 * the expanded web archive.
	 */
	public void testNotEditableWhenDeployed() throws Exception {
		withFileManager(new WebappFileManager(null, new DefaultFileManager(webapp())), () -> {
			assertNotNull(FileManager.getInstance().getIDEFileOrNull(EDITABLE));
			assertTrue(Environment.isDeployed());
			assertEditable(false, EDITABLE);
		});
	}

	/**
	 * The root folder of the test web application.
	 */
	private static File webapp() {
		return FileManager.getInstance().getIDEFileOrNull(EDITABLE)
			.getParentFile().getParentFile().getParentFile().getParentFile();
	}

	private static void withFileManager(FileManager fileManager, Check check) throws Exception {
		FileManager before = FileManager.setInstance(fileManager);
		try {
			check.run();
		} finally {
			FileManager.setInstance(before);
		}
	}

	private void assertEditable(boolean expected, String path) throws Exception {
		assertEquals(path, expected, eval("path -> webResourceEditable($path)", path));
	}

	private interface Check {
		void run() throws Exception;
	}

	private static void inDevelopmentMode(Check check) throws Exception {
		String before = System.getProperty(Environment.OPERATION_MODE);
		System.setProperty(Environment.OPERATION_MODE, Environment.OPERATION_MODE_DEVELOPMENT);
		try {
			check.run();
		} finally {
			if (before == null) {
				System.clearProperty(Environment.OPERATION_MODE);
			} else {
				System.setProperty(Environment.OPERATION_MODE, before);
			}
		}
	}

	public static Test suite() {
		return suite(TestWebResourceFunctions.class,
			MimeTypesModule.Module.INSTANCE);
	}

}
