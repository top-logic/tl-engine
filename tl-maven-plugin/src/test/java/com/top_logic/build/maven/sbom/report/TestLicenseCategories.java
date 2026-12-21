/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import static com.top_logic.build.maven.sbom.report.LicenseCategory.*;
import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;
import org.cyclonedx.model.license.Expression;
import org.cyclonedx.util.LicenseResolver;
import org.junit.Test;
import org.w3c.dom.Element;

import com.top_logic.basic.core.xml.DOMUtil;

/**
 * Test case for {@link LicenseCategories} and {@link LicenseExpression}.
 */
public class TestLicenseCategories {

	private final LicenseCategories _categories;

	/** Loads the categories shipped with the plugin. */
	public TestLicenseCategories() throws IOException {
		_categories = LicenseCategories.load(null);
	}

	/** Single licenses. */
	@Test
	public void testIdentifier() {
		check(PERMISSIVE, "MIT");
		check(PERMISSIVE, "mit");
		check(PERMISSIVE, "Apache-2.0+");
		check(WEAK_COPYLEFT, "LGPL-2.1-or-later");
		check(STRONG_COPYLEFT, "GPL-3.0-only");
		check(OTHER, "SSPL-1.0");
	}

	/** A choice is as permissive as its most permissive license, a combination as strict as its strictest. */
	@Test
	public void testExpression() {
		check(PERMISSIVE, "GPL-2.0-only OR MIT");
		check(STRONG_COPYLEFT, "GPL-2.0-only AND MIT");
		check(WEAK_COPYLEFT, "GPL-2.0-or-later OR LGPL-2.1-or-later OR MPL-1.1");
		check(PERMISSIVE, "(MIT or CC0-1.0)");
	}

	/** <code>AND</code> binds stronger than <code>OR</code>, unless there are parentheses. */
	@Test
	public void testPrecedence() {
		check(PERMISSIVE, "MIT OR ISC AND GPL-2.0-only");
		check(PERMISSIVE, "GPL-2.0-only AND ISC OR MIT");
		check(STRONG_COPYLEFT, "(MIT OR ISC) AND GPL-2.0-only");
		check(STRONG_COPYLEFT, "GPL-2.0-only AND (ISC OR MIT)");
		check(WEAK_COPYLEFT, "((EPL-2.0))");
	}

	/** A known exception relaxes the license, an unknown one has no effect. */
	@Test
	public void testException() {
		check(WEAK_COPYLEFT, "GPL-2.0-only WITH Classpath-exception-2.0");
		check(PERMISSIVE, "Apache-2.0 WITH LLVM-exception");
		check(PERMISSIVE, "MIT WITH Classpath-exception-2.0");
		check(STRONG_COPYLEFT, "GPL-2.0-only WITH Other-exception");
		check(WEAK_COPYLEFT, "EPL-2.0 OR GPL-2.0-only WITH Classpath-exception-2.0");
		check(UNDETERMINED, "Foo-1.0 WITH Classpath-exception-2.0");
	}

	/** An unknown license is never taken for a permissive one. */
	@Test
	public void testUnknown() {
		check(UNDETERMINED, "Foo-1.0");
		check(UNDETERMINED, "LicenseRef-Foo");
		check(UNDETERMINED, "MIT AND Foo-1.0");
		check(PERMISSIVE, "MIT OR Foo-1.0");
	}

	/** A text that is no expression is not evaluated partially. */
	@Test
	public void testMalformed() {
		for (String text : new String[] { "", "MIT OR", "OR MIT", "MIT ISC", "(MIT", "MIT)", "()", "MIT WITH",
			"MIT AND AND ISC", "MIT/ISC", "See LICENSE or MIT", "MIT OR Foo License", "(".repeat(100000) + "MIT" }) {
			check(UNDETERMINED, text);
		}
	}

	/** Licenses of libraries given as list. */
	@Test
	public void testLibrary() {
		Component artifact = library("pkg:maven/group/name@1.0", "GPL-2.0-only", "MIT");
		assertEquals("GPL-2.0-only OR MIT", LicenseCategories.getText(artifact));
		assertEquals(PERMISSIVE, _categories.getCategory(artifact));

		for (String purl : new String[] { "pkg:npm/name@1.0", "pkg:maven/group/name@1.0#path", null }) {
			Component other = library(purl, "GPL-2.0-only", "MIT");
			assertEquals("GPL-2.0-only AND MIT", LicenseCategories.getText(other));
			assertEquals(STRONG_COPYLEFT, _categories.getCategory(other));
		}

		Component none = library("pkg:npm/name@1.0");
		assertEquals("", LicenseCategories.getText(none));
		assertEquals(UNDETERMINED, _categories.getCategory(none));
	}

	/** A license without SPDX identifier is only known, if its name is. */
	@Test
	public void testName() {
		assertEquals(PERMISSIVE, _categories.getCategory(named("BSD License")));
		assertEquals(UNDETERMINED, _categories.getCategory(named("My MIT License")));
		assertEquals(PERMISSIVE, _categories.getCategory(named("MIT OR Apache-2.0")));
	}

	/** An expression in a list of licenses keeps its meaning in the text. */
	@Test
	public void testExpressionText() {
		Component library = library("pkg:npm/name@1.0", "MIT");
		library.getLicenses().addExpression(new Expression("ISC OR GPL-2.0-only"));
		assertEquals("MIT AND (ISC OR GPL-2.0-only)", LicenseCategories.getText(library));
		assertEquals(PERMISSIVE, _categories.getCategory(library));
	}

	/** The file of a project extends and overrides the entries. */
	@Test
	public void testOverride() throws IOException {
		add("<category id='other'><license id='MIT'/></category>"
			+ "<category id='permissive'><license name='Foo License'/><license id='LicenseRef-Foo'/></category>");
		check(OTHER, "MIT");
		check(PERMISSIVE, "LicenseRef-Foo");
		check(PERMISSIVE, "ISC");
		assertEquals(PERMISSIVE, _categories.getCategory(named("foo license")));
	}

	/** Mistakes in the file are reported. */
	@Test
	public void testInvalidFile() {
		checkInvalid("Unknown license category 'free'", "<category id='free'/>");
		checkInvalid("Duplicate entry for 'mit'", "<category id='permissive'><license id='MIT'/></category>"
			+ "<category id='other'><license id='mit'/></category>");
		checkInvalid("must have either", "<category id='permissive'><license/></category>");
		checkInvalid("Unexpected element 'licence'", "<category id='permissive'><licence id='MIT'/></category>");
	}

	/** The identifiers in the file shipped with the plugin exist. */
	@Test
	public void testIdentifiersExist() throws Exception {
		try (InputStream in = LicenseCategories.class.getResourceAsStream(LicenseCategories.DEFAULT_RESOURCE)) {
			for (Element category : DOMUtil
				.elements(DOMUtil.newDocumentBuilder().parse(in).getDocumentElement())) {
				for (Element entry : DOMUtil.elements(category)) {
					String id = entry.getAttribute(LicenseCategories.ID_ATTR);
					if (!id.isEmpty() && entry.getTagName().equals(LicenseCategories.LICENSE_ELEMENT)) {
						assertNotNull("Unknown: " + id, LicenseResolver.resolve(id, false));
					}
				}
			}
		}
	}

	private void checkInvalid(String message, String contents) {
		try {
			add(contents);
		} catch (IOException ex) {
			assertTrue(ex.getMessage(), ex.getMessage().contains(message));
			return;
		}
		fail("Expected: " + message);
	}

	private void add(String contents) throws IOException {
		String xml = "<license-categories>" + contents + "</license-categories>";
		_categories.add(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), "test.xml");
	}

	private void check(LicenseCategory expected, String expression) {
		assertEquals(expression, expected, LicenseExpression.evaluate(expression, _categories));
	}

	private static Component library(String purl, String... licenses) {
		Component result = new Component();
		result.setName("name");
		result.setPurl(purl);
		LicenseChoice choice = new LicenseChoice();
		for (String id : licenses) {
			License license = new License();
			license.setId(id);
			choice.addLicense(license);
		}
		result.setLicenses(choice);
		return result;
	}

	private static Component named(String name) {
		License license = new License();
		license.setName(name);
		LicenseChoice choice = new LicenseChoice();
		choice.addLicense(license);
		Component result = new Component();
		result.setName("name");
		result.setLicenses(choice);
		return result;
	}

}
