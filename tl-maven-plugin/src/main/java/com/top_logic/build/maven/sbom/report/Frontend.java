/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.apache.maven.model.Plugin;
import org.apache.maven.model.PluginExecution;
import org.apache.maven.project.MavenProject;
import org.codehaus.plexus.util.xml.Xpp3Dom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.ExternalReference;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

import com.top_logic.build.maven.sbom.NpmPackages;

/**
 * A directory of a module in which the <code>frontend-maven-plugin</code> runs npm.
 *
 * @param workingDirectory
 *        The directory with the {@link NpmPackages#PACKAGE_JSON}.
 * @param installDirectory
 *        The directory Node and npm are installed into.
 * @param nodeVersion
 *        The version of Node, <code>null</code> if not configured.
 */
record Frontend(File workingDirectory, File installDirectory, String nodeVersion) {

	private static final String FRONTEND_PLUGIN = "com.github.eirslett:frontend-maven-plugin";

	private static final String WORKING_DIRECTORY = "workingDirectory";

	private static final String INSTALL_DIRECTORY = "installDirectory";

	private static final String NODE_VERSION = "nodeVersion";

	private static final String NODE_MODULES = "node_modules";

	private static final String NPM_PACKAGE = "node/node_modules/npm/" + NpmPackages.PACKAGE_JSON;

	/** Keys of {@link NpmPackages#PACKAGE_JSON} with required packages. */
	private static final List<String> DEPENDENCY_KEYS =
		List.of("dependencies", "devDependencies", "optionalDependencies", "peerDependencies");

	/**
	 * The directories configured in the given module.
	 */
	static List<Frontend> of(MavenProject project) {
		Plugin plugin = project.getPlugin(FRONTEND_PLUGIN);
		if (plugin == null) {
			return List.of();
		}
		List<Object> configurations = new ArrayList<>();
		for (PluginExecution execution : plugin.getExecutions()) {
			configurations.add(execution.getConfiguration());
		}
		if (configurations.isEmpty()) {
			configurations.add(plugin.getConfiguration());
		}

		List<Frontend> result = new ArrayList<>();
		Set<File> directories = new TreeSet<>();
		for (Object configuration : configurations) {
			File working = directory(project, configuration, WORKING_DIRECTORY, project.getBasedir());
			if (directories.add(working)) {
				result.add(new Frontend(working, directory(project, configuration, INSTALL_DIRECTORY, working),
					value(configuration, NODE_VERSION)));
			}
		}
		return result;
	}

	private static File directory(MavenProject project, Object configuration, String name, File defaultValue) {
		String value = value(configuration, name);
		if (value == null) {
			return defaultValue;
		}
		File file = new File(value);
		return (file.isAbsolute() ? file.toPath() : project.getBasedir().toPath().resolve(value)).normalize().toFile();
	}

	private static String value(Object configuration, String name) {
		Xpp3Dom child = configuration instanceof Xpp3Dom dom ? dom.getChild(name) : null;
		return child == null || child.getValue() == null || child.getValue().isBlank() ? null
			: child.getValue().trim();
	}

	/**
	 * Whether the module requires any package.
	 */
	boolean hasDependencies() throws IOException {
		File description = new File(workingDirectory, NpmPackages.PACKAGE_JSON);
		if (!description.isFile()) {
			return false;
		}
		JsonObject json = read(description);
		return DEPENDENCY_KEYS.stream()
			.anyMatch(key -> json.has(key) && json.get(key).isJsonObject() && json.getAsJsonObject(key).size() > 0);
	}

	private static JsonObject read(File file) throws IOException {
		try (Reader in = Files.newBufferedReader(file.toPath(), StandardCharsets.UTF_8)) {
			return JsonParser.parseReader(in).getAsJsonObject();
		} catch (JsonParseException | IllegalStateException ex) {
			throw new IOException("Cannot read '" + file + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * Node and the version of npm installed with it.
	 */
	List<Component> getTools() throws IOException {
		List<Component> result = new ArrayList<>();
		if (nodeVersion != null) {
			String version = nodeVersion.startsWith("v") ? nodeVersion.substring(1) : nodeVersion;
			result.add(tool("node", version, "pkg:generic/node@" + version, "MIT", "OpenJS Foundation",
				"https://nodejs.org/"));
		}
		File npm = new File(installDirectory, NPM_PACKAGE);
		if (npm.isFile()) {
			String version = read(npm).get("version").getAsString();
			result.add(tool("npm", version, "pkg:npm/npm@" + version, "Artistic-2.0", "GitHub Inc.",
				"https://docs.npmjs.com/"));
		}
		return result;
	}

	private static Component tool(String name, String version, String purl, String licenseId, String publisher,
			String url) {
		License license = new License();
		license.setId(licenseId);
		LicenseChoice licenses = new LicenseChoice();
		licenses.addLicense(license);

		ExternalReference website = new ExternalReference();
		website.setType(ExternalReference.Type.WEBSITE);
		website.setUrl(url);

		Component result = new Component();
		result.setType(Component.Type.APPLICATION);
		result.setName(name);
		result.setVersion(version);
		result.setPurl(purl);
		result.setPublisher(publisher);
		result.setLicenses(licenses);
		result.addExternalReference(website);
		return result;
	}

	/**
	 * The directories of the given module that declare required packages, but are unknown to the Maven
	 * build.
	 *
	 * @param known
	 *        The directories of the Maven build.
	 */
	static List<File> findOthers(MavenProject project, List<Frontend> known) throws IOException {
		Set<File> knownDirectories = new TreeSet<>();
		known.forEach(frontend -> knownDirectories.add(frontend.workingDirectory()));
		List<File> result = new ArrayList<>();
		Path root = project.getBasedir().toPath();
		Path target = Path.of(project.getBuild().getDirectory());
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
				String name = directory.getFileName().toString();
				boolean otherModule = !directory.equals(root) && Files.exists(directory.resolve("pom.xml"));
				return directory.equals(target) || name.equals(NODE_MODULES) || otherModule
					|| (name.startsWith(".") && !directory.equals(root)) ? FileVisitResult.SKIP_SUBTREE
						: FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
				File directory = file.getParent().toFile();
				if (file.getFileName().toString().equals(NpmPackages.PACKAGE_JSON)
					&& !knownDirectories.contains(directory)
					&& new Frontend(directory, directory, null).hasDependencies()) {
					result.add(directory);
				}
				return FileVisitResult.CONTINUE;
			}
		});
		Collections.sort(result);
		return result;
	}

}
