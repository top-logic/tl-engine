/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.codehaus.plexus.util.Os;
import org.cyclonedx.exception.GeneratorException;
import org.cyclonedx.generators.BomGeneratorFactory;
import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.Dependency;
import org.cyclonedx.model.ExternalReference;
import org.cyclonedx.model.Metadata;
import org.cyclonedx.model.Property;

/**
 * The NPM packages installed for a <code>package.json</code>, as reported by <code>npm sbom</code>.
 *
 * <p>
 * The packages must be installed: The lock file alone has neither their authors nor their
 * descriptions and websites.
 * </p>
 */
public class NpmPackages {

	/** File describing the packages a directory requires. */
	public static final String PACKAGE_JSON = "package.json";

	/**
	 * {@link Property} npm adds to a package that is installed only because of development
	 * dependencies.
	 */
	public static final String DEVELOPMENT_PROPERTY = "cdx:npm:package:development";

	/** Directory the <code>frontend-maven-plugin</code> creates in its installation directory. */
	private static final String NODE_DIRECTORY = "node";

	/** Entry point of npm relative to the {@link #NODE_DIRECTORY}. */
	private static final String NPM_SCRIPT = "node_modules/npm/bin/npm-cli.js";

	private static final String NODE_EXECUTABLE = "node";

	private static final String NODE_EXECUTABLE_WINDOWS = "node.exe";

	/**
	 * Arguments of npm.
	 *
	 * <p>
	 * All packages are requested, independent of the npm configuration of the user. <code>--omit
	 * dev</code> is of no use: It omits each package that some development dependency uses, even if a
	 * runtime dependency requires it as well.
	 * </p>
	 */
	private static final List<String> SBOM_ARGUMENTS = List.of("sbom", "--sbom-format", "cyclonedx",
		"--include", "dev", "--include", "optional", "--include", "peer");

	/** Vendor npm notes for itself in the tools that created a document. */
	private static final String NPM_VENDOR = "npm";

	private static final String LOCAL_FILE_SCHEME = "file";

	private final Bom _bom;

	/**
	 * Creates {@link NpmPackages}.
	 *
	 * @param bom
	 *        The output of <code>npm sbom</code>.
	 */
	NpmPackages(Bom bom) {
		_bom = bom;
		getPackages().forEach(NpmAuthors::adjust);
	}

	/**
	 * Whether the given document names npm as the tool that created it.
	 */
	@SuppressWarnings("deprecation") // The only form of the version of the specification npm uses.
	static boolean isCreatedByNpm(Bom bom) {
		Metadata metadata = bom.getMetadata();
		return metadata != null && metadata.getTools() != null
			&& metadata.getTools().stream().anyMatch(tool -> NPM_VENDOR.equals(tool.getVendor()));
	}

	/**
	 * Asks npm for the packages installed in the given directory.
	 *
	 * @param workingDirectory
	 *        The directory with the {@link #PACKAGE_JSON}.
	 * @param installDirectory
	 *        The directory the <code>frontend-maven-plugin</code> has installed Node and npm into.
	 * @throws IOException
	 *         If npm is not installed or fails. The message contains the output of npm.
	 */
	public static NpmPackages load(File workingDirectory, File installDirectory) throws IOException {
		if (!new File(workingDirectory, PACKAGE_JSON).isFile()) {
			// Otherwise, npm would look in the parent directories.
			throw new IOException("There is no '" + PACKAGE_JSON + "' in '" + workingDirectory + "'.");
		}
		String source = "npm sbom in " + workingDirectory;
		byte[] json = npm(workingDirectory, installDirectory, SBOM_ARGUMENTS);
		return new NpmPackages(new SbomReader().parse(json, source));
	}

	private static byte[] npm(File workingDirectory, File installDirectory, List<String> arguments)
			throws IOException {
		File nodeDirectory = new File(installDirectory, NODE_DIRECTORY);
		File node = new File(nodeDirectory,
			Os.isFamily(Os.FAMILY_WINDOWS) ? NODE_EXECUTABLE_WINDOWS : NODE_EXECUTABLE);
		File npm = new File(nodeDirectory, NPM_SCRIPT);
		for (File required : new File[] { node, npm }) {
			if (!required.isFile()) {
				throw new IOException("Node and npm are not installed, '" + required + "' is missing. The "
					+ "frontend-maven-plugin must install them into '" + installDirectory + "' before.");
			}
		}

		List<String> command = new ArrayList<>(List.of(node.getAbsolutePath(), npm.getAbsolutePath()));
		command.addAll(arguments);
		Path errors = Files.createTempFile("npm", ".log");
		try {
			Process process = new ProcessBuilder(command)
				.directory(workingDirectory)
				.redirectError(errors.toFile())
				.start();
			process.getOutputStream().close();
			byte[] output = process.getInputStream().readAllBytes();
			int exitCode = process.waitFor();
			if (exitCode != 0) {
				throw new IOException("npm " + String.join(" ", arguments) + " in '" + workingDirectory
					+ "' failed with exit code " + exitCode + ":\n"
					+ new String(Files.readAllBytes(errors), StandardCharsets.UTF_8).trim());
			}
			return output;
		} catch (InterruptedException ex) {
			Thread.currentThread().interrupt();
			throw new IOException("Interrupted while running npm in '" + workingDirectory + "'.", ex);
		} finally {
			Files.delete(errors);
		}
	}

	/**
	 * Removes the packages that are installed for the development only.
	 */
	public void removeDevelopmentPackages() {
		List<Component> runtime = new ArrayList<>();
		Set<String> refs = new HashSet<>();
		for (Component component : getPackages()) {
			if (!isDevelopment(component)) {
				runtime.add(component);
				refs.add(component.getBomRef());
			}
		}
		_bom.setComponents(runtime);

		List<Dependency> dependencies = new ArrayList<>();
		String root = _bom.getMetadata().getComponent().getBomRef();
		for (Dependency dependency : _bom.getDependencies()) {
			if (!refs.contains(dependency.getRef()) && !dependency.getRef().equals(root)) {
				continue;
			}
			Dependency result = new Dependency(dependency.getRef());
			if (dependency.getDependencies() != null) {
				dependency.getDependencies().stream()
					.filter(target -> refs.contains(target.getRef()))
					.forEach(result::addDependency);
			}
			dependencies.add(result);
		}
		_bom.setDependencies(dependencies);
	}

	/**
	 * Whether there are packages that are not only installed for the development.
	 */
	public boolean hasRuntimePackages() {
		return getPackages().stream().anyMatch(component -> !isDevelopment(component));
	}

	private static boolean isDevelopment(Component component) {
		List<Property> properties = component.getProperties();
		return properties != null && properties.stream()
			.anyMatch(property -> DEVELOPMENT_PROPERTY.equals(property.getName())
				&& Boolean.parseBoolean(property.getValue()));
	}

	/**
	 * The packages with the dependencies between them.
	 */
	public LibraryList toList() throws IOException {
		return SbomReader.createList(_bom, NPM_VENDOR);
	}

	/**
	 * The packages with their metadata.
	 */
	public List<Component> getPackages() {
		List<Component> result = _bom.getComponents();
		return result == null ? List.of() : result;
	}

	/**
	 * The packages with their dependencies as CycloneDX JSON document.
	 *
	 * <p>
	 * The same installed packages produce the same document: It has neither a serial number nor a
	 * timestamp, and no addresses of local files.
	 * </p>
	 *
	 * <p>
	 * npm copies the address of a repository from the <code>package.json</code> of the package, even
	 * if it is a short form that is no URL (<code>user/project</code>). Such an address is left out.
	 * </p>
	 */
	public String toJson() throws IOException {
		_bom.setSerialNumber(null);
		_bom.getMetadata().setTimestamp(null);
		for (Component component : getPackages()) {
			List<ExternalReference> references = component.getExternalReferences();
			if (references != null) {
				component.setExternalReferences(
					references.stream().filter(reference -> isPublicAddress(reference.getUrl())).toList());
			}
		}
		try {
			return BomGeneratorFactory.createJson(SbomWriter.SPEC_VERSION, _bom).toJsonString();
		} catch (GeneratorException ex) {
			throw new IOException("Cannot create the list of NPM packages: " + ex.getMessage(), ex);
		}
	}

	private static boolean isPublicAddress(String url) {
		try {
			URI uri = new URI(url);
			return uri.isAbsolute() && !LOCAL_FILE_SCHEME.equals(uri.getScheme());
		} catch (URISyntaxException ex) {
			return false;
		}
	}

}
