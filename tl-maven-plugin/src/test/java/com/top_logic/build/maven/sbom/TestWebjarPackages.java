/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.cyclonedx.model.Component;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Test case for {@link WebjarPackages}.
 */
public class TestWebjarPackages {

	private static final String NPM_FOLDER = WebjarPackages.WEBJAR_FOLDER + "chart.js/4.6.3/";

	/** Temporary directory for the jars. */
	@Rule
	public TemporaryFolder _folder = new TemporaryFolder();

	/** The package of an npm webjar, the descriptions of its parts are ignored. */
	@Test
	public void testNpm() throws IOException {
		File jar = jar(Map.of(
			NPM_FOLDER + NpmPackages.PACKAGE_JSON,
			"{\"name\": \"chart.js\", \"version\": \"4.6.3\", \"license\": \"MIT\", \"description\": \"Charts\"}",
			NPM_FOLDER + "auto/" + NpmPackages.PACKAGE_JSON, "{\"name\": \"chart.js-auto\"}",
			NPM_FOLDER + "dist/chart.umd.js", "// Script"));

		LibraryList list = WebjarPackages.read(jar);
		assertEquals(LibraryList.Origin.WEBJAR, list.getOrigin());
		assertEquals(List.of("pkg:npm/chart.js@4.6.3"), purls(list.getComponents()));
		assertEquals(list.getComponents(), list.getDirect());
		Component component = list.getComponents().get(0);
		assertEquals("chart.js", component.getName());
		assertEquals("4.6.3", component.getVersion());
		assertEquals("Charts", component.getDescription());
		assertEquals("MIT", component.getLicenses().getLicenses().get(0).getName());
	}

	/** A Bower webjar without version takes the version from its folder. */
	@Test
	public void testBower() throws IOException {
		String folder = WebjarPackages.WEBJAR_FOLDER + "jquery/4.0.0-beta/";
		File jar = jar(Map.of(folder + WebjarPackages.BOWER_JSON,
			"{\"name\": \"jquery\", \"license\": {\"type\": \"MIT\"}}"));

		Component component = WebjarPackages.read(jar).getComponents().get(0);
		assertEquals("pkg:npm/jquery@4.0.0-beta", component.getPurl());
		assertEquals("MIT", component.getLicenses().getLicenses().get(0).getName());
	}

	/** The npm description wins over the Bower description of the same package. */
	@Test
	public void testBothDescriptions() throws IOException {
		String folder = WebjarPackages.WEBJAR_FOLDER + "lib/1.0.0/";
		Map<String, String> entries = new LinkedHashMap<>();
		entries.put(folder + WebjarPackages.BOWER_JSON, "{\"name\": \"lib-bower\"}");
		entries.put(folder + NpmPackages.PACKAGE_JSON, "{\"name\": \"lib\", \"version\": \"1.0.0\"}");

		assertEquals(List.of("pkg:npm/lib@1.0.0"), purls(WebjarPackages.read(jar(entries)).getComponents()));
	}

	/** The scope of a package name becomes the namespace of its package URL. */
	@Test
	public void testScope() throws IOException {
		String folder = WebjarPackages.WEBJAR_FOLDER + "highlightjs__cdn-assets/11.11.1/";
		File jar = jar(Map.of(folder + NpmPackages.PACKAGE_JSON,
			"{\"name\": \"@highlightjs/cdn-assets\", \"version\": \"11.11.1\"}"));

		assertEquals(List.of("pkg:npm/%40highlightjs/cdn-assets@11.11.1"),
			purls(WebjarPackages.read(jar).getComponents()));
	}

	/** A jar that serves no files of a package is no webjar. */
	@Test
	public void testNoWebjar() throws IOException {
		assertNull(WebjarPackages.read(jar(Map.of("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n"))));
		assertNull(WebjarPackages.read(jar(Map.of(NPM_FOLDER + NpmPackages.PACKAGE_JSON, "{\"private\": true}"))));
	}

	/** A broken description names the jar and the entry. */
	@Test
	public void testInvalid() throws IOException {
		File jar = jar(Map.of(NPM_FOLDER + NpmPackages.PACKAGE_JSON, "[1, 2]"));
		IOException ex = assertThrows(IOException.class, () -> WebjarPackages.read(jar));
		assertTrue(ex.getMessage(), ex.getMessage().contains(jar.getPath() + "!/" + NPM_FOLDER));
	}

	/** {@link SbomReader#readModule(File)} adds the packages of a webjar. */
	@Test
	public void testReadModule() throws IOException {
		File jar = jar(Map.of(NPM_FOLDER + NpmPackages.PACKAGE_JSON, "{\"name\": \"chart.js\", \"version\": \"4.6.3\"}"));

		List<LibraryList> lists = new SbomReader().readModule(jar);
		assertEquals(1, lists.size());
		assertEquals(List.of("pkg:npm/chart.js@4.6.3"), purls(lists.get(0).getComponents()));
	}

	private File jar(Map<String, String> entries) throws IOException {
		File result = _folder.newFile();
		try (OutputStream file = Files.newOutputStream(result.toPath());
				ZipOutputStream zip = new ZipOutputStream(file)) {
			for (Map.Entry<String, String> entry : entries.entrySet()) {
				zip.putNextEntry(new ZipEntry(entry.getKey()));
				zip.write(entry.getValue().getBytes(StandardCharsets.UTF_8));
				zip.closeEntry();
			}
		}
		return result;
	}

	private static List<String> purls(List<Component> components) {
		return components.stream().map(Component::getPurl).collect(Collectors.toList());
	}

}
