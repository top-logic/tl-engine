/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import static org.junit.Assert.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.cyclonedx.model.Component;
import org.junit.Assume;
import org.junit.Test;

import com.github.packageurl.PackageURL;

/**
 * Test of the hand-maintained lists of libraries ({@link SbomReader#SBOM_FOLDER}) that the modules
 * of the workspace ship in their sources.
 *
 * <p>
 * Each library must have a version, a package URL with a version, and a license. Only an entry stating
 * what could not be determined ({@link Library#UNDETERMINED_PROPERTY}) may lack any of them.
 * </p>
 */
public class TestLibraryLists {

	/** Source folders whose resources are part of the jar of a module. */
	private static final List<String> SOURCE_FOLDERS = List.of("src/main/java", "src/main/resources");

	/** File of the workspace containing the modules of the engine. */
	private static final String ENGINE_AGGREGATOR = "tl-parent-engine/pom.xml";

	/** All lists in the workspace are valid and complete. */
	@Test
	public void testLists() throws IOException {
		Path workspace = Path.of("").toAbsolutePath().getParent();
		Assume.assumeTrue("Requires the sources of all modules.",
			Files.exists(workspace.resolve(ENGINE_AGGREGATOR)));

		int lists = 0;
		List<String> problems = new ArrayList<>();
		for (Path module : children(workspace)) {
			for (String sources : SOURCE_FOLDERS) {
				for (Path list : children(module.resolve(sources).resolve(SbomReader.SBOM_FOLDER))) {
					lists++;
					problems.addAll(check(Files.readAllBytes(list), workspace.relativize(list).toString()));
				}
			}
		}
		assertTrue("No list found in '" + workspace + "'.", lists > 0);
		assertEquals("", String.join("\n", problems));
	}

	/** Each kind of missing information is reported. */
	@Test
	public void testProblems() {
		String purl = "\"purl\": \"pkg:npm/a@1.0\"";
		String version = "\"version\": \"1.0\"";
		String license = "\"licenses\": [{ \"license\": { \"id\": \"MIT\" } }]";

		assertProblems(0, purl, version, license);
		assertProblems(1, purl, version);
		assertProblems(1, purl, license);
		assertProblems(1, version, license);
		assertProblems(1, "\"purl\": \"pkg:npm/a\"", version, license);
		assertProblems(1, "\"purl\": \"pkg:npm/a@2.0\"", version, license);
		assertProblems(1, purl, version, "\"licenses\": []");
		assertProblems(1, purl, version, "\"licenses\": [{ \"license\": { \"id\": \"My License\" } }]");
		assertProblems(1, purl, version, license, "\"components\": [{ \"type\": \"library\", \"name\": \"b\", "
			+ "\"purl\": \"pkg:npm/b@1.0\", \"version\": \"1.0\" }]");
	}

	/** An entry may lack information only if it states what could not be determined. */
	@Test
	public void testUndetermined() {
		assertProblems(3, "\"version\": \"\"");
		assertProblems(0, undetermined("No origin, version and license found."));
		assertProblems(0, undetermined("No version found."), "\"purl\": \"pkg:npm/a\"");
		assertProblems(1, undetermined(" "));
		assertProblems(1, undetermined("No license found."), "\"purl\": \"pkg:npm/a@2.0\"", "\"version\": \"1.0\"");
	}

	private static String undetermined(String reason) {
		return "\"properties\": [{ \"name\": \"" + Library.UNDETERMINED_PROPERTY + "\", \"value\": \"" + reason
			+ "\" }]";
	}

	/** A file that is ignored because of its name is reported. */
	@Test
	public void testName() {
		assertEquals(1, check(list(""), "list.json").size());
	}

	private static void assertProblems(int expected, String... properties) {
		List<String> problems = check(
			list("{ \"type\": \"library\", \"name\": \"a\", " + String.join(", ", properties) + " }"),
			"list" + SbomReader.SBOM_SUFFIX);
		assertEquals(problems.toString(), expected, problems.size());
	}

	private static byte[] list(String components) {
		return ("{ \"bomFormat\": \"CycloneDX\", \"specVersion\": \"1.7\", \"version\": 1, \"components\": ["
			+ components + "] }").getBytes(StandardCharsets.UTF_8);
	}

	private static List<String> check(byte[] json, String source) {
		List<String> problems = new ArrayList<>();
		if (!source.endsWith(SbomReader.SBOM_SUFFIX)) {
			problems.add(source + ": The name does not end in '" + SbomReader.SBOM_SUFFIX + "'.");
			return problems;
		}
		try {
			check(problems, new SbomReader().read(json, source).getComponents(), source);
		} catch (IOException ex) {
			problems.add(ex.getMessage());
		}
		return problems;
	}

	private static void check(List<String> problems, List<Component> components, String source) {
		if (components == null) {
			return;
		}
		for (Component component : components) {
			String prefix = source + ": " + component.getName() + ": ";
			String version = component.getVersion();
			PackageURL purl = PackageUrls.parse(component.getPurl());
			if (purl != null && PackageURL.StandardTypes.NPM.equals(purl.getType()) && !Library.isBlank(version)
				&& !Library.isBlank(purl.getVersion()) && !version.equals(purl.getVersion())) {
				problems.add(prefix + "Version " + version + ", but package URL '" + purl + "'.");
			}
			String undetermined = Library.getUndetermined(component);
			if (undetermined != null) {
				if (undetermined.isBlank()) {
					problems.add(prefix + "No explanation in '" + Library.UNDETERMINED_PROPERTY + "'.");
				}
			} else {
				checkComplete(problems, component, purl, prefix);
			}
			check(problems, component.getComponents(), source);
		}
	}

	private static void checkComplete(List<String> problems, Component component, PackageURL purl, String prefix) {
		if (Library.isBlank(component.getVersion())) {
			problems.add(prefix + "No version.");
		}
		if (purl == null) {
			problems.add(prefix + "No package URL.");
		} else if (Library.isBlank(purl.getVersion())) {
			problems.add(prefix + "No version in the package URL.");
		}
		if (!Library.hasLicense(component)) {
			problems.add(prefix + "No license.");
		}
	}

	private static List<Path> children(Path directory) throws IOException {
		if (!Files.isDirectory(directory)) {
			return List.of();
		}
		try (Stream<Path> files = Files.list(directory)) {
			return files.sorted().collect(Collectors.toList());
		}
	}

}
