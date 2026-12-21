/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom.report;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Consumer;

import org.cyclonedx.model.Component;
import org.eclipse.aether.artifact.Artifact;
import org.eclipse.aether.artifact.DefaultArtifact;
import org.eclipse.aether.resolution.ArtifactResolutionException;

import com.top_logic.build.maven.sbom.SbomReader;

/**
 * Access to the bill of materials of an earlier state of a project to compare with.
 *
 * <p>
 * If there is none, e.g. because the project had no release so far, this is noted as {@link Problem}.
 * A file that is no valid bill of materials is an error.
 * </p>
 */
class EarlierSbom {

	/**
	 * Access to artifacts in Maven repositories.
	 */
	interface Resolver {

		/**
		 * The file of the given artifact.
		 */
		File resolve(Artifact artifact) throws ArtifactResolutionException;
	}

	private final File _baseDir;

	private final Resolver _resolver;

	private final Consumer<Problem> _problems;

	/**
	 * Creates an {@link EarlierSbom}.
	 *
	 * @param baseDir
	 *        The directory relative file names refer to.
	 * @param problems
	 *        Receives a note for each document that does not exist.
	 */
	EarlierSbom(File baseDir, Resolver resolver, Consumer<Problem> problems) {
		_baseDir = baseDir;
		_resolver = resolver;
		_problems = problems;
	}

	/**
	 * The components of the given document.
	 *
	 * @param previous
	 *        The name of a file, or the coordinates of an artifact. May be <code>null</code> or empty.
	 * @return <code>null</code> if no document is given, or if it does not exist.
	 * @throws IOException
	 *         If the document is not valid.
	 */
	List<Component> read(String previous) throws IOException {
		if (previous == null || previous.isBlank()) {
			return null;
		}
		File file = find(previous.trim());
		if (file == null) {
			return null;
		}
		SbomReader reader = new SbomReader();
		return SbomReader.createList(reader.read(Files.readAllBytes(file.toPath()), file.getPath()), file.getPath())
			.getComponents();
	}

	private File find(String previous) {
		File file = new File(previous);
		if (!file.isAbsolute()) {
			file = new File(_baseDir, previous);
		}
		if (file.isFile()) {
			return file;
		}
		Artifact artifact;
		try {
			artifact = new DefaultArtifact(previous);
		} catch (IllegalArgumentException ex) {
			missing(previous, "It is neither an existing file nor the coordinates of an artifact.");
			return null;
		}
		try {
			return _resolver.resolve(artifact);
		} catch (ArtifactResolutionException ex) {
			missing(previous, ex.getMessage());
			return null;
		}
	}

	private void missing(String previous, String reason) {
		_problems.accept(new Problem(previous,
			"The earlier bill of materials was not found, the changes since then are missing: " + reason));
	}

}
