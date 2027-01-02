/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2.migration.processor;

import java.io.StringReader;
import java.io.StringWriter;

import javax.xml.transform.Transformer;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import junit.framework.Test;
import junit.framework.TestCase;

import test.com.top_logic.basic.ModuleTestSetup;
import test.com.top_logic.basic.module.ServiceTestSetup;

import com.top_logic.basic.reflect.TypeIndex;
import com.top_logic.basic.xml.XsltUtil;
import com.top_logic.model.migration.Util;

/**
 * Base class for tests of transformations that change the stored annotations of model parts.
 */
public abstract class AbstractAnnotationTransformTest extends TestCase {

	private static final String PREFIX =
		"<config xmlns:config=\"http://www.top-logic.com/ns/config/6.0\" config:interface=\"com.top_logic.model.internal.PersistentModelPart$AnnotationConfigs\"><annotations>";

	private static final String SUFFIX = "</annotations></config>";

	/**
	 * The resource name of the tested transformation.
	 */
	protected abstract String getTransform();

	/**
	 * Checks that the given annotation is not changed.
	 */
	protected void assertUnchanged(String annotation) throws Exception {
		assertEquals(document(annotation), transform(annotation));
	}

	/**
	 * Checks that the given annotations are replaced by the expected ones.
	 */
	protected void assertReplaced(String annotations, String expected) throws Exception {
		// The result can be read.
		assertNotNull(Util.parsePersistentAnnotations(assertTransformed(annotations, expected)));
	}

	/**
	 * Checks that the given annotations are replaced by the expected ones, which the tested module
	 * cannot read without a module building on it.
	 *
	 * @return The transformed annotations.
	 */
	protected String assertTransformed(String annotations, String expected) throws Exception {
		String result = transform(annotations);
		assertEquals(document(expected), result);
		return result;
	}

	private static String document(String annotation) {
		return PREFIX + "<search-range value=\"false\"/>" + annotation + "<delete-protected/>" + SUFFIX;
	}

	/**
	 * Applies the transformation to stored annotations containing the given one.
	 */
	private String transform(String annotation) throws Exception {
		return transform(getTransform(), annotation);
	}

	/**
	 * Applies the transformation with the given resource name to stored annotations containing the
	 * given one.
	 */
	public static String transform(String transformation, String annotation) throws Exception {
		Transformer transformer = XsltUtil.createTransformer(transformation, false);
		StringWriter result = new StringWriter();
		transformer.transform(new StreamSource(new StringReader(document(annotation))), new StreamResult(result));
		return result.toString();
	}

	/**
	 * The test setup for the given test class.
	 */
	protected static Test suite(Class<? extends AbstractAnnotationTransformTest> testClass) {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(testClass, TypeIndex.Module.INSTANCE));
	}

}
