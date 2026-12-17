/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import org.cyclonedx.model.Component;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.resolution.ArtifactResolutionException;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Test case for {@link EarlierSbom}.
 */
public class TestEarlierSbom {

	private static final String COORDINATES = "my.group:my-report:json:production:1.0";

	/** Directory of the project. */
	@Rule
	public final TemporaryFolder _folder = new TemporaryFolder();

	private final List<Problem> _problems = new ArrayList<>();

	private File _file;

	private EarlierSbom _earlier;

	@Before
	public void setUp() throws IOException {
		_file = _folder.newFile("earlier.json");
		write("{ \"bomFormat\": \"CycloneDX\", \"specVersion\": \"1.6\", \"version\": 1, \"components\": ["
			+ "{ \"type\": \"library\", \"name\": \"a\", \"version\": \"1\" }] }");
		_earlier = new EarlierSbom(_folder.getRoot(), this::resolve, _problems::add);
	}

	private File resolve(Artifact artifact) throws ArtifactResolutionException {
		if (COORDINATES.equals(artifact.toString())) {
			return _file;
		}
		throw new ArtifactResolutionException(List.of(), "Could not find " + artifact);
	}

	/** A file relative to the project, its absolute name, and the coordinates of an artifact. */
	@Test
	public void testExisting() throws IOException {
		for (String previous : List.of(_file.getName(), _file.getPath(), " " + COORDINATES + " ")) {
			List<Component> components = _earlier.read(previous);
			assertEquals(previous, 1, components.size());
			assertEquals("a", components.get(0).getName());
		}
		assertEquals(List.of(), _problems);
	}

	/** Without earlier document, there is nothing to note. */
	@Test
	public void testNone() throws IOException {
		assertNull(_earlier.read(null));
		assertNull(_earlier.read(" "));
		assertEquals(List.of(), _problems);
	}

	/** A document that does not exist is a problem of the report, but no error. */
	@Test
	public void testMissing() throws IOException {
		assertNull(_earlier.read("my.group:my-report:json:production:0.9"));
		assertNull(_earlier.read("target/missing.json"));

		assertEquals(2, _problems.size());
		assertEquals("my.group:my-report:json:production:0.9", _problems.get(0).subject());
		assertTrue(_problems.get(0).message(), _problems.get(0).message().contains("Could not find"));
		assertEquals("target/missing.json", _problems.get(1).subject());
		assertTrue(_problems.get(1).message(), _problems.get(1).message().contains("neither an existing file"));
	}

	/** A file without valid content is an error. */
	@Test
	public void testInvalid() throws IOException {
		write("{ \"name\": \"a\" }");
		for (String previous : List.of(_file.getName(), COORDINATES)) {
			assertThrows(IOException.class, () -> _earlier.read(previous));
		}
	}

	private void write(String json) throws IOException {
		Files.writeString(_file.toPath(), json);
	}

}
