/*
 * SPDX-FileCopyrightText: 2026 (c) Business Operation Systems GmbH <info@top-logic.com>
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-BOS-TopLogic-1.0
 */
package com.top_logic.build.maven.sbom;

import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.SortedMap;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;

import org.cyclonedx.model.Component;
import org.cyclonedx.model.License;
import org.cyclonedx.model.LicenseChoice;

import com.github.packageurl.MalformedPackageURLException;
import com.github.packageurl.PackageURL;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;

/**
 * The npm packages a webjar contains.
 *
 * <p>
 * A webjar is a jar that serves the files of a JavaScript library from the folder
 * {@link #WEBJAR_FOLDER}<code>&lt;name&gt;/&lt;version&gt;/</code>. Its Maven coordinates (e.g.
 * <code>org.webjars.npm:jquery</code>) do not identify the library in the databases of known
 * vulnerabilities, which name the npm package (<code>pkg:npm/jquery</code>). The webjars of the group
 * <code>org.webjars.npm</code> contain the {@link NpmPackages#PACKAGE_JSON} of the package, those of
 * <code>org.webjars.bower</code> its {@link #BOWER_JSON}. The package they describe becomes a library
 * the webjar ships.
 * </p>
 */
public final class WebjarPackages {

	/** Folder of a jar from which a webjar serves its files. */
	public static final String WEBJAR_FOLDER = "META-INF/resources/webjars/";

	/** Description of a Bower package. */
	public static final String BOWER_JSON = "bower.json";

	/**
	 * Path of the description of the package in a webjar, below {@link #WEBJAR_FOLDER}: the folder of
	 * the package, the folder of its version, and the file. Descriptions in subfolders belong to parts
	 * of the package.
	 */
	private static final Pattern DESCRIPTION = Pattern.compile(Pattern.quote(WEBJAR_FOLDER) + "[^/]+/[^/]+/(?:"
		+ Pattern.quote(NpmPackages.PACKAGE_JSON) + "|" + Pattern.quote(BOWER_JSON) + ")");

	private static final String NAME = "name";

	private static final String VERSION = "version";

	private static final String LICENSE = "license";

	private static final String LICENSE_TYPE = "type";

	private static final String DESCRIPTION_KEY = "description";

	private WebjarPackages() {
		// Utility class.
	}

	/**
	 * Reads the npm packages of the given webjar.
	 *
	 * @param archive
	 *        The jar file.
	 * @return The packages, each a direct dependency of the jar; <code>null</code> if the jar is no
	 *         webjar.
	 * @throws IOException
	 *         If the jar or a description in it cannot be read. The message names the jar and the
	 *         description.
	 */
	public static LibraryList read(File archive) throws IOException {
		List<Component> packages = new ArrayList<>();
		try (ZipFile zip = new ZipFile(archive)) {
			for (Map.Entry<String, ZipEntry> description : descriptions(zip).entrySet()) {
				ZipEntry entry = description.getValue();
				String source = archive.getPath() + "!/" + entry.getName();
				Component component;
				try (Reader in = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
					component = toComponent(parse(in, source), description.getKey(), source);
				}
				if (component != null) {
					packages.add(component);
				}
			}
		} catch (ZipException ex) {
			throw new IOException("Cannot read archive '" + archive + "': " + ex.getMessage(), ex);
		}
		if (packages.isEmpty()) {
			return null;
		}
		Map<Component, List<Component>> dependencies = new IdentityHashMap<>();
		return new LibraryList(packages, packages, dependencies, LibraryList.Origin.WEBJAR);
	}

	/**
	 * The descriptions of packages in the given jar by the folder of the version they are in, one per
	 * folder: the {@link NpmPackages#PACKAGE_JSON} if there is one, otherwise the {@link #BOWER_JSON}.
	 */
	private static SortedMap<String, ZipEntry> descriptions(ZipFile zip) {
		SortedMap<String, ZipEntry> result = new TreeMap<>();
		zip.stream().forEach(entry -> {
			String name = entry.getName();
			if (!DESCRIPTION.matcher(name).matches()) {
				return;
			}
			String folder = name.substring(0, name.lastIndexOf('/'));
			ZipEntry existing = result.get(folder);
			if (existing == null || existing.getName().endsWith(BOWER_JSON)) {
				result.put(folder, entry);
			}
		});
		return result;
	}

	private static JsonObject parse(Reader in, String source) throws IOException {
		try {
			JsonElement json = JsonParser.parseReader(in);
			if (!json.isJsonObject()) {
				throw new IOException("Invalid package description '" + source + "': It is no JSON object.");
			}
			return json.getAsJsonObject();
		} catch (JsonParseException ex) {
			throw new IOException("Invalid package description '" + source + "': " + ex.getMessage(), ex);
		}
	}

	/**
	 * The library the given package description describes, <code>null</code> if it names no
	 * package.
	 *
	 * @param folder
	 *        The folder of the version the description is in, see {@link #descriptions(ZipFile)}. Its
	 *        name is the version if the description names none.
	 */
	private static Component toComponent(JsonObject json, String folder, String source) throws IOException {
		String name = string(json, NAME);
		if (name == null) {
			return null;
		}
		String version = string(json, VERSION);
		if (version == null) {
			version = folder.substring(folder.lastIndexOf('/') + 1);
		}
		String purl = purl(name, version, source);

		Component result = new Component();
		result.setType(Component.Type.LIBRARY);
		result.setBomRef(purl);
		result.setName(name);
		result.setVersion(version);
		result.setPurl(purl);
		result.setDescription(string(json, DESCRIPTION_KEY));
		String license = license(json);
		if (license != null) {
			License item = new License();
			item.setName(license);
			LicenseChoice licenses = new LicenseChoice();
			licenses.addLicense(item);
			result.setLicenses(licenses);
		}
		return result;
	}

	/**
	 * The license a package description names: a text, or the {@link #LICENSE_TYPE} of an object.
	 */
	private static String license(JsonObject json) {
		JsonElement license = json.get(LICENSE);
		if (license != null && license.isJsonObject()) {
			return string(license.getAsJsonObject(), LICENSE_TYPE);
		}
		return string(json, LICENSE);
	}

	private static String string(JsonObject json, String key) {
		JsonElement value = json.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isString()) {
			return null;
		}
		String result = value.getAsString().trim();
		return result.isEmpty() ? null : result;
	}

	/**
	 * The package URL of the npm package with the given name, which may start with a scope
	 * (<code>@scope/name</code>).
	 */
	private static String purl(String name, String version, String source) throws IOException {
		int separator = name.indexOf('/');
		String namespace = name.startsWith("@") && separator > 0 ? name.substring(0, separator) : null;
		String local = namespace == null ? name : name.substring(separator + 1);
		try {
			return new PackageURL(PackageURL.StandardTypes.NPM, namespace, local, version, null, null).canonicalize();
		} catch (MalformedPackageURLException ex) {
			throw new IOException("Invalid package description '" + source + "': " + ex.getMessage(), ex);
		}
	}

}
