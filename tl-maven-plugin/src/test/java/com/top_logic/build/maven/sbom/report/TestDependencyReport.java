/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import static com.top_logic.build.maven.sbom.report.ReportFixture.*;
import static org.junit.Assert.*;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Dependency;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import com.top_logic.build.maven.sbom.Library;
import com.top_logic.build.maven.sbom.LibraryCollection;
import com.top_logic.build.maven.sbom.SbomReader;
import com.top_logic.build.maven.sbom.SbomWriter;

/**
 * Test case for {@link DependencyReport} and {@link ModuleClassifier}.
 */
public class TestDependencyReport {

	/** Directory for the files written. */
	@Rule
	public TemporaryFolder _tmp = new TemporaryFolder();

	private final ReportFixture _fixture = new ReportFixture();

	private final Library _core = _fixture.module("core", true);

	private final Library _app = _fixture.module("app", true);

	private final Library _demo = _fixture.module("demo", false);

	private final Library _a = library("a", "1", "MIT");

	private final Library _b = library("b", "1", "MIT");

	private final Library _both = library("both", "1", "MIT");

	private final Library _test = library("test", "1", "MIT");

	private final Library _plugin = library("plugin", "1", "MIT");

	private final Library _tool = library("tool", "1", "GPL-3.0-only");

	private DependencyReport createReport() throws IOException {
		_fixture.kind(_plugin, LibraryKind.PLUGIN);
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, _a, _b), chain(_core, _both));
		_fixture.usage(Area.PRODUCTION, List.of(_app), chain(_app, _core, _a, _b), chain(_core, _both));
		_fixture.usage(Area.BUILD, List.of(_core), chain(_core, _a, _b), chain(_core, _both), chain(_core, _test));
		_fixture.usage(Area.BUILD, List.of(_app), chain(_app, _core, _a, _b), chain(_core, _both));
		_fixture.usage(Area.BUILD, List.of(_demo), chain(_demo, _app, _core, _a), chain(_demo, _test, _b));
		_fixture.usage(Area.BUILD, List.of(_core, _demo), chain(_plugin, _both, _tool));
		return _fixture.report();
	}

	/** A library used for both is delivered, and only in the bill of materials of the delivery. */
	@Test
	public void testAreas() throws IOException {
		DependencyReport report = createReport();
		assertEquals(List.of("lib:a", "lib:b", "lib:both"), names(report, Area.PRODUCTION));
		assertEquals(List.of("lib:plugin", "lib:test", "lib:tool"), names(report, Area.BUILD));

		assertEquals(Set.of("core", "app", "a", "b", "both"), contents(report, Area.PRODUCTION));
		assertEquals(Set.of("core", "app", "demo", "plugin", "test", "tool"), contents(report, Area.BUILD));
		assertEquals(List.of(), report.getProblems());
	}

	/** Usages name the modules and the shortest path. */
	@Test
	public void testUsages() throws IOException {
		DependencyReport report = createReport();

		LibraryEntry a = entry(report, "lib:a");
		assertTrue(a.isDirect());
		assertEquals(Set.of("core"), a.getDirectModules());
		assertEquals(Set.of("core", "app"), a.getModules());

		LibraryEntry b = entry(report, "lib:b");
		assertFalse(b.isDirect());
		assertEquals(Set.of("core", "app"), b.getModules());
		assertEquals(List.of("core", "lib:a 1", "lib:b 1"), b.getPath());

		LibraryEntry test = entry(report, "lib:test");
		assertEquals(Set.of("core", "demo"), test.getDirectModules());

		LibraryEntry plugin = entry(report, "lib:plugin");
		assertEquals(LibraryKind.PLUGIN, plugin.getKind());
		assertEquals(Set.of("core", "demo"), plugin.getDirectModules());

		LibraryEntry tool = entry(report, "lib:tool");
		assertFalse(tool.isDirect());
		assertEquals(LibraryKind.MAVEN, tool.getKind());
		assertEquals(List.of("core", "lib:plugin 1", "lib:both 1", "lib:tool 1"), tool.getPath());
	}

	/** The graph leads to a library that is only used through a delivered one. */
	@Test
	public void testDependenciesBehindDelivered() throws IOException {
		LibraryCollection build = createReport().getLibraries(Area.BUILD);
		assertEquals(List.of(_tool), List.copyOf(build.getDependencies(_plugin)));
		assertEquals(Set.of(_test, _plugin), Set.copyOf(build.getDependencies(_core)));
	}

	/** The documents are valid, complete and reproducible. */
	@Test
	public void testBillOfMaterials() throws IOException {
		DependencyReport report = createReport();
		for (Area area : Area.values()) {
			File file = write(report, area);
			Bom bom = new SbomReader().read(Files.readAllBytes(file.toPath()), file.getPath());
			Set<String> refs = bom.getDependencies().stream().map(Dependency::getRef).collect(Collectors.toSet());
			assertEquals(bom.getComponents().size() + 1, refs.size());
			for (Dependency dependency : bom.getDependencies()) {
				if (dependency.getDependencies() != null) {
					dependency.getDependencies().forEach(target -> assertTrue(refs.contains(target.getRef())));
				}
			}
			assertArrayEquals(Files.readAllBytes(file.toPath()), Files.readAllBytes(write(report, area).toPath()));
		}
	}

	private File write(DependencyReport report, Area area) throws IOException {
		File result = _tmp.newFile();
		new SbomWriter().write(result, report.getLibraries(area), null);
		return result;
	}

	/** The versions of a library with the modules using each one. */
	@Test
	public void testSeveralVersions() throws IOException {
		Library other = library("a", "2", "MIT");
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, _a), chain(_core, _b));
		_fixture.usage(Area.BUILD, List.of(_demo), chain(_demo, other), chain(_demo, _b));
		List<List<LibraryEntry>> versions = _fixture.report().getSeveralVersions();
		assertEquals(1, versions.size());
		assertEquals(List.of("1", "2"), versions.get(0).stream().map(LibraryEntry::getVersion).toList());
		assertEquals(List.of(Area.PRODUCTION, Area.BUILD),
			versions.get(0).stream().map(LibraryEntry::getArea).toList());
		assertEquals(Set.of("core"), versions.get(0).get(0).getModules());
		assertEquals(Set.of("demo"), versions.get(0).get(1).getModules());
	}

	/** Artifacts with different classifiers are one library, but separate components. */
	@Test
	public void testClassifiers() throws IOException {
		Library linux = library("a", "1", "MIT", "pkg:maven/lib/a@1?classifier=linux&type=jar");
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, _a), chain(_core, linux));
		DependencyReport report = _fixture.report();
		assertEquals(List.of("lib:a"), names(report, Area.PRODUCTION));
		assertEquals(2, report.getLibraries(Area.PRODUCTION).getLibraries().stream()
			.filter(library -> library.getCoordinates().equals(_a.getCoordinates())).count());
	}

	/** Libraries to examine are ordered by the category of their license. */
	@Test
	public void testCritical() throws IOException {
		_fixture.usage(Area.PRODUCTION, List.of(_core), chain(_core, _a), chain(_core, _tool),
			chain(_core, library("c", "1", "Foo")), chain(_core, library("d", "1", null)));
		_fixture.usage(Area.BUILD, List.of(_core), chain(_core, library("e", "1", "Foo")));
		assertEquals(List.of("lib:c", "lib:d", "lib:tool"),
			_fixture.report().getCriticalEntries().stream().map(LibraryEntry::getName).toList());
	}

	/** The patterns for modules that are not delivered. */
	@Test
	public void testClassifier() {
		ModuleClassifier classifier = new ModuleClassifier(List.of("de*", "test.group:core", "other:app", "x"));
		assertFalse(classifier.classify(Library.ofModule(model("demo"))).delivered());
		assertFalse(classifier.classify(Library.ofModule(model("core"))).delivered());
		assertTrue(classifier.classify(Library.ofModule(model("app"))).delivered());
		assertTrue(classifier.classify(Library.ofModule(model("xx"))).delivered());
		assertTrue(classifier.classify(Library.ofModule(model("my-demo"))).delivered());
		assertEquals(List.of("other:app", "x"), classifier.getUnmatched());
	}

	private static List<String> names(DependencyReport report, Area area) {
		return report.getEntries(area).stream().map(LibraryEntry::getName).toList();
	}

	private static Set<String> contents(DependencyReport report, Area area) {
		return report.getLibraries(area).getLibraries().stream()
			.map(library -> library.getComponent().getName())
			.collect(Collectors.toSet());
	}

	private static LibraryEntry entry(DependencyReport report, String name) {
		return report.getEntries().stream().filter(entry -> entry.getName().equals(name)).findFirst().get();
	}

}
