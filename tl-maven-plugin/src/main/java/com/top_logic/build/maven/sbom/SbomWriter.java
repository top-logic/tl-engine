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
import java.time.Instant;
import java.util.Date;
import java.util.UUID;

import org.cyclonedx.Version;
import org.cyclonedx.exception.GeneratorException;
import org.cyclonedx.generators.BomGeneratorFactory;
import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.Dependency;
import org.cyclonedx.model.Metadata;

/**
 * Writer of the software bill of materials (SBOM) of an application as CycloneDX JSON document.
 *
 * <p>
 * The same input produces the same document.
 * </p>
 */
public class SbomWriter {

	/** The version of the CycloneDX specification of the written document. */
	public static final Version SPEC_VERSION = Version.VERSION_17;

	private static final String SERIAL_NUMBER_PREFIX = "urn:uuid:";

	/**
	 * Writes the document to the given file.
	 *
	 * @param libraries
	 *        The application the document describes, with its libraries and their dependencies.
	 * @param timestamp
	 *        The creation time to write to the document, <code>null</code> to write none.
	 */
	public void write(File file, LibraryCollection libraries, Instant timestamp) throws IOException {
		Files.write(file.toPath(), toJson(libraries, timestamp).getBytes(StandardCharsets.UTF_8));
	}

	private static String toJson(LibraryCollection libraries, Instant timestamp) throws IOException {
		Library application = libraries.getApplication();
		Bom bom = new Bom();
		Metadata metadata = new Metadata();
		metadata.setTimestamp(timestamp == null ? null : Date.from(timestamp));
		metadata.setComponent(identified(application));
		bom.setMetadata(metadata);
		for (Library library : libraries.getLibraries()) {
			bom.addComponent(identified(library));
		}
		bom.addDependency(dependencies(libraries, application));
		for (Library library : libraries.getLibraries()) {
			bom.addDependency(dependencies(libraries, library));
		}

		try {
			// Derived from the contents, a random number would make the document irreproducible.
			byte[] contents = generate(bom).getBytes(StandardCharsets.UTF_8);
			bom.setSerialNumber(SERIAL_NUMBER_PREFIX + UUID.nameUUIDFromBytes(contents));
			return generate(bom);
		} catch (GeneratorException ex) {
			throw new IOException("Cannot create the software bill of materials: " + ex.getMessage(), ex);
		}
	}

	private static String generate(Bom bom) throws GeneratorException {
		return BomGeneratorFactory.createJson(SPEC_VERSION, bom).toJsonString();
	}

	private static Dependency dependencies(LibraryCollection libraries, Library library) {
		Dependency result = new Dependency(library.getComponent().getBomRef());
		for (Library dependency : libraries.getDependencies(library)) {
			result.addDependency(new Dependency(dependency.getComponent().getBomRef()));
		}
		return result;
	}

	/**
	 * The component of the given library with an identifier that is unique within the document.
	 */
	private static Component identified(Library library) {
		Component component = library.getComponent();
		String purl = component.getPurl();
		component.setBomRef(Library.isBlank(purl) ? library.getCoordinates() : purl);
		return component;
	}

}
