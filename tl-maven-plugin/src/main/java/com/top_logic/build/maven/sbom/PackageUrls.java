/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.util.TreeMap;

import org.apache.maven.artifact.Artifact;

import com.github.packageurl.MalformedPackageURLException;
import com.github.packageurl.PackageURL;

/**
 * Access to the package URLs (purl) identifying libraries.
 */
public final class PackageUrls {

	/** Qualifier with the classifier of a Maven artifact. */
	private static final String CLASSIFIER_QUALIFIER = "classifier";

	/** Qualifier with the file type of a Maven artifact. */
	private static final String TYPE_QUALIFIER = "type";

	private PackageUrls() {
		// Utility class.
	}

	/**
	 * Parses the given package URL.
	 *
	 * @param purl
	 *        The text to parse, may be <code>null</code>.
	 * @return The parsed package URL, <code>null</code> for no text.
	 * @throws IllegalArgumentException
	 *         If the text is no package URL. The message contains the text.
	 */
	public static PackageURL parse(String purl) {
		if (purl == null || purl.isBlank()) {
			return null;
		}
		try {
			return new PackageURL(purl.trim());
		} catch (MalformedPackageURLException ex) {
			throw new IllegalArgumentException("Invalid package URL '" + purl + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * The package URL of the given Maven artifact.
	 */
	public static String of(Artifact artifact) {
		TreeMap<String, String> qualifiers = new TreeMap<>();
		if (artifact.hasClassifier()) {
			qualifiers.put(CLASSIFIER_QUALIFIER, artifact.getClassifier());
		}
		qualifiers.put(TYPE_QUALIFIER, extension(artifact));
		return maven(artifact.getGroupId(), artifact.getArtifactId(), artifact.getBaseVersion(), qualifiers);
	}

	/**
	 * The file name extension of the given Maven artifact.
	 */
	static String extension(Artifact artifact) {
		String extension =
			artifact.getArtifactHandler() == null ? null : artifact.getArtifactHandler().getExtension();
		return extension == null ? artifact.getType() : extension;
	}

	/**
	 * The package URL of the Maven module with the given coordinates.
	 */
	public static String maven(String groupId, String artifactId, String version) {
		return maven(groupId, artifactId, version, null);
	}

	private static String maven(String groupId, String artifactId, String version,
			TreeMap<String, String> qualifiers) {
		try {
			return new PackageURL(PackageURL.StandardTypes.MAVEN, groupId, artifactId, version, qualifiers, null)
				.canonicalize();
		} catch (MalformedPackageURLException ex) {
			throw new IllegalArgumentException("No package URL for '" + groupId + ":" + artifactId + ":" + version
				+ "': " + ex.getMessage(), ex);
		}
	}

}
