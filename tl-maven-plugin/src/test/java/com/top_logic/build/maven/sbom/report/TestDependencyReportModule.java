/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import static org.junit.Assert.*;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import org.apache.maven.model.Dependency;
import org.apache.maven.model.Model;
import org.apache.maven.model.ModelBase;
import org.apache.maven.model.Plugin;
import org.apache.maven.model.Profile;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;
import org.junit.Assume;
import org.junit.Test;

/**
 * Test of the module of the engine that publishes the dependency report with a release.
 */
public class TestDependencyReportModule {

	private static final String REPORT_MODULE = "tl-dependency-report";

	private static final String REPORT_PROFILE = "dependency-report";

	private static final String POM = "pom.xml";

	/**
	 * Maven builds all modules of the engine before the one with the report, also in a parallel build:
	 * its dependencies lead to all of them.
	 */
	@Test
	public void testBuiltLast() throws Exception {
		Path workspace = Path.of("").toAbsolutePath().getParent();
		Assume.assumeTrue("Requires the sources of all modules.",
			Files.exists(workspace.resolve(REPORT_MODULE).resolve(POM)));

		Map<String, Model> modules = new LinkedHashMap<>();
		readModules(modules, workspace);
		Model report = modules.get(REPORT_MODULE);
		assertNotNull("The module is not part of the build.", report);
		Profile profile = report.getProfiles().stream()
			.filter(candidate -> REPORT_PROFILE.equals(candidate.getId()))
			.findFirst()
			.orElseThrow();

		Set<String> missing = new TreeSet<>(modules.keySet());
		missing.remove(REPORT_MODULE);
		Deque<String> pending = new ArrayDeque<>(dependencies(profile));
		while (!pending.isEmpty()) {
			String name = pending.remove();
			if (missing.remove(name)) {
				Model module = modules.get(name);
				if (module.getParent() != null) {
					pending.add(module.getParent().getArtifactId());
				}
				pending.addAll(dependencies(module));
				if (module.getBuild() != null) {
					module.getBuild().getPlugins().stream().map(Plugin::getArtifactId).forEach(pending::add);
				}
			}
		}
		assertEquals("Add a dependency on each of these modules to the profile '" + REPORT_PROFILE + "' of '"
			+ REPORT_MODULE + "'.", Set.of(), missing);
	}

	private static List<String> dependencies(ModelBase model) {
		return model.getDependencies().stream().map(Dependency::getArtifactId).toList();
	}

	private static void readModules(Map<String, Model> modules, Path directory)
			throws IOException, XmlPullParserException {
		Model model;
		try (InputStream in = Files.newInputStream(directory.resolve(POM))) {
			model = new MavenXpp3Reader().read(in);
		}
		if (modules.putIfAbsent(model.getArtifactId(), model) != null) {
			return;
		}
		List<String> children = new ArrayList<>(model.getModules());
		model.getProfiles().forEach(profile -> children.addAll(profile.getModules()));
		for (String child : children) {
			readModules(modules, directory.resolve(child).normalize());
		}
	}

}
