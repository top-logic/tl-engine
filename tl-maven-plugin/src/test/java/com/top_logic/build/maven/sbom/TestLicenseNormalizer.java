/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.apache.maven.model.License;
import org.apache.maven.model.Model;
import org.cyclonedx.model.LicenseItem;
import org.junit.Test;

/**
 * Test case for {@link LicenseNormalizer} and {@link LicenseCorrections}.
 */
public class TestLicenseNormalizer {

	/** Names and addresses found in project models are replaced by SPDX identifiers. */
	@Test
	public void testSpdxIdentifiers() {
		assertLicense("Apache-2.0", null, "Apache 2", "https://www.apache.org/licenses/LICENSE-2.0.txt");
		assertLicense("EPL-2.0", null, "Eclipse Public License, Version 2.0", null);
		assertLicense("LGPL-2.1-only", null, "GNU General Lesser Public License (LGPL) version 2.1",
			"https://www.gnu.org/licenses/old-licenses/lgpl-2.1.html");
		assertLicense("LGPL-2.1-or-later", null, "GNU Lesser General Public License (LGPL), version 2.1 or later",
			"https://www.gnu.org/licenses/lgpl-3.0.html");
	}

	/** A name without version or variant is not replaced by a guess. */
	@Test
	public void testAmbiguousName() {
		assertLicense(null, "BSD License", "BSD License", null);
		assertLicense(null, "GNU Lesser General Public License", "GNU Lesser General Public License", null);
		assertLicense("MIT", null, "BSD License", "MIT");
	}

	private static void assertLicense(String expectedId, String expectedName, String name, String url) {
		Library library = library("my-lib", "1.0", name, url);
		new LicenseNormalizer(List.of()).normalize(library);
		assertLicense(expectedId, expectedName, library);
	}

	private static void assertLicense(String expectedId, String expectedName, Library library) {
		List<LicenseItem> licenses = library.getComponent().getLicenses().getItems();
		assertEquals(1, licenses.size());
		assertEquals(expectedId, licenses.get(0).getLicense().getId());
		assertEquals(expectedName, licenses.get(0).getLicense().getName());
	}

	/** The entry for a version wins over the one for all versions, the first file over the others. */
	@Test
	public void testPrecedence() throws IOException {
		LicenseCorrections first = corrections("""
			<library purl="pkg:maven/my.group/my-lib@2.0"><license id="MIT"/></library>
			<library purl="pkg:maven/my.group/my-lib"><license id="ISC"/></library>
			""");
		LicenseCorrections second = corrections("""
			<library purl="pkg:maven/my.group/my-lib@1.0"><license id="EPL-2.0"/></library>
			<library purl="pkg:maven/my.group/other-lib"><license id="EPL-2.0"/></library>
			""");
		LicenseNormalizer normalizer = new LicenseNormalizer(List.of(first, second));

		Library v1 = library("my-lib", "1.0", "Unknown", null);
		normalizer.normalize(v1);
		assertLicense("ISC", null, v1);
		assertEquals(List.of("pkg:maven/my.group/my-lib@2.0"), first.getUnmatched());

		Library v2 = library("my-lib", "2.0", "Unknown", null);
		normalizer.normalize(v2);
		assertLicense("MIT", null, v2);
		assertEquals(List.of(), first.getUnmatched());

		Library other = library("other-lib", "1.0", "Unknown", null);
		normalizer.normalize(other);
		assertLicense("EPL-2.0", null, other);
	}

	/** The corrections shipped with the plugin are valid. */
	@Test
	public void testDefaultCorrections() throws IOException {
		Library library = Library.ofApplication(model("com.github.virtuald", "curvesapi", "1.08", "BSD License",
			"http://opensource.org/licenses/BSD-3-Clause"));
		new LicenseNormalizer(List.of(LicenseCorrections.loadDefault())).normalize(library);
		assertLicense("BSD-3-Clause", null, library);
	}

	/** Errors in the file are reported with their reason. */
	@Test
	public void testInvalidCorrections() {
		assertInvalid("Unknown SPDX license identifier 'No-Such-License'",
			"<library purl=\"pkg:npm/a\"><license id=\"No-Such-License\"/></library>");
		assertInvalid("must have either", "<library purl=\"pkg:npm/a\"><license id=\"MIT\" name=\"MIT\"/></library>");
		assertInvalid("No license given", "<library purl=\"pkg:npm/a\"/>");
		assertInvalid("Invalid package URL 'a:b'", "<library purl=\"a:b\"><license id=\"MIT\"/></library>");
		assertInvalid("Missing attribute 'purl'", "<library><license id=\"MIT\"/></library>");
		assertInvalid("Unexpected attribute 'version'", "<library purl=\"pkg:npm/a\" version=\"1\"/>");
		assertInvalid("Unexpected element 'lib'", "<lib/>");
		assertInvalid("Duplicate entry", "<library purl=\"pkg:npm/a\"><license id=\"MIT\"/></library>"
			+ "<library purl=\"pkg:npm/a\"><license id=\"ISC\"/></library>");
	}

	private static void assertInvalid(String expectedReason, String entries) {
		String message = assertThrows(IOException.class, () -> corrections(entries)).getMessage();
		assertTrue(message, message.contains("my-corrections.xml"));
		assertTrue(message, message.contains(expectedReason));
	}

	private static LicenseCorrections corrections(String entries) throws IOException {
		String xml = "<license-corrections>" + entries + "</license-corrections>";
		return LicenseCorrections.load(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)),
			"my-corrections.xml");
	}

	private static Library library(String name, String version, String licenseName, String licenseUrl) {
		return Library.ofApplication(model("my.group", name, version, licenseName, licenseUrl));
	}

	private static Model model(String group, String name, String version, String licenseName, String licenseUrl) {
		Model result = new Model();
		result.setGroupId(group);
		result.setArtifactId(name);
		result.setVersion(version);
		License license = new License();
		license.setName(licenseName);
		license.setUrl(licenseUrl);
		result.addLicense(license);
		return result;
	}

}
