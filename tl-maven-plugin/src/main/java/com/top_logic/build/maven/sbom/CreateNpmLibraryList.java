/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;

/**
 * Maven goal that writes the list of the NPM packages a module ships to the folder
 * <code>META-INF/tl-libraries</code> of its classes directory.
 *
 * <p>
 * An application containing the module shows the packages in its version information, see the goal
 * <code>create-version-info</code>.
 * </p>
 *
 * <p>
 * The packages must be installed before, using Node and npm from the
 * <code>frontend-maven-plugin</code>.
 * </p>
 */
@Mojo(name = "npm-libraries", requiresProject = true, threadSafe = true, defaultPhase = LifecyclePhase.PROCESS_RESOURCES)
public class CreateNpmLibraryList extends AbstractMojo {

	/** Default of the parameter {@link #listName}. */
	public static final String DEFAULT_LIST_NAME = "npm";

	/**
	 * The directory with the <code>package.json</code>, the same as in the configuration of the
	 * <code>frontend-maven-plugin</code>.
	 */
	@Parameter(defaultValue = "${project.basedir}")
	private File workingDirectory;

	/**
	 * The directory Node and npm are installed into, the same as in the configuration of the
	 * <code>frontend-maven-plugin</code>. By default, the {@link #workingDirectory}.
	 */
	@Parameter(property = "tl.node.installDirectory")
	private File installDirectory;

	/**
	 * Whether to list the packages that are only required to build and test the module, too. By
	 * default, only the packages required at runtime are listed.
	 */
	@Parameter(defaultValue = "false")
	private boolean includeDevelopment;

	/**
	 * The directory to write the folder with the list to.
	 */
	@Parameter(defaultValue = "${project.build.outputDirectory}")
	private File outputDirectory;

	/**
	 * Name of the list without suffix. A module with more than one <code>package.json</code> needs a
	 * different name for each of them.
	 */
	@Parameter(defaultValue = DEFAULT_LIST_NAME)
	private String listName;

	/**
	 * Whether to do nothing. The property is the one that skips npm in the
	 * <code>frontend-maven-plugin</code>.
	 */
	@Parameter(property = "skip.npm", defaultValue = "false")
	private boolean skip;

	@Override
	public void execute() throws MojoExecutionException {
		if (skip) {
			getLog().info("Skipping the list of NPM packages.");
			return;
		}
		try {
			NpmPackages packages =
				NpmPackages.load(workingDirectory, installDirectory != null ? installDirectory : workingDirectory);
			if (!includeDevelopment) {
				packages.removeDevelopmentPackages();
			}
			write(packages);
		} catch (IOException ex) {
			throw new MojoExecutionException("Cannot list the NPM packages: " + ex.getMessage(), ex);
		}
	}

	private void write(NpmPackages packages) throws IOException {
		Path list = outputDirectory.toPath().resolve(SbomReader.SBOM_FOLDER).resolve(listName + SbomReader.SBOM_SUFFIX);
		int count = packages.getPackages().size();
		if (count == 0) {
			Files.deleteIfExists(list);
			getLog().info("The module ships no NPM packages.");
			return;
		}
		byte[] json = packages.toJson().getBytes(StandardCharsets.UTF_8);
		new SbomReader().read(json, list.toString());
		Files.createDirectories(list.getParent());
		Files.write(list, json);
		getLog().info("Listed " + count + " NPM packages in " + list);
	}

}
