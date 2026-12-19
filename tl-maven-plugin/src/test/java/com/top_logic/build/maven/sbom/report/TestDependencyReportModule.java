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
import org.apache.maven.model.PluginConfiguration;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.model.Profile;
import org.apache.maven.model.io.xpp3.MavenXpp3Reader;
import org.codehaus.plexus.util.xml.pull.XmlPullParserException;
import org.junit.Assume;
import org.junit.Test;

/**
 * Test of the POMs of the engine modules that create or list data for the dependency report.
 */
public class TestDependencyReportModule {

	private static final String REPORT_MODULE = "tl-dependency-report";

	private static final String REPORT_PROFILE = "dependency-report";

	private static final String POM = "pom.xml";

	private static final String PLUGIN = "tl-maven-plugin";

	/**
	 * Maven builds all modules of the engine before the one with the report, also in a parallel build:
	 * its dependencies lead to all of them.
	 */
	@Test
	public void testBuiltLast() throws Exception {
		Map<String, Model> modules = readModules();
		Profile profile = reportProfile(modules);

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

	/**
	 * Each module the profile of the report module depends on is part of the build.
	 *
	 * <p>
	 * Otherwise, the release fails, because Maven cannot resolve the dependency on a module that is
	 * not built.
	 * </p>
	 */
	@Test
	public void testNoUnknownModules() throws Exception {
		Map<String, Model> modules = readModules();
		Profile profile = reportProfile(modules);

		Set<String> unknown = new TreeSet<>(dependencies(profile));
		unknown.removeAll(modules.keySet());
		assertEquals("Remove the dependencies on these modules from the profile '" + REPORT_PROFILE + "' of '"
			+ REPORT_MODULE + "', they are not part of the build.", Set.of(), unknown);
	}

	private static Profile reportProfile(Map<String, Model> modules) {
		Model report = modules.get(REPORT_MODULE);
		assertNotNull("The module is not part of the build.", report);
		return report.getProfiles().stream()
			.filter(candidate -> REPORT_PROFILE.equals(candidate.getId()))
			.findFirst()
			.orElseThrow();
	}

	/**
	 * Each execution of the plugin names its phase.
	 *
	 * <p>
	 * Otherwise, Maven loads the plugin to find out its default phase, also for <code>validate</code>.
	 * This fails in a workspace in which the plugin has not been built yet.
	 * </p>
	 */
	@Test
	public void testPhases() throws Exception {
		Set<String> missing = new TreeSet<>();
		for (Model module : readModules().values()) {
			if (module.getBuild() != null) {
				checkPhases(missing, module, module.getBuild());
			}
			for (Profile profile : module.getProfiles()) {
				if (profile.getBuild() != null) {
					checkPhases(missing, module, profile.getBuild());
				}
			}
		}
		assertEquals("Add a <phase> to these executions of the " + PLUGIN + ".", Set.of(), missing);
	}

	private static void checkPhases(Set<String> missing, Model module, PluginConfiguration build) {
		List<Plugin> plugins = new ArrayList<>(build.getPlugins());
		if (build.getPluginManagement() != null) {
			plugins.addAll(build.getPluginManagement().getPlugins());
		}
		for (Plugin plugin : plugins) {
			if (PLUGIN.equals(plugin.getArtifactId())) {
				for (PluginExecution execution : plugin.getExecutions()) {
					if (!execution.getGoals().isEmpty() && execution.getPhase() == null) {
						missing.add(module.getArtifactId() + ": " + execution.getId());
					}
				}
			}
		}
	}

	private static List<String> dependencies(ModelBase model) {
		return model.getDependencies().stream().map(Dependency::getArtifactId).toList();
	}

	private static Map<String, Model> readModules() throws IOException, XmlPullParserException {
		Path workspace = Path.of("").toAbsolutePath().getParent();
		Assume.assumeTrue("Requires the sources of all modules.",
			Files.exists(workspace.resolve(REPORT_MODULE).resolve(POM)));

		Map<String, Model> modules = new LinkedHashMap<>();
		readModules(modules, workspace);
		return modules;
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
