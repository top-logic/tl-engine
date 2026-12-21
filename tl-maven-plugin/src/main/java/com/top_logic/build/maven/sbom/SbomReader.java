/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.cyclonedx.Version;
import org.cyclonedx.exception.ParseException;
import org.cyclonedx.model.Bom;
import org.cyclonedx.model.Component;
import org.cyclonedx.model.Dependency;
import org.cyclonedx.parsers.JsonParser;

/**
 * Reader of the lists of libraries a module ships in addition to its Maven dependencies.
 *
 * <p>
 * Such a list is a CycloneDX JSON file in the folder {@link #SBOM_FOLDER} of the jar or the classes
 * directory of the module, with a name ending in {@link #SBOM_SUFFIX}. It names e.g. the NPM
 * packages in the script bundles of the module.
 * </p>
 *
 * <p>
 * The folder is not <code>META-INF/sbom</code>, because other projects place the bill of materials of
 * their own build there (e.g. <code>META-INF/sbom/application.cdx.json</code> of Spring Boot). It
 * lists what was used to build the jar, which is not necessarily shipped with the application.
 * </p>
 */
public class SbomReader {

	/** Folder in a jar or classes directory holding the lists of shipped libraries. */
	public static final String SBOM_FOLDER = "META-INF/tl-libraries/";

	/** Suffix of the name of a list of shipped libraries. */
	public static final String SBOM_SUFFIX = ".cdx.json";

	/** Separator between an archive and the name of its entry in a message. */
	private static final String ENTRY_SEPARATOR = "!/";

	/**
	 * Reads all lists of the given module.
	 *
	 * @param module
	 *        The archive or classes directory of the module. A file that is no archive (e.g. a POM)
	 *        and a directory that does not exist have no lists.
	 * @return The lists in the order of their names, followed by the npm packages of a webjar (see
	 *         {@link WebjarPackages}). A library nested in another one follows it and is a dependency of
	 *         it. Libraries that are not part of the delivery ({@link Component.Scope#EXCLUDED}) are
	 *         left out.
	 * @throws IOException
	 *         If a list cannot be read or is no valid CycloneDX document. The message names the
	 *         module and the list.
	 */
	public List<LibraryList> readModule(File module) throws IOException {
		List<LibraryList> result = new ArrayList<>();
		for (Map.Entry<String, byte[]> list : readFiles(module).entrySet()) {
			String source = module.getPath() + (module.isDirectory() ? "/" : ENTRY_SEPARATOR) + SBOM_FOLDER + list.getKey();
			result.add(createList(read(list.getValue(), source), source));
		}
		if (module.isFile() && isArchive(module)) {
			LibraryList packages = WebjarPackages.read(module);
			if (packages != null) {
				result.add(packages);
			}
		}
		return result;
	}

	/**
	 * The contents of the files with the lists of the given module by their names.
	 *
	 * @param module
	 *        See {@link #readModule(File)}.
	 */
	SortedMap<String, byte[]> readFiles(File module) throws IOException {
		SortedMap<String, byte[]> result = new TreeMap<>();
		if (module.isDirectory()) {
			readDirectory(result, module.toPath());
		} else if (module.isFile() && isArchive(module)) {
			readArchive(result, module);
		}
		return result;
	}

	private static boolean isArchive(File file) throws IOException {
		try (InputStream in = Files.newInputStream(file.toPath())) {
			// Signature of the first entry of a ZIP file.
			return in.read() == 'P' && in.read() == 'K';
		}
	}

	private static void readDirectory(Map<String, byte[]> result, Path module) throws IOException {
		Path folder = module.resolve(SBOM_FOLDER);
		if (!Files.isDirectory(folder)) {
			return;
		}
		List<Path> lists;
		try (Stream<Path> files = Files.list(folder)) {
			lists = files
				.filter(file -> file.getFileName().toString().endsWith(SBOM_SUFFIX))
				.collect(Collectors.toList());
		}
		for (Path list : lists) {
			result.put(list.getFileName().toString(), Files.readAllBytes(list));
		}
	}

	private static void readArchive(Map<String, byte[]> result, File module) throws IOException {
		try (ZipFile zip = new ZipFile(module)) {
			List<ZipEntry> lists = zip.stream().filter(entry -> isList(entry.getName())).collect(Collectors.toList());
			for (ZipEntry list : lists) {
				try (InputStream in = zip.getInputStream(list)) {
					result.put(list.getName().substring(SBOM_FOLDER.length()), in.readAllBytes());
				}
			}
		} catch (ZipException ex) {
			throw new IOException("Cannot read archive '" + module + "': " + ex.getMessage(), ex);
		}
	}

	private static boolean isList(String entry) {
		return entry.startsWith(SBOM_FOLDER) && entry.endsWith(SBOM_SUFFIX)
			&& entry.indexOf('/', SBOM_FOLDER.length()) < 0;
	}

	/**
	 * Parses the given CycloneDX JSON document and validates it against the schema of the version it
	 * declares.
	 *
	 * @param source
	 *        Description of the origin of the document for messages.
	 */
	public Bom read(byte[] json, String source) throws IOException {
		Bom bom = parse(json, source);
		List<ParseException> problems =
			new JsonParser().validate(json, Version.fromVersionString(bom.getSpecVersion()));
		if (!problems.isEmpty()) {
			throw invalid(source,
				problems.stream().map(Throwable::getMessage).collect(Collectors.joining("; ")), null);
		}
		return bom;
	}

	/**
	 * Parses the given CycloneDX JSON document without validating it against the schema.
	 *
	 * <p>
	 * This is for the output of a tool that has to be corrected before it is valid.
	 * </p>
	 *
	 * @param source
	 *        Description of the origin of the document for messages.
	 */
	Bom parse(byte[] json, String source) throws IOException {
		Bom bom;
		try {
			bom = new JsonParser().parse(json);
		} catch (ParseException ex) {
			throw invalid(source, Objects.requireNonNullElse(ex.getCause(), ex).getMessage(), ex);
		}
		if (bom == null || Version.fromVersionString(bom.getSpecVersion()) == null) {
			throw invalid(source, "It declares no supported version of the CycloneDX specification.", null);
		}
		return bom;
	}

	/**
	 * The libraries of the given document with their relations.
	 *
	 * @param source
	 *        Description of the origin of the document for messages.
	 * @see #readModule(File)
	 */
	public static LibraryList createList(Bom bom, String source) throws IOException {
		List<Component> components = new ArrayList<>();
		Map<String, Component> byRef = new HashMap<>();
		Map<Component, List<Component>> dependencies = new IdentityHashMap<>();
		addComponents(components, byRef, dependencies, null, bom.getComponents(), source);

		Component root = bom.getMetadata() == null ? null : bom.getMetadata().getComponent();
		String rootRef = root == null ? null : root.getBomRef();
		List<Component> direct = new ArrayList<>();
		if (bom.getDependencies() != null) {
			for (Dependency dependency : bom.getDependencies()) {
				String ref = dependency.getRef();
				Component component = byRef.get(ref);
				List<Component> targets;
				if (component != null) {
					targets = dependencies.computeIfAbsent(component, key -> new ArrayList<>());
				} else if (ref.equals(rootRef)) {
					targets = direct;
				} else {
					continue;
				}
				if (dependency.getDependencies() != null) {
					dependency.getDependencies().stream()
						.map(target -> byRef.get(target.getRef()))
						.filter(Objects::nonNull)
						.forEach(targets::add);
				}
			}
		}
		return new LibraryList(components, direct, dependencies, origin(bom));
	}

	private static LibraryList.Origin origin(Bom bom) {
		if (NpmPackages.isCreatedByNpm(bom)) {
			return LibraryList.Origin.NPM;
		}
		return CreateGwtLibraryList.isCreatedByGoal(bom) ? LibraryList.Origin.MAVEN : LibraryList.Origin.SOURCES;
	}

	private static void addComponents(List<Component> result, Map<String, Component> byRef,
			Map<Component, List<Component>> dependencies, Component parent, List<Component> components, String source)
			throws IOException {
		if (components == null) {
			return;
		}
		for (Component component : components) {
			if (component.getScope() == Component.Scope.EXCLUDED) {
				continue;
			}
			try {
				PackageUrls.parse(component.getPurl());
			} catch (IllegalArgumentException ex) {
				throw invalid(source, ex.getMessage(), ex);
			}
			if (component.getBomRef() != null && byRef.putIfAbsent(component.getBomRef(), component) != null) {
				// Another occurrence of the same library, e.g. a package installed in several places.
				continue;
			}
			NpmAuthors.adjust(component);
			List<Component> nested = component.getComponents();
			component.setComponents(null);
			result.add(component);
			if (parent != null) {
				dependencies.computeIfAbsent(parent, key -> new ArrayList<>()).add(component);
			}
			addComponents(result, byRef, dependencies, component, nested, source);
		}
	}

	private static IOException invalid(String source, String reason, Throwable cause) {
		return new IOException("Invalid list of libraries '" + source + "': " + reason, cause);
	}

}
