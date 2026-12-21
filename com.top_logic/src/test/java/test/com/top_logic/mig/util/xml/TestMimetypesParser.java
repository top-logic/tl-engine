/*
 * SPDX-FileCopyrightText: 2002 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.mig.util.xml;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import jakarta.activation.FileTypeMap;

import junit.framework.Test;
import junit.framework.TestCase;
import junit.framework.TestSuite;

import test.com.top_logic.basic.ConfigLoaderTestUtil;

import com.top_logic.basic.col.Maybe;
import com.top_logic.basic.io.binary.BinaryData;
import com.top_logic.basic.io.binary.BinaryDataFactory;
import com.top_logic.basic.mime.MimetypesParser;


/**
 * Testcase for {@link com.top_logic.basic.mime.MimetypesParser}.
 * 
 * @author  <a href="mailto:kha@top-logic.com">Klaus Halfmann</a>
 */
public class TestMimetypesParser extends TestCase {

	/**
	 * Constructor for TestMimetypesParser.
	 * 
	 * @param function name of fucntion to execute as test.
	 */
	public TestMimetypesParser(String function) {
		super(function);
	}
	
	/** Slurp in our Web.xml and check for some known Mimetypes. */
	public void testRead() throws Exception {
		Maybe<File> testFolder = ConfigLoaderTestUtil.getTestWebapp();
		assertTrue("No test configuration folder found", testFolder.hasValue());
		File webXml = new File(testFolder.get(), "WEB-INF/web.xml");
		assertTrue("No webXML found: " + webXml, webXml.exists());
		FileTypeMap fmap = MimetypesParser.parse(BinaryDataFactory.createBinaryData(webXml));
		
		assertEquals(BinaryData.CONTENT_TYPE_OCTET_STREAM, fmap.getContentType(""));
		assertEquals(BinaryData.CONTENT_TYPE_OCTET_STREAM, fmap.getContentType("some file name"));
		assertEquals("text/html",  		   fmap.getContentType(".htm"));
		assertEquals("text/plain", 		   fmap.getContentType("xxx.java"));
		assertEquals("text/javascript",    fmap.getContentType("balh.blub.js"));
        assertEquals("application/msword", fmap.getContentType("whatever.doc"));
	}
	
	/** A descriptor may declare the DTD of its servlet version. */
	public void testPublicDoctype() throws Exception {
		assertMimeTypes("<!DOCTYPE web-app PUBLIC \"-//Sun Microsystems, Inc.//DTD Web Application 2.3//EN\" "
			+ "\"http://java.sun.com/dtd/web-app_2_3.dtd\">", "application/x-foo");
	}

	/** No file a descriptor refers to is loaded, neither its DTD nor other external entities. */
	public void testNoExternalEntities() throws Exception {
		Path file = Files.createTempFile("TestMimetypesParser", ".dtd");
		try {
			// Parsing fails if this is read as DTD or as content.
			Files.writeString(file, "<no DTD");
			String uri = file.toUri().toString();

			assertMimeTypes("<!DOCTYPE web-app SYSTEM \"" + uri + "\">", "application/x-foo");
			assertMimeTypes("<!DOCTYPE web-app [<!ENTITY ext SYSTEM \"" + uri + "\">]>", "application/x-foo&ext;");
			assertMimeTypes("<!DOCTYPE web-app [<!ENTITY % ext SYSTEM \"" + uri + "\"> %ext;]>", "application/x-foo");
		} finally {
			Files.delete(file);
		}
	}

	private static void assertMimeTypes(String doctype, String mimeType) throws Exception {
		String descriptor = "<?xml version=\"1.0\"?>" + doctype + "<web-app><mime-mapping><extension>foo</extension>"
			+ "<mime-type>" + mimeType + "</mime-type></mime-mapping></web-app>";
		FileTypeMap types =
			MimetypesParser.parse(new ByteArrayInputStream(descriptor.getBytes(StandardCharsets.UTF_8)));
		assertEquals("application/x-foo", types.getContentType("file.foo"));
	}


    /** Return the suite of tests to execute.
     */
    public static Test suite () {
        return new TestSuite (TestMimetypesParser.class);
    }

    /** main function for direct testing.
     */
    public static void main (String[] args) {

        junit.textui.TestRunner.run (suite ());
    }

}
