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
 * Base class for tests of transformations that replace the storage algorithm of attributes computed
 * through navigation steps in their stored annotations.
 */
public abstract class AbstractStorageTransformTest extends TestCase {

	private static final String PREFIX =
		"<config xmlns:config=\"http://www.top-logic.com/ns/config/6.0\" config:interface=\"com.top_logic.model.internal.PersistentModelPart$AnnotationConfigs\"><annotations>";

	private static final String SUFFIX = "</annotations></config>";

	private static final String DERIVED_STORAGE = "com.top_logic.element.meta.kbbased.storage.DerivedStorage";

	/**
	 * The resource name of the tested transformation.
	 */
	protected abstract String getTransform();

	/**
	 * The storage algorithm using the given implementation class.
	 */
	protected static String implementation(String className) {
		return storage("<implementation class=\"" + className + "\"/>");
	}

	/**
	 * The storage algorithm computing the value with the given TL-Script.
	 */
	protected static String query(String script) {
		return storage("<query expr=\"" + script + "\"/>");
	}

	/**
	 * The storage algorithm with the given contents.
	 */
	protected static String storage(String contents) {
		return "<storage-algorithm>" + contents + "</storage-algorithm>";
	}

	/**
	 * Checks that the call of the given method is replaced.
	 *
	 * @param method
	 *        The method in the form <code>package.Class#method()</code>.
	 * @param expected
	 *        The expected annotation, empty for none.
	 */
	protected void assertMethodReplaced(String method, String expected) throws Exception {
		assertReplaced("<method-call method=\"" + method + "\"/>", method, expected);
	}

	/**
	 * Checks that all spellings of the given computation are replaced.
	 *
	 * @param steps
	 *        The steps of the computation as configuration elements.
	 * @param expression
	 *        The steps of the computation in the expression language, <code>null</code> for a
	 *        computation that cannot be expressed in this language.
	 * @param expected
	 *        The expected annotation, empty for none.
	 */
	protected void assertReplaced(String steps, String expression, String expected) throws Exception {
		for (String original : spellings(steps, expression)) {
			String result = transform(original);
			assertEquals(original, document(expected), result);

			// The result refers to existing classes only.
			assertNotNull(Util.parsePersistentAnnotations(result));
		}
	}

	/**
	 * Checks that no spelling of the given computation is changed.
	 *
	 * @see #assertReplaced(String, String, String)
	 */
	protected void assertUnchanged(String steps, String expression) throws Exception {
		for (String original : spellings(steps, expression)) {
			assertUnchanged(original);
		}
	}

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
		String result = transform(annotations);
		assertEquals(document(expected), result);

		// The result can be read.
		assertNotNull(Util.parsePersistentAnnotations(result));
	}

	private static String[] spellings(String steps, String expression) {
		String tag = storage("<derived-storage>" + steps + "</derived-storage>");
		String tagWithAlgorithm = storage(
			"<derived-storage><expression-evaluation>" + steps + "</expression-evaluation></derived-storage>");
		String className = storage("<implementation class=\"" + DERIVED_STORAGE + "\"><algorithm>" + steps
			+ "</algorithm></implementation>");
		if (expression == null) {
			return new String[] { tag, tagWithAlgorithm, className };
		}
		String classNameWithExpression = storage("<implementation class=\"" + DERIVED_STORAGE
			+ "\"><algorithm expr=\"" + expression + "\"/></implementation>");
		return new String[] { tag, tagWithAlgorithm, className, classNameWithExpression };
	}

	private static String document(String annotation) {
		return PREFIX + "<search-range value=\"false\"/>" + annotation + "<delete-protected/>" + SUFFIX;
	}

	/**
	 * Applies the transformation to stored annotations containing the given one.
	 */
	private String transform(String annotation) throws Exception {
		Transformer transformer = XsltUtil.createTransformer(getTransform(), false);
		StringWriter result = new StringWriter();
		transformer.transform(new StreamSource(new StringReader(document(annotation))), new StreamResult(result));
		return result.toString();
	}

	/**
	 * The test setup for the given test class.
	 */
	protected static Test suite(Class<? extends AbstractStorageTransformTest> testClass) {
		return ModuleTestSetup.setupModule(ServiceTestSetup.createSetup(testClass, TypeIndex.Module.INSTANCE));
	}

}
