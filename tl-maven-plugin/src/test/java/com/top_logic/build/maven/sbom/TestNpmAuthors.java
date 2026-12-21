/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.util.List;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.OrganizationalEntity;
import org.junit.Test;

/**
 * Test case for {@link NpmAuthors}.
 */
public class TestNpmAuthors {

	private static final String NPM_PURL = "pkg:npm/lib@1.0.0";

	/** Name, e-mail address and website are separated. */
	@Test
	public void testComplete() {
		check("Jane Doe", "https://example.org", "Jane Doe <jane@example.org> (https://example.org)");
		check("Dr. Jane Doe, Example", "https://example.org/",
			"Dr. Jane Doe, Example <jane@example.org> (https://example.org/)");
	}

	/** E-mail address and website are optional. */
	@Test
	public void testPartial() {
		check("Jane Doe", null, "Jane Doe");
		check("Jane Doe", null, "Jane Doe <jane@example.org>");
		check("Jane Doe", "http://example.org", "Jane Doe (http://example.org)");
		check("Jane Doe", "https://example.org", "Jane Doe <https://example.org>");
		check("Jane Doe", null, "Jane Doe jane@example.org");
		check("https://example.org", "https://example.org", "https://example.org");
		check("https://example.org", "https://example.org", "<jane@example.org> (https://example.org)");
	}

	/** An author without name does not become the manufacturer. */
	@Test
	public void testOnlyMail() {
		assertNull(Library.getManufacturer(adjusted("jane@example.org", NPM_PURL)));
		assertNull(Library.getManufacturer(adjusted("<jane@example.org>", NPM_PURL)));
	}

	/** Other texts in brackets and addresses that are none of a website belong to the name. */
	@Test
	public void testOther() {
		check("Jane (Example Inc.)", null, "Jane (Example Inc.) <jane@example.org>");
		check("Jane (javascript:alert(1))", null, "Jane (javascript:alert(1))");
		check("@example team", null, "@example team");
		check("Jane <jane", null, "Jane <jane");
	}

	/** The author of other libraries is not touched. */
	@Test
	public void testOtherType() {
		String author = "Jane Doe <jane@example.org>";
		assertEquals(author, adjusted(author, "pkg:generic/lib@1.0.0").getAuthor());
		assertEquals(author, adjusted(author, null).getAuthor());
	}

	private static void check(String expectedName, String expectedUrl, String author) {
		OrganizationalEntity manufacturer = Library.getManufacturer(adjusted(author, NPM_PURL));
		assertEquals(expectedName, manufacturer.getName());
		List<String> urls = manufacturer.getUrls();
		assertEquals(expectedUrl, urls == null || urls.isEmpty() ? null : urls.get(0));
	}

	private static Component adjusted(String author, String purl) {
		Component result = new Component();
		result.setName("lib");
		result.setPurl(purl);
		result.setAuthor(author);
		NpmAuthors.adjust(result);
		return result;
	}

}
