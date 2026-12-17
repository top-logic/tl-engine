/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Collectors;

import org.apache.maven.plugin.MojoExecutionException;
import org.codehaus.plexus.util.Os;
import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.Dependency;
import org.cyclonedx.model.ExternalReference;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Test case for {@link CreateNpmLibraryList}.
 *
 * <p>
 * Node is replaced by a shell script that checks the arguments and outputs a recorded answer.
 * </p>
 */
public class TestCreateNpmLibraryList {

	private static final String NPM_OUTPUT = "TestCreateNpmLibraryList-npm.cdx.json";

	private static final String EDITOR = "@my-scope/editor@2.0.0";

	private static final String SHARED = "shared@1.1.0";

	private static final String BUNDLER = "bundler@3.0.0";

	private static final String MODULE = "my-module@1.0.0";

	/** Directory of the test module. */
	@Rule
	public final TemporaryFolder _folder = new TemporaryFolder();

	private CreateNpmLibraryList _mojo;

	private Path _answer;

	private Path _node;

	private Path _list;

	@Before
	public void setUp() throws Exception {
		Assume.assumeFalse("Requires a shell.", Os.isFamily(Os.FAMILY_WINDOWS));

		Path module = _folder.newFolder("my module").toPath();
		Files.writeString(module.resolve(NpmPackages.PACKAGE_JSON), "{}");

		Path install = _folder.newFolder("install").toPath();
		_node = install.resolve("node/node");
		Path npm = install.resolve("node/node_modules/npm/bin/npm-cli.js");
		Files.createDirectories(npm.getParent());
		Files.createFile(npm);
		_answer = _folder.getRoot().toPath().resolve("answer.json");
		script("test \"$1\" = '" + npm + "' && test \"$2\" = sbom && test \"$PWD\" = '" + module.toRealPath()
			+ "' && cat '" + _answer + "'");
		answer(output());

		Path classes = module.resolve("target/classes");
		_list = classes.resolve(SbomReader.SBOM_FOLDER)
			.resolve(CreateNpmLibraryList.DEFAULT_LIST_NAME + SbomReader.SBOM_SUFFIX);

		_mojo = new CreateNpmLibraryList();
		set("workingDirectory", module.toFile());
		set("installDirectory", install.toFile());
		set("outputDirectory", classes.toFile());
		set("listName", CreateNpmLibraryList.DEFAULT_LIST_NAME);
	}

	/** Packages installed for the development only are left out, with the references to them. */
	@Test
	public void testRuntimePackages() throws Exception {
		_mojo.execute();

		Bom bom = readList();
		assertEquals(List.of(EDITOR, SHARED), refs(bom));
		assertEquals(List.of(EDITOR), dependencies(bom, MODULE));
		assertEquals(List.of(SHARED), dependencies(bom, EDITOR));
		assertEquals(List.of(MODULE, EDITOR, SHARED),
			bom.getDependencies().stream().map(Dependency::getRef).collect(Collectors.toList()));

		Component editor = bom.getComponents().get(0);
		assertEquals("pkg:npm/%40my-scope/editor@2.0.0", editor.getPurl());
		assertEquals("An editor.", editor.getDescription());
		assertEquals("Jane Doe", editor.getAuthor());
		assertEquals("MIT", editor.getLicenses().getItems().get(0).getLicense().getId());
		assertEquals("Addresses that are no URLs are left out.",
			List.of("https://registry.npmjs.org/@my-scope/editor/-/editor-2.0.0.tgz", "https://example.com/editor"),
			editor.getExternalReferences().stream().map(ExternalReference::getUrl).collect(Collectors.toList()));
	}

	/** On request, the packages used for the development are listed as well. */
	@Test
	public void testDevelopmentPackages() throws Exception {
		set("includeDevelopment", true);
		_mojo.execute();

		Bom bom = readList();
		assertEquals(List.of(EDITOR, SHARED, BUNDLER), refs(bom));
		assertEquals(List.of(EDITOR, BUNDLER), dependencies(bom, MODULE));
	}

	/** Two builds on different machines write the same list. */
	@Test
	public void testStable() throws Exception {
		_mojo.execute();
		String first = Files.readString(_list);

		answer(output()
			.replace("3e671687-395b-41f5-a30f-a58921a69b79", "11111111-395b-41f5-a30f-a58921a69b79")
			.replace("2026-12-17T10:00:00.000Z", "2026-12-18T11:00:00.000Z")
			.replace("file:../shared", "file:/other/place/shared"));
		_mojo.execute();
		assertEquals(first, Files.readString(_list));
		assertFalse(first, first.contains("file:"));
		assertFalse(first, first.contains("timestamp"));
	}

	/** A module without runtime packages has no list, also if a previous build has written one. */
	@Test
	public void testNoRuntimePackages() throws Exception {
		_mojo.execute();
		assertTrue(Files.exists(_list));

		answer(output().replace("\"cdx:npm:package:path\", \"value\": \"node_modules",
			"\"" + NpmPackages.DEVELOPMENT_PROPERTY + "\", \"value\": \"true\" }, { \"name\": \"path\", \"value\": \""));
		_mojo.execute();
		assertFalse(Files.exists(_list));
	}

	/** The error message of npm is the one of the build. */
	@Test
	public void testNpmFailure() throws Exception {
		script("echo 'npm error code ESBOMPROBLEMS' >&2; exit 3");
		String message = failure();
		assertTrue(message, message.contains("exit code 3"));
		assertTrue(message, message.contains("npm error code ESBOMPROBLEMS"));
		assertFalse(Files.exists(_list));
	}

	/** An answer that is no valid list is rejected. */
	@Test
	public void testInvalidOutput() throws Exception {
		answer(output().replace("\"type\": \"library\"", "\"type\": \"unknown\""));
		failure();
		assertFalse(Files.exists(_list));
	}

	/** The message names the missing installation. */
	@Test
	public void testNotInstalled() throws Exception {
		Files.delete(_node);
		String message = failure();
		assertTrue(message, message.contains(_node.toString()));
	}

	/** npm must not find the <code>package.json</code> of a parent directory. */
	@Test
	public void testNoPackageJson() throws Exception {
		set("workingDirectory", _folder.newFolder("my module", "nested"));
		String message = failure();
		assertTrue(message, message.contains(NpmPackages.PACKAGE_JSON));
	}

	private String failure() {
		return assertThrows(MojoExecutionException.class, () -> _mojo.execute()).getMessage();
	}

	private Bom readList() throws IOException {
		return new SbomReader().read(Files.readAllBytes(_list), _list.toString());
	}

	private static List<String> refs(Bom bom) {
		return bom.getComponents().stream().map(Component::getBomRef).collect(Collectors.toList());
	}

	private static List<String> dependencies(Bom bom, String ref) {
		return bom.getDependencies().stream()
			.filter(dependency -> ref.equals(dependency.getRef()))
			.flatMap(dependency -> dependency.getDependencies().stream())
			.map(Dependency::getRef)
			.collect(Collectors.toList());
	}

	private void script(String command) throws IOException {
		Files.writeString(_node, "#!/bin/sh\n" + command + "\n");
		assertTrue(_node.toFile().setExecutable(true));
	}

	private void answer(String json) throws IOException {
		Files.writeString(_answer, json);
	}

	private static String output() throws IOException {
		try (InputStream in = TestCreateNpmLibraryList.class.getResourceAsStream(NPM_OUTPUT)) {
			return new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
	}

	private void set(String parameter, Object value) throws ReflectiveOperationException {
		Field field = CreateNpmLibraryList.class.getDeclaredField(parameter);
		field.setAccessible(true);
		field.set(_mojo, value);
	}

}
