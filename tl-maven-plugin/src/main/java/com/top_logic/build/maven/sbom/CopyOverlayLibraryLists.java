/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import org.apache.maven.execution.MavenSession;
import org.apache.maven.model.Dependency;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.Component;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.project.MavenProject;
import org.eclipse.aether.RepositorySystem;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.resolution.ArtifactRequest;
import org.eclipse.aether.resolution.ArtifactResolutionException;

/**
 * Maven goal for a module that packs the web fragments of other modules as overlays into its own one:
 * copies the lists of the libraries these modules ship to the folder <code>META-INF/tl-libraries</code> of
 * its classes directory.
 *
 * <p>
 * An application depends on this module only, the modules of the overlays have the scope
 * <code>provided</code>. Without the copies, the libraries in their scripts would be missing in the
 * version information of the application.
 * </p>
 *
 * <p>
 * The overlays are the dependencies of type <code>war</code> with the classifier
 * <code>web-fragment</code>. Their lists are read from the jar of the same module.
 * </p>
 */
@Mojo(name = "overlay-libraries", requiresProject = true, threadSafe = true, defaultPhase = LifecyclePhase.PROCESS_RESOURCES)
public class CopyOverlayLibraryLists extends AbstractMojo {

	private static final String FRAGMENT_TYPE = "war";

	private static final String FRAGMENT_CLASSIFIER = "web-fragment";

	private static final String JAR_EXTENSION = "jar";

	/** Separator between the module and the name of its list in the name of the copy. */
	private static final String MODULE_SEPARATOR = "-";

	@Parameter(defaultValue = "${project}", readonly = true, required = true)
	private MavenProject project;

	@Parameter(defaultValue = "${session}", readonly = true, required = true)
	private MavenSession session;

	/**
	 * The directory to write the folder with the lists to.
	 */
	@Parameter(defaultValue = "${project.build.outputDirectory}")
	private File outputDirectory;

	@Component
	private RepositorySystem repositorySystem;

	@Override
	public void execute() throws MojoExecutionException {
		boolean found = false;
		for (Dependency dependency : project.getDependencies()) {
			if (FRAGMENT_TYPE.equals(dependency.getType()) && FRAGMENT_CLASSIFIER.equals(dependency.getClassifier())) {
				found = true;
				try {
					copyLists(dependency.getArtifactId(), resolveJar(dependency));
				} catch (IOException | ArtifactResolutionException ex) {
					throw new MojoExecutionException("Cannot copy the lists of libraries of '"
						+ dependency.getArtifactId() + "': " + ex.getMessage(), ex);
				}
			}
		}
		if (!found) {
			throw new MojoExecutionException("The module has no dependency of type '" + FRAGMENT_TYPE
				+ "' with classifier '" + FRAGMENT_CLASSIFIER + "'.");
		}
	}

	private File resolveJar(Dependency dependency) throws ArtifactResolutionException {
		DefaultArtifact jar = new DefaultArtifact(dependency.getGroupId(), dependency.getArtifactId(), JAR_EXTENSION,
			dependency.getVersion());
		return repositorySystem.resolveArtifact(session.getRepositorySession(),
			new ArtifactRequest(jar, project.getRemoteProjectRepositories(), null)).getArtifact().getFile();
	}

	private void copyLists(String module, File jar) throws IOException {
		Path folder = outputDirectory.toPath().resolve(SbomReader.SBOM_FOLDER);
		Map<String, byte[]> lists = new SbomReader().readFiles(jar);
		for (Map.Entry<String, byte[]> list : lists.entrySet()) {
			Files.createDirectories(folder);
			Files.write(folder.resolve(module + MODULE_SEPARATOR + list.getKey()), list.getValue());
		}
		if (lists.isEmpty()) {
			getLog().warn("The overlay '" + module + "' lists no libraries.");
		} else {
			getLog().info("Copied the lists " + lists.keySet() + " of the overlay '" + module + "'.");
		}
	}

}
