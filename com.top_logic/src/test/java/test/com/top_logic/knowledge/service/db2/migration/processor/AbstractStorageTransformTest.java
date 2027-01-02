/*
 * SPDX-FileCopyrightText: 2027 (c) Business Operation Systems GmbH <info@top-logic.com>
 * 
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package test.com.top_logic.knowledge.service.db2.migration.processor;

/**
 * Base class for tests of transformations that replace the storage algorithm of attributes computed
 * through navigation steps in their stored annotations.
 */
public abstract class AbstractStorageTransformTest extends AbstractAnnotationTransformTest {

	private static final String DERIVED_STORAGE = "com.top_logic.element.meta.kbbased.storage.DerivedStorage";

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
			assertReplaced(original, expected);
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

}
