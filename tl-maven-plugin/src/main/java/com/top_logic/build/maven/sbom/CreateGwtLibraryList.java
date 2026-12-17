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
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.zip.ZipFile;

import org.apache.maven.artifact.Artifact;
import org.apache.maven.artifact.repository.ArtifactRepository;
import org.apache.maven.execution.MavenSession;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;
import org.apache.maven.project.ProjectBuilder;
import org.cyclonedx.exception.GeneratorException;
import org.cyclonedx.generators.BomGeneratorFactory;
import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.Metadata;
import org.cyclonedx.model.Property;

/**
 * Maven goal that writes the list of the libraries contained in the scripts the GWT compiler has
 * created from the Java code of a module to the folder <code>META-INF/tl-libraries</code> of its classes
 * directory.
 *
 * <p>
 * The dependencies of the module do not tell what it ships: The runtime library of GWT has the scope
 * <code>provided</code>, because it is not required on the server, but its code is part of the scripts.
 * Of other dependencies, the compiler may have used nothing. Therefore, the list has the dependencies
 * the compiler names as origin of the code in its symbol maps. Dependencies with the group ID of the
 * module are left out, they are part of the same product.
 * </p>
 *
 * <p>
 * A module that only packs the scripts of another one takes over its lists with the goal
 * <code>overlay-libraries</code>, see {@link CopyOverlayLibraryLists}.
 * </p>
 */
@Mojo(name = "gwt-libraries", requiresProject = true, threadSafe = true, defaultPhase = LifecyclePhase.PROCESS_CLASSES, requiresDependencyResolution = ResolutionScope.COMPILE_PLUS_RUNTIME)
public class CreateGwtLibraryList extends AbstractMojo {

	/** Name of the written list without suffix. */
	public static final String LIST_NAME = "gwt";

	/** Name of the {@link Property} of a document naming the goal that has created it. */
	private static final String CREATOR_PROPERTY = "toplogic:creator";

	/** Value of the {@link #CREATOR_PROPERTY}. */
	private static final String CREATOR = "gwt-libraries";

	/** Folder in the paths of sources that are generated during the compilation. */
	private static final String GENERATED_PREFIX = "gen/";

	/** Path of code the compiler has created itself. */
	private static final String UNKNOWN_SOURCE = "Unknown";

	@Parameter(defaultValue = "${project}", readonly = true, required = true)
	private MavenProject project;

	@Parameter(defaultValue = "${session}", readonly = true, required = true)
	private MavenSession session;

	@Parameter(defaultValue = "${project.remoteArtifactRepositories}", readonly = true, required = true)
	private List<ArtifactRepository> pomRemoteRepositories;

	/**
	 * The directory with the symbol maps, the same as the parameter <code>deploy</code> of the
	 * <code>gwt-maven-plugin</code>.
	 */
	@Parameter(defaultValue = "${project.build.directory}/gwt/deploy")
	private File deployDirectory;

	/**
	 * The directory to write the folder with the list to.
	 */
	@Parameter(defaultValue = "${project.build.outputDirectory}")
	private File outputDirectory;

	/**
	 * Whether to do nothing. The property is the one that skips the compilation in the
	 * <code>gwt-maven-plugin</code>.
	 */
	@Parameter(property = "gwt.skipCompilation", defaultValue = "false")
	private boolean skip;

	@org.apache.maven.plugins.annotations.Component
	private ProjectBuilder mavenProjectBuilder;

	/**
	 * Whether the given document was written by this goal.
	 */
	static boolean isCreatedByGoal(Bom bom) {
		Metadata metadata = bom.getMetadata();
		return metadata != null && CREATOR.equals(Library.property(metadata.getProperties(), CREATOR_PROPERTY));
	}

	@Override
	public void execute() throws MojoExecutionException {
		if (skip) {
			getLog().info("Skipping the list of libraries in GWT scripts.");
			return;
		}
		try {
			List<Path> symbolMaps = GwtSymbolMaps.find(deployDirectory.toPath());
			if (symbolMaps.isEmpty()) {
				throw new MojoExecutionException("There are no symbol maps in '" + deployDirectory
					+ "'. The gwt-maven-plugin must compile the module before.");
			}
			write(findLibraries(GwtSymbolMaps.readSources(symbolMaps)));
		} catch (IOException | IllegalArgumentException ex) {
			throw new MojoExecutionException("Cannot list the libraries in the GWT scripts: " + ex.getMessage(), ex);
		}
	}

	/**
	 * The dependencies the given source files belong to, in the order of the class path.
	 */
	private Collection<Artifact> findLibraries(SortedSet<String> sources) throws IOException {
		Set<String> missing = new HashSet<>(sources);
		missing.removeIf(source -> source.startsWith(GENERATED_PREFIX) || source.equals(UNKNOWN_SOURCE)
			|| isProjectSource(source));

		Map<String, Artifact> result = new LinkedHashMap<>();
		for (Artifact artifact : project.getArtifacts()) {
			if (removeContained(missing, artifact.getFile()) && !artifact.getGroupId().equals(project.getGroupId())) {
				Artifact library = withoutClassifier(artifact);
				result.putIfAbsent(library.getDependencyConflictId(), library);
			}
		}
		if (!missing.isEmpty()) {
			getLog().warn("The GWT scripts contain code from sources that belong to no dependency: " + missing);
		}
		return result.values();
	}

	private boolean isProjectSource(String source) {
		if (new File(outputDirectory, source).isFile()) {
			return true;
		}
		return project.getCompileSourceRoots().stream().anyMatch(root -> new File(root, source).isFile());
	}

	/**
	 * Removes the paths that exist in the given archive or directory.
	 *
	 * @return Whether there was at least one.
	 */
	private static boolean removeContained(Set<String> sources, File file) throws IOException {
		if (file == null || !file.exists()) {
			return false;
		}
		if (file.isDirectory()) {
			return sources.removeIf(source -> new File(file, source).isFile());
		}
		try (ZipFile zip = new ZipFile(file)) {
			return sources.removeIf(source -> zip.getEntry(source) != null);
		}
	}

	/**
	 * The library of an artifact that may have its sources only.
	 */
	private Artifact withoutClassifier(Artifact artifact) {
		if (!artifact.hasClassifier()) {
			return artifact;
		}
		return project.getArtifacts().stream()
			.filter(other -> !other.hasClassifier() && other.getGroupId().equals(artifact.getGroupId())
				&& other.getArtifactId().equals(artifact.getArtifactId()))
			.findFirst()
			.orElse(artifact);
	}

	private void write(Collection<Artifact> artifacts) throws IOException {
		Path list = outputDirectory.toPath().resolve(SbomReader.SBOM_FOLDER).resolve(LIST_NAME + SbomReader.SBOM_SUFFIX);
		if (artifacts.isEmpty()) {
			Files.deleteIfExists(list);
			getLog().info("The GWT scripts contain no libraries.");
			return;
		}

		Bom bom = new Bom();
		Metadata metadata = new Metadata();
		// Without timestamp, the same scripts produce the same document.
		metadata.setTimestamp(null);
		metadata.addProperty(new Property(CREATOR_PROPERTY, CREATOR));
		bom.setMetadata(metadata);
		ProjectModels models = new ProjectModels(mavenProjectBuilder, session, pomRemoteRepositories, getLog());
		List<String> names = new ArrayList<>();
		for (Artifact artifact : artifacts) {
			Library library = Library.ofArtifact(artifact, models.resolve(artifact));
			Component component = library.getComponent();
			component.setBomRef(library.getReference());
			bom.addComponent(component);
			names.add(artifact.getArtifactId() + " " + artifact.getBaseVersion());
		}

		byte[] json;
		try {
			json = BomGeneratorFactory.createJson(SbomWriter.SPEC_VERSION, bom).toJsonString()
				.getBytes(StandardCharsets.UTF_8);
		} catch (GeneratorException ex) {
			throw new IOException("Cannot create the document: " + ex.getMessage(), ex);
		}
		new SbomReader().read(json, list.toString());
		Files.createDirectories(list.getParent());
		Files.write(list, json);
		getLog().info("Listed " + String.join(", ", names) + " in " + list);
	}

}
